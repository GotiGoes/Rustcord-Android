//! Resumable Discord Gateway v9 WebSocket client with zlib-stream decompression,
//! heartbeating, presence updates, and automatic reconnect backoff.

use crate::fingerprint;
use crate::model::UiGatewayEvent;
use flate2::{Decompress, FlushDecompress};
use futures_util::{SinkExt, StreamExt};
use serde_json::{json, Value};
use std::sync::{Arc, Mutex};
use std::time::Duration;
use tokio::sync::mpsc;
use tokio_tungstenite::tungstenite::client::IntoClientRequest;
use tokio_tungstenite::tungstenite::http::HeaderValue;
use tokio_tungstenite::tungstenite::Message as WsMessage;

const DEFAULT_GATEWAY_URL: &str = "wss://gateway.discord.gg/?v=9&encoding=json&compress=zlib-stream";
const ZLIB_SUFFIX: [u8; 4] = [0x00, 0x00, 0xFF, 0xFF];
const MAX_QUEUED_EVENTS: usize = 512;

pub enum GatewayCmd {
    UpdatePresence { status: String, custom_text: Option<String> },
    Shutdown,
}

#[derive(Default)]
struct ResumeState {
    session_id: Option<String>,
    resume_url: Option<String>,
    seq: Option<u64>,
}

struct PresenceState {
    status: String,
    custom_text: Option<String>,
}

impl Default for PresenceState {
    fn default() -> Self {
        Self {
            status: "online".to_string(),
            custom_text: None,
        }
    }
}

fn presence_json(presence: &PresenceState) -> Value {
    let activities = match &presence.custom_text {
        Some(t) if !t.trim().is_empty() => json!([{
            "name": "Custom Status",
            "type": 4,
            "state": t
        }]),
        _ => json!([]),
    };
    json!({
        "status": presence.status,
        "since": 0,
        "activities": activities,
        "afk": false
    })
}

pub fn spawn_gateway(
    token: String,
    event_queue: Arc<Mutex<Vec<UiGatewayEvent>>>,
) -> mpsc::UnboundedSender<GatewayCmd> {
    let (cmd_tx, mut cmd_rx) = mpsc::unbounded_channel::<GatewayCmd>();

    tokio::spawn(async move {
        let mut resume = ResumeState::default();
        let mut presence = PresenceState::default();
        let mut backoff_secs: u64 = 1;

        loop {
            push_event(&event_queue, "STATUS", json!({ "state": "CONNECTING" }));

            let connect_url = resume
                .resume_url
                .as_deref()
                .map(|base| {
                    let clean = base.trim_end_matches('/');
                    format!("{}/?v=9&encoding=json&compress=zlib-stream", clean)
                })
                .unwrap_or_else(|| DEFAULT_GATEWAY_URL.to_string());

            let outcome = run_session(
                &token,
                &connect_url,
                &mut resume,
                &mut presence,
                &mut backoff_secs,
                &event_queue,
                &mut cmd_rx,
            )
            .await;

            match outcome {
                SessionOutcome::Shutdown => {
                    push_event(&event_queue, "STATUS", json!({ "state": "DISCONNECTED" }));
                    break;
                }
                SessionOutcome::AuthFailed => {
                    push_event(&event_queue, "STATUS", json!({ "state": "AUTH_FAILED" }));
                    break;
                }
                SessionOutcome::Reconnect { clear_session, reason } => {
                    log::warn!("Gateway disconnected ({}), reconnecting in {}s", reason, backoff_secs);
                    if clear_session {
                        resume.session_id = None;
                        resume.resume_url = None;
                        resume.seq = None;
                    }
                    push_event(
                        &event_queue,
                        "STATUS",
                        json!({ "state": "RECONNECTING", "reason": reason }),
                    );

                    let sleep = tokio::time::sleep(Duration::from_secs(backoff_secs));
                    tokio::pin!(sleep);
                    let mut should_shutdown = false;
                    loop {
                        tokio::select! {
                            _ = &mut sleep => break,
                            cmd = cmd_rx.recv() => {
                                match cmd {
                                    None | Some(GatewayCmd::Shutdown) => {
                                        should_shutdown = true;
                                        break;
                                    }
                                    Some(GatewayCmd::UpdatePresence { status, custom_text }) => {
                                        presence.status = status;
                                        presence.custom_text = custom_text;
                                    }
                                }
                            }
                        }
                    }
                    if should_shutdown {
                        push_event(&event_queue, "STATUS", json!({ "state": "DISCONNECTED" }));
                        break;
                    }
                    backoff_secs = (backoff_secs * 2).min(30);
                }
            }
        }
    });

    cmd_tx
}

enum SessionOutcome {
    Shutdown,
    AuthFailed,
    Reconnect { clear_session: bool, reason: String },
}

async fn run_session(
    token: &str,
    url: &str,
    resume: &mut ResumeState,
    presence: &mut PresenceState,
    backoff_secs: &mut u64,
    event_queue: &Arc<Mutex<Vec<UiGatewayEvent>>>,
    cmd_rx: &mut mpsc::UnboundedReceiver<GatewayCmd>,
) -> SessionOutcome {
    let mut req = match url.into_client_request() {
        Ok(r) => r,
        Err(e) => {
            return SessionOutcome::Reconnect {
                clear_session: true,
                reason: format!("Invalid gateway URL: {}", e),
            };
        }
    };
    if let Ok(ua) = HeaderValue::from_str(fingerprint::USER_AGENT) {
        req.headers_mut().insert("user-agent", ua);
    }
    req.headers_mut()
        .insert("origin", HeaderValue::from_static("https://discord.com"));

    let (ws_stream, _) = match tokio::time::timeout(
        Duration::from_secs(20),
        tokio_tungstenite::connect_async(req),
    )
    .await
    {
        Ok(Ok(pair)) => pair,
        Ok(Err(e)) => {
            return SessionOutcome::Reconnect {
                clear_session: false,
                reason: format!("Connect error: {}", e),
            };
        }
        Err(_) => {
            return SessionOutcome::Reconnect {
                clear_session: false,
                reason: "Connect timeout".to_string(),
            };
        }
    };

    let (mut sink, mut stream) = ws_stream.split();
    let mut decompressor = Decompress::new(true);
    let mut compressed_buf: Vec<u8> = Vec::with_capacity(16 * 1024);
    let mut heartbeat_interval_ms: u64 = 41_250;
    let mut heartbeat_active = false;
    let mut waiting_for_ack = false;
    let mut heartbeat_timer = tokio::time::interval(Duration::from_millis(heartbeat_interval_ms));
    heartbeat_timer.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);

    loop {
        tokio::select! {
            _ = heartbeat_timer.tick(), if heartbeat_active => {
                if waiting_for_ack {
                    let _ = sink.send(WsMessage::Close(None)).await;
                    return SessionOutcome::Reconnect {
                        clear_session: false,
                        reason: "Heartbeat ACK timeout".to_string(),
                    };
                }
                let hb = json!({ "op": 1, "d": resume.seq });
                if let Err(e) = sink.send(WsMessage::Text(hb.to_string())).await {
                    return SessionOutcome::Reconnect {
                        clear_session: false,
                        reason: format!("Heartbeat send failed: {}", e),
                    };
                }
                waiting_for_ack = true;
            }
            cmd = cmd_rx.recv() => {
                match cmd {
                    None | Some(GatewayCmd::Shutdown) => {
                        let _ = sink.send(WsMessage::Close(None)).await;
                        return SessionOutcome::Shutdown;
                    }
                    Some(GatewayCmd::UpdatePresence { status, custom_text }) => {
                        presence.status = status;
                        presence.custom_text = custom_text;
                        let payload = json!({
                            "op": 3,
                            "d": presence_json(presence)
                        });
                        let _ = sink.send(WsMessage::Text(payload.to_string())).await;
                    }
                }
            }
            msg = stream.next() => {
                let frame = match msg {
                    Some(Ok(m)) => m,
                    Some(Err(e)) => {
                        return SessionOutcome::Reconnect {
                            clear_session: false,
                            reason: format!("WebSocket error: {}", e),
                        };
                    }
                    None => {
                        return SessionOutcome::Reconnect {
                            clear_session: false,
                            reason: "Stream ended".to_string(),
                        };
                    }
                };

                let text_payload = match frame {
                    WsMessage::Text(t) => t,
                    WsMessage::Binary(bin) => {
                        compressed_buf.extend_from_slice(&bin);
                        if compressed_buf.len() < 4 || compressed_buf[compressed_buf.len() - 4..] != ZLIB_SUFFIX {
                            continue;
                        }
                        match inflate_zlib(&mut decompressor, &compressed_buf) {
                            Ok(s) => {
                                compressed_buf.clear();
                                s
                            }
                            Err(e) => {
                                compressed_buf.clear();
                                return SessionOutcome::Reconnect {
                                    clear_session: true,
                                    reason: format!("Zlib inflate error: {}", e),
                                };
                            }
                        }
                    }
                    WsMessage::Ping(p) => {
                        let _ = sink.send(WsMessage::Pong(p)).await;
                        continue;
                    }
                    WsMessage::Close(frame) => {
                        let code = frame.as_ref().map(|c| u16::from(c.code)).unwrap_or(1000);
                        if code == 4004 {
                            return SessionOutcome::AuthFailed;
                        }
                        let clear = matches!(code, 4003 | 4007 | 4009);
                        return SessionOutcome::Reconnect {
                            clear_session: clear,
                            reason: format!("Closed with code {}", code),
                        };
                    }
                    _ => continue,
                };

                let Ok(v) = serde_json::from_str::<Value>(&text_payload) else {
                    continue;
                };
                let op = v.get("op").and_then(|o| o.as_u64()).unwrap_or(999);
                if let Some(s) = v.get("s").and_then(|s| s.as_u64()) {
                    resume.seq = Some(s);
                }

                match op {
                    // HELLO
                    10 => {
                        heartbeat_interval_ms = v
                            .pointer("/d/heartbeat_interval")
                            .and_then(|h| h.as_u64())
                            .unwrap_or(41_250);
                        heartbeat_timer = tokio::time::interval(Duration::from_millis(heartbeat_interval_ms));
                        heartbeat_timer.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
                        heartbeat_timer.tick().await;
                        heartbeat_active = true;
                        waiting_for_ack = false;

                        let auth_payload = if let (Some(sid), Some(seq)) = (&resume.session_id, resume.seq) {
                            json!({
                                "op": 6,
                                "d": {
                                    "token": token,
                                    "session_id": sid,
                                    "seq": seq
                                }
                            })
                        } else {
                            json!({
                                "op": 2,
                                "d": {
                                    "token": token,
                                    "capabilities": fingerprint::CAPABILITIES,
                                    "properties": fingerprint::properties_json(),
                                    "presence": presence_json(presence),
                                    "compress": false,
                                    "client_state": {
                                        "guild_versions": {}
                                    }
                                }
                            })
                        };
                        if let Err(e) = sink.send(WsMessage::Text(auth_payload.to_string())).await {
                            return SessionOutcome::Reconnect {
                                clear_session: false,
                                reason: format!("Auth send failed: {}", e),
                            };
                        }
                    }
                    // Heartbeat ACK
                    11 => {
                        waiting_for_ack = false;
                    }
                    // Heartbeat request
                    1 => {
                        let hb = json!({ "op": 1, "d": resume.seq });
                        let _ = sink.send(WsMessage::Text(hb.to_string())).await;
                    }
                    // Reconnect
                    7 => {
                        return SessionOutcome::Reconnect {
                            clear_session: false,
                            reason: "Server requested reconnect (Op 7)".to_string(),
                        };
                    }
                    // Invalid Session
                    9 => {
                        let resumable = v.get("d").and_then(|d| d.as_bool()).unwrap_or(false);
                        return SessionOutcome::Reconnect {
                            clear_session: !resumable,
                            reason: "Invalid session (Op 9)".to_string(),
                        };
                    }
                    // Dispatch
                    0 => {
                        let event_name = v.get("t").and_then(|t| t.as_str()).unwrap_or("");
                        let data = v.get("d").cloned().unwrap_or(Value::Null);

                        match event_name {
                            "READY" => {
                                *backoff_secs = 1;
                                if let Some(sid) = data.get("session_id").and_then(|s| s.as_str()) {
                                    resume.session_id = Some(sid.to_string());
                                }
                                if let Some(rurl) = data.get("resume_gateway_url").and_then(|s| s.as_str()) {
                                    resume.resume_url = Some(rurl.to_string());
                                }
                                push_event(
                                    event_queue,
                                    "STATUS",
                                    json!({ "state": "CONNECTED", "resumed": false }),
                                );
                                if let Some(user) = data.get("user") {
                                    push_event(event_queue, "READY_USER", user.clone());
                                }
                            }
                            "RESUMED" => {
                                *backoff_secs = 1;
                                // Re-apply presence in case it changed while disconnected
                                let payload = json!({
                                    "op": 3,
                                    "d": presence_json(presence)
                                });
                                let _ = sink.send(WsMessage::Text(payload.to_string())).await;
                                push_event(
                                    event_queue,
                                    "STATUS",
                                    json!({ "state": "CONNECTED", "resumed": true }),
                                );
                            }
                            "MESSAGE_CREATE"
                            | "MESSAGE_UPDATE"
                            | "MESSAGE_DELETE"
                            | "TYPING_START"
                            | "MESSAGE_REACTION_ADD"
                            | "MESSAGE_REACTION_REMOVE" => {
                                push_event(event_queue, event_name, data);
                            }
                            _ => {}
                        }
                    }
                    _ => {}
                }
            }
        }
    }
}

fn inflate_zlib(decompressor: &mut Decompress, input: &[u8]) -> Result<String, String> {
    let mut output = Vec::with_capacity(input.len() * 4);
    let mut chunk = [0u8; 16 * 1024];
    let mut offset = 0;

    loop {
        let before_in = decompressor.total_in();
        let before_out = decompressor.total_out();
        let status = decompressor
            .decompress(&input[offset..], &mut chunk, FlushDecompress::Sync)
            .map_err(|e| e.to_string())?;
        let consumed = (decompressor.total_in() - before_in) as usize;
        let produced = (decompressor.total_out() - before_out) as usize;
        output.extend_from_slice(&chunk[..produced]);
        offset += consumed;

        if matches!(status, flate2::Status::StreamEnd) {
            break;
        }
        if offset >= input.len() && produced < chunk.len() {
            break;
        }
        if consumed == 0 && produced == 0 {
            break;
        }
    }

    String::from_utf8(output).map_err(|e| e.to_string())
}

fn push_event(queue: &Arc<Mutex<Vec<UiGatewayEvent>>>, kind: &str, payload: Value) {
    if let Ok(mut q) = queue.lock() {
        if q.len() >= MAX_QUEUED_EVENTS {
            let drain_count = q.len() / 2;
            q.drain(0..drain_count);
        }
        q.push(UiGatewayEvent {
            kind: kind.to_string(),
            payload,
        });
    }
}
