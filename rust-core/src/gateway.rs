//! Resumable Discord Gateway v9 WebSocket client with zlib-stream decompression,
//! heartbeating, presence updates, voice session lifecycle, and automatic reconnect backoff.

use crate::fingerprint;
use crate::model::UiGatewayEvent;
use crate::voice::{self, VoiceAudioHub, VoiceCmd, VoiceConnectInfo};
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
const MAX_QUEUED_EVENTS: usize = 4096;

pub enum GatewayCmd {
    UpdatePresence { status: String, custom_text: Option<String> },
    VoiceStateUpdate {
        guild_id: Option<String>,
        channel_id: Option<String>,
        self_mute: bool,
        self_deaf: bool,
        self_video: bool,
    },
    StreamCreate {
        guild_id: String,
        channel_id: String,
    },
    StreamDelete {
        stream_key: String,
    },
    Shutdown,
}

#[derive(Default)]
struct PendingVoice {
    user_id: Option<String>,
    desired_guild_id: Option<String>,
    desired_channel_id: Option<String>,
    self_mute: bool,
    self_deaf: bool,
    self_video: bool,
    guild_id: Option<String>,
    channel_id: Option<String>,
    session_id: Option<String>,
    token: Option<String>,
    endpoint: Option<String>,
    active_key: Option<(String, String, String, String, String)>,
    voice_tx: Option<mpsc::UnboundedSender<VoiceCmd>>,
}

impl PendingVoice {
    fn shutdown_transport(&mut self) {
        if let Some(vtx) = self.voice_tx.take() {
            let _ = vtx.send(VoiceCmd::Shutdown);
        }
        self.active_key = None;
        self.session_id = None;
        self.token = None;
        self.endpoint = None;
    }

    fn clear_all(&mut self) {
        self.shutdown_transport();
        self.desired_guild_id = None;
        self.desired_channel_id = None;
        self.guild_id = None;
        self.channel_id = None;
        self.self_mute = false;
        self.self_deaf = false;
        self.self_video = false;
    }
}

#[derive(Default)]
struct ResumeState {
    session_id: Option<String>,
    resume_url: Option<String>,
    seq: Option<u64>,
}

static LAST_PLATFORMS: std::sync::Mutex<Option<std::collections::HashMap<String, String>>> =
    std::sync::Mutex::new(None);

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
    audio_hub: Arc<VoiceAudioHub>,
) -> mpsc::UnboundedSender<GatewayCmd> {
    let (cmd_tx, mut cmd_rx) = mpsc::unbounded_channel::<GatewayCmd>();

    tokio::spawn(async move {
        let mut resume = ResumeState::default();
        let mut presence = PresenceState::default();
        let mut pending_voice = PendingVoice::default();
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
                &mut pending_voice,
                &mut backoff_secs,
                &event_queue,
                &audio_hub,
                &mut cmd_rx,
            )
            .await;

            match outcome {
                SessionOutcome::Shutdown => {
                    pending_voice.clear_all();
                    push_event(&event_queue, "STATUS", json!({ "state": "DISCONNECTED" }));
                    break;
                }
                SessionOutcome::AuthFailed => {
                    pending_voice.clear_all();
                    push_event(&event_queue, "STATUS", json!({ "state": "AUTH_FAILED" }));
                    break;
                }
                SessionOutcome::Reconnect { clear_session, reason } => {
                    log::warn!("Gateway disconnected ({}), reconnecting in {}s", reason, backoff_secs);
                    if clear_session {
                        resume.session_id = None;
                        resume.resume_url = None;
                        resume.seq = None;
                        // Session is invalid; tear down stale voice transport so READY can cleanly rejoin or clear
                        if pending_voice.voice_tx.is_some() {
                            pending_voice.shutdown_transport();
                            push_event(&event_queue, "VOICE_STATUS", json!({ "state": "DISCONNECTED" }));
                        }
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
                                    Some(GatewayCmd::VoiceStateUpdate { guild_id, channel_id, self_mute, self_deaf, self_video }) => {
                                        if channel_id.is_none() {
                                            pending_voice.clear_all();
                                            push_event(&event_queue, "VOICE_STATUS", json!({ "state": "DISCONNECTED" }));
                                        } else {
                                            pending_voice.desired_guild_id = guild_id.clone();
                                            pending_voice.desired_channel_id = channel_id.clone();
                                            pending_voice.guild_id = guild_id;
                                            pending_voice.channel_id = channel_id;
                                            pending_voice.self_mute = self_mute;
                                            pending_voice.self_deaf = self_deaf;
                                            pending_voice.self_video = self_video;
                                        }
                                    }
                                    Some(GatewayCmd::StreamCreate { .. } | GatewayCmd::StreamDelete { .. }) => {}
                                }
                            }
                        }
                    }
                    if should_shutdown {
                        pending_voice.clear_all();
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
    pending_voice: &mut PendingVoice,
    backoff_secs: &mut u64,
    event_queue: &Arc<Mutex<Vec<UiGatewayEvent>>>,
    audio_hub: &Arc<VoiceAudioHub>,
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
                        pending_voice.clear_all();
                        let _ = sink.send(WsMessage::Close(None)).await;
                        return SessionOutcome::Shutdown;
                    }
                    Some(GatewayCmd::VoiceStateUpdate { guild_id, channel_id, self_mute, self_deaf, self_video }) => {
                        if channel_id.is_none() {
                            pending_voice.clear_all();
                        } else {
                            let changing_channel = pending_voice.desired_channel_id != channel_id
                                || pending_voice.desired_guild_id != guild_id;
                            if changing_channel {
                                pending_voice.shutdown_transport();
                            } else if let Some(ref vtx) = pending_voice.voice_tx {
                                let _ = vtx.send(VoiceCmd::SetMuteDeaf {
                                    self_mute,
                                    self_deaf,
                                });
                                let _ = vtx.send(VoiceCmd::SetVideo { active: self_video });
                            }
                            pending_voice.desired_guild_id = guild_id.clone();
                            pending_voice.desired_channel_id = channel_id.clone();
                            pending_voice.guild_id = guild_id.clone();
                            pending_voice.channel_id = channel_id.clone();
                            pending_voice.self_mute = self_mute;
                            pending_voice.self_deaf = self_deaf;
                            pending_voice.self_video = self_video;
                        }
                        let payload = json!({
                            "op": 4,
                            "d": {
                                "guild_id": guild_id,
                                "channel_id": channel_id,
                                "self_mute": self_mute,
                                "self_deaf": self_deaf,
                                "self_video": self_video
                            }
                        });
                        let _ = sink.send(WsMessage::Text(payload.to_string())).await;
                    }
                    Some(GatewayCmd::StreamCreate { guild_id, channel_id }) => {
                        if let Some(ref vtx) = pending_voice.voice_tx {
                            let _ = vtx.send(VoiceCmd::SetVideo { active: true });
                        }
                        let payload = json!({
                            "op": 18,
                            "d": {
                                "type": "guild",
                                "guild_id": guild_id,
                                "channel_id": channel_id,
                                "preferred_region": Value::Null
                            }
                        });
                        let _ = sink.send(WsMessage::Text(payload.to_string())).await;
                    }
                    Some(GatewayCmd::StreamDelete { stream_key }) => {
                        if let Some(ref vtx) = pending_voice.voice_tx {
                            let _ = vtx.send(VoiceCmd::SetVideo { active: pending_voice.self_video });
                        }
                        let payload = json!({
                            "op": 19,
                            "d": {
                                "stream_key": stream_key
                            }
                        });
                        let _ = sink.send(WsMessage::Text(payload.to_string())).await;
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
                            "READY_SUPPLEMENTAL" => {
                                for p in data["merged_presences"]["friends"].as_array().into_iter().flatten() {
                                    push_presence(event_queue, p);
                                }
                            }
                            "READY" => {
                                for p in data["presences"].as_array().into_iter().flatten() {
                                    push_presence(event_queue, p);
                                }
                                if let Ok(mut seen) = LAST_PLATFORMS.lock() {
                                    *seen = None;
                                }
                                // READY already carries every server's emoji; pass those on
                                // so the picker needs no request per server.
                                let guilds: Vec<_> = data["guilds"]
                                    .as_array()
                                    .into_iter()
                                    .flatten()
                                    .map(|g| json!({ "id": g["id"], "emojis": g["emojis"] }))
                                    .collect();
                                push_event(event_queue, "GUILD_EMOJIS", json!({ "guilds": guilds }));
                                *backoff_secs = 1;
                                if let Some(sid) = data.get("session_id").and_then(|s| s.as_str()) {
                                    resume.session_id = Some(sid.to_string());
                                    if let Ok(mut s) = SESSION_ID.write() {
                                        *s = sid.to_string();
                                    }
                                }
                                if let Some(rurl) = data.get("resume_gateway_url").and_then(|s| s.as_str()) {
                                    resume.resume_url = Some(rurl.to_string());
                                }
                                if let Some(user) = data.get("user") {
                                    if let Some(uid) = user.get("id").and_then(|s| s.as_str()) {
                                        pending_voice.user_id = Some(uid.to_string());
                                    }
                                    push_event(event_queue, "READY_USER", user.clone());
                                }
                                push_event(event_queue, "READY_SYNC", ready_sync(&data));
                                // Fresh gateway session: tear down any stale voice transport and
                                // cleanly restore the desired voice channel if the user was in one.
                                pending_voice.shutdown_transport();
                                if let (Some(gid), Some(cid)) = (
                                    pending_voice.desired_guild_id.clone(),
                                    pending_voice.desired_channel_id.clone(),
                                ) {
                                    pending_voice.guild_id = Some(gid.clone());
                                    pending_voice.channel_id = Some(cid.clone());
                                    let rejoin = json!({
                                        "op": 4,
                                        "d": {
                                            "guild_id": gid,
                                            "channel_id": cid,
                                            "self_mute": pending_voice.self_mute,
                                            "self_deaf": pending_voice.self_deaf,
                                            "self_video": pending_voice.self_video
                                        }
                                    });
                                    let _ = sink.send(WsMessage::Text(rejoin.to_string())).await;
                                } else {
                                    push_event(event_queue, "VOICE_STATUS", json!({ "state": "DISCONNECTED" }));
                                }
                                push_event(
                                    event_queue,
                                    "STATUS",
                                    json!({ "state": "CONNECTED", "resumed": false }),
                                );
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
                            "VOICE_STATE_UPDATE" => {
                                if let Some(uid) = data.get("user_id").and_then(|s| s.as_str()) {
                                    if pending_voice.user_id.as_deref() == Some(uid) {
                                        pending_voice.session_id = data.get("session_id").and_then(|s| s.as_str()).map(|s| s.to_string());
                                        pending_voice.channel_id = data.get("channel_id").and_then(|s| s.as_str()).map(|s| s.to_string());
                                        if pending_voice.channel_id.is_none() {
                                            pending_voice.clear_all();
                                        } else {
                                            pending_voice.desired_channel_id = pending_voice.channel_id.clone();
                                            if let Some(gid) = data.get("guild_id").and_then(|s| s.as_str()) {
                                                pending_voice.guild_id = Some(gid.to_string());
                                                pending_voice.desired_guild_id = Some(gid.to_string());
                                            }
                                            maybe_start_voice(pending_voice, event_queue, audio_hub);
                                        }
                                    }
                                }
                                push_event(event_queue, "VOICE_STATE_UPDATE", data);
                            }
                            "STREAM_CREATE" | "STREAM_DELETE" | "STREAM_SERVER_UPDATE" => {
                                push_event(event_queue, event_name, data);
                            }
                            "VOICE_SERVER_UPDATE" => {
                                pending_voice.token = data.get("token").and_then(|s| s.as_str()).map(|s| s.to_string());
                                pending_voice.endpoint = data.get("endpoint").and_then(|s| s.as_str()).map(|s| s.to_string());
                                if let Some(gid) = data.get("guild_id").and_then(|s| s.as_str()) {
                                    pending_voice.guild_id = Some(gid.to_string());
                                }
                                maybe_start_voice(pending_voice, event_queue, audio_hub);
                            }
                            "MESSAGE_CREATE"
                            | "MESSAGE_UPDATE"
                            | "MESSAGE_ACK"
                            | "MESSAGE_DELETE"
                            | "MESSAGE_DELETE_BULK"
                            | "TYPING_START"
                            | "INTERACTION_MODAL_CREATE"
                            | "USER_GUILD_SETTINGS_UPDATE"
                            | "MESSAGE_REACTION_ADD"
                            | "MESSAGE_REACTION_REMOVE"
                            | "CHANNEL_CREATE"
                            | "CHANNEL_UPDATE"
                            | "CHANNEL_DELETE"
                            | "CALL_CREATE"
                            | "CALL_UPDATE"
                            | "CALL_DELETE"
                            | "VOICE_CHANNEL_EFFECT_SEND" => {
                                push_event(event_queue, event_name, data);
                            }
                            "GUILD_MEMBER_UPDATE" => {
                                push_event(event_queue, event_name, data);
                            }
                            "PRESENCE_UPDATE" => {
                                // Very frequent: forward only when someone's platforms change.
                                let user_id = data["user"]["id"].as_str().unwrap_or_default().to_string();
                                let platforms: Vec<&str> = ["desktop", "mobile", "web"]
                                    .into_iter()
                                    .filter(|p| data["client_status"].get(*p).is_some())
                                    .collect();
                                let joined = platforms.join(",");
                                // Type 4 is the custom status, not an activity.
                                let activities: Vec<_> = data["activities"]
                                    .as_array()
                                    .into_iter()
                                    .flatten()
                                    .filter(|a| a["type"] != 4)
                                    .map(|a| json!({
                                        "type": a["type"],
                                        "name": a["name"],
                                        "details": a["details"],
                                        "state": a["state"],
                                        "image": a["assets"]["large_image"]
                                    }))
                                    .collect();
                                let status = data["status"].as_str().unwrap_or("offline");
                                let seen_value = format!("{joined}{status}{}", json!(activities));
                                let changed = LAST_PLATFORMS.lock().map_or(false, |mut seen| {
                                    let seen = seen.get_or_insert_with(Default::default);
                                    seen.insert(user_id.clone(), seen_value.clone()).as_ref() != Some(&seen_value)
                                });
                                if changed && !user_id.is_empty() {
                                    push_event(
                                        event_queue,
                                        event_name,
                                        json!({ "user_id": user_id, "status": status, "platforms": joined, "activities": activities }),
                                    );
                                }
                            }
                            "GUILD_CREATE" | "GUILD_UPDATE" | "GUILD_DELETE" => {
                                // Only lightweight guild fields are needed; full GUILD_CREATE can be megabytes.
                                push_event(
                                    event_queue,
                                    event_name,
                                    json!({
                                        "id": data.get("id"),
                                        "name": data.get("name"),
                                        "icon": data.get("icon"),
                                        "unavailable": data.get("unavailable")
                                    }),
                                );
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

fn is_ephemeral_event(kind: &str) -> bool {
    matches!(kind, "TYPING_START" | "VOICE_SPEAKING")
}

fn is_critical_event(kind: &str) -> bool {
    matches!(
        kind,
        "STATUS" | "READY_USER" | "VOICE_STATUS" | "VOICE_STATE_UPDATE" | "EVENTS_DROPPED"
    )
}

pub(crate) fn push_event(queue: &Arc<Mutex<Vec<UiGatewayEvent>>>, kind: &str, payload: Value) {
    if let Ok(mut q) = queue.lock() {
        if q.len() >= MAX_QUEUED_EVENTS {
            // First evict low-priority ephemeral events so important events are never lost
            q.retain(|ev| !is_ephemeral_event(&ev.kind));
        }
        if q.len() >= MAX_QUEUED_EVENTS {
            // If still full, evict the oldest non-critical event (or oldest overall as a strict cap)
            if let Some(pos) = q.iter().position(|ev| !is_critical_event(&ev.kind)) {
                q.remove(pos);
            } else if !q.is_empty() {
                q.remove(0);
            }
            if !q.iter().any(|ev| ev.kind == "EVENTS_DROPPED") {
                if q.len() >= MAX_QUEUED_EVENTS && !q.is_empty() {
                    q.remove(0);
                }
                q.push(UiGatewayEvent {
                    kind: "EVENTS_DROPPED".to_string(),
                    payload: json!({ "resync": true }),
                });
            }
        }
        while q.len() >= MAX_QUEUED_EVENTS && !q.is_empty() {
            q.remove(0);
        }
        q.push(UiGatewayEvent {
            kind: kind.to_string(),
            payload,
        });
    }
}

fn maybe_start_voice(
    pending: &mut PendingVoice,
    event_queue: &Arc<Mutex<Vec<UiGatewayEvent>>>,
    audio_hub: &Arc<VoiceAudioHub>,
) {
    let (Some(gid), Some(cid), Some(uid), Some(sid), Some(tok), Some(ep)) = (
        pending.guild_id.clone(),
        pending.channel_id.clone(),
        pending.user_id.clone(),
        pending.session_id.clone(),
        pending.token.clone(),
        pending.endpoint.clone(),
    ) else {
        return;
    };

    let new_key = (
        gid.clone(),
        cid.clone(),
        sid.clone(),
        tok.clone(),
        ep.clone(),
    );
    if let Some(ref tx) = pending.voice_tx {
        if !tx.is_closed() && pending.active_key.as_ref() == Some(&new_key) {
            return;
        }
        if tx.is_closed() {
            pending.active_key = None;
        }
    }
    if let Some(old) = pending.voice_tx.take() {
        let _ = old.send(VoiceCmd::Shutdown);
    }
    let tx = voice::spawn_voice_session(
        VoiceConnectInfo {
            guild_id: gid,
            channel_id: cid,
            user_id: uid,
            session_id: sid,
            token: tok,
            endpoint: ep,
            self_mute: pending.self_mute,
            self_deaf: pending.self_deaf,
        },
        Arc::clone(event_queue),
        Arc::clone(audio_hub),
    );
    pending.active_key = Some(new_key);
    pending.voice_tx = Some(tx);
}

/// Gateway session, which Discord requires on interactions.
pub static SESSION_ID: std::sync::RwLock<String> = std::sync::RwLock::new(String::new());

/// Unread channels and muted servers, worked out from READY.
fn ready_sync(data: &serde_json::Value) -> serde_json::Value {
    use serde_json::Value;
    // Either a bare array or `{ "entries": [...] }`, depending on capabilities.
    fn list(v: &Value) -> &[Value] {
        v.as_array().or_else(|| v["entries"].as_array()).map(Vec::as_slice).unwrap_or(&[])
    }
    fn snowflake(v: &Value) -> u64 {
        v.as_str().and_then(|s| s.parse().ok()).unwrap_or(0)
    }
    let muted: Vec<&str> = list(&data["user_guild_settings"])
        .iter()
        .filter(|g| g["muted"].as_bool() == Some(true))
        .filter_map(|g| g["guild_id"].as_str())
        .collect();
    let muted_channels: std::collections::HashSet<&str> = list(&data["user_guild_settings"])
        .iter()
        .flat_map(|g| list(&g["channel_overrides"]))
        .filter(|o| o["muted"].as_bool() == Some(true))
        .filter_map(|o| o["channel_id"].as_str())
        .collect();
    let mut latest = std::collections::HashMap::new();
    for guild in list(&data["guilds"]) {
        let id = guild["id"].as_str().or_else(|| guild["properties"]["id"].as_str()).unwrap_or("");
        for c in list(&guild["channels"]) {
            if let Some(cid) = c["id"].as_str() {
                let quiet = muted.contains(&id) || muted_channels.contains(cid);
                latest.insert(cid, (snowflake(&c["last_message_id"]), quiet, id));
            }
        }
    }
    for c in list(&data["private_channels"]) {
        if let Some(cid) = c["id"].as_str() {
            latest.insert(cid, (snowflake(&c["last_message_id"]), muted_channels.contains(cid), ""));
        }
    }
    let unread: Vec<&str> = list(&data["read_state"])
        .iter()
        .filter_map(|r| {
            let id = r["id"].as_str()?;
            let (last, is_muted, _) = *latest.get(id)?;
            let pinged = r["mention_count"].as_u64().unwrap_or(0) > 0;
            (pinged || (!is_muted && last > snowflake(&r["last_message_id"]))).then_some(id)
        })
        .collect();
    let mentions: serde_json::Map<String, Value> = list(&data["read_state"])
        .iter()
        .filter(|r| r["mention_count"].as_u64().unwrap_or(0) > 0)
        .filter_map(|r| Some((r["id"].as_str()?.to_string(), r["mention_count"].clone())))
        .collect();
    let unread_guilds: std::collections::HashSet<&str> = unread
        .iter()
        .filter_map(|id| latest.get(*id).map(|entry| entry.2))
        .filter(|guild| !guild.is_empty())
        .collect();
    let notify = list(&data["user_guild_settings"]);
    serde_json::json!({ "unread": unread, "unread_guilds": unread_guilds, "muted_guilds": muted, "mentions": mentions, "notify": notify })
}

/// A starting presence, forwarded in the shape of the live event.
fn push_presence(queue: &Arc<Mutex<Vec<UiGatewayEvent>>>, p: &serde_json::Value) {
    let Some(id) = p["user_id"].as_str().or_else(|| p["user"]["id"].as_str()) else { return };
    let activities: Vec<_> = p["activities"]
        .as_array()
        .into_iter()
        .flatten()
        .filter(|a| a["type"] != 4)
        .map(|a| serde_json::json!({ "type": a["type"], "name": a["name"], "details": a["details"], "state": a["state"], "image": a["assets"]["large_image"] }))
        .collect();
    let platforms: Vec<&str> = ["desktop", "mobile", "web"].into_iter().filter(|k| p["client_status"].get(*k).is_some()).collect();
    push_event(queue, "PRESENCE_UPDATE", serde_json::json!({ "user_id": id, "status": p["status"], "platforms": platforms.join(","), "activities": activities }));
}
