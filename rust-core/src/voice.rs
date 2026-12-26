//! Complete Discord Voice Gateway v8 + UDP RTP + AEAD XChaCha20-Poly1305 + DAVE (MLS) E2EE engine.

use crate::gateway::push_event;
use crate::model::UiGatewayEvent;
use crate::voice_crypto::{
    rtp_header, rtp_header_video, DaveManager, RtpTransport, H264_PAYLOAD_TYPE,
    H264_RTX_PAYLOAD_TYPE, MAX_PACKET, MODE_AEAD_XCHACHA20, OPUS_PAYLOAD_TYPE, OPUS_SILENCE,
};
use futures_util::{SinkExt, StreamExt};
use serde_json::{json, Value};
use std::collections::{HashMap, VecDeque};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};
use tokio::net::UdpSocket;
use tokio::sync::mpsc;
use tokio_tungstenite::tungstenite::Message as WsMessage;
use zeroize::Zeroizing;

const MAX_INBOUND_AUDIO_PACKETS: usize = 128;
const MAX_INBOUND_VIDEO_FRAMES: usize = 90;
const MAX_VOICE_RESUME_ATTEMPTS: u32 = 5;
const MAX_RTP_VIDEO_PAYLOAD: usize = 1140;

pub enum VoiceCmd {
    SendOpus(Vec<u8>),
    SendVideoH264(Vec<u8>),
    SetVideo { active: bool },
    SetMuteDeaf { self_mute: bool, self_deaf: bool },
    Shutdown,
}

#[derive(Default)]
pub struct VoiceAudioHub {
    pub active_gen: AtomicU64,
    pub outbound_tx: Mutex<Option<mpsc::UnboundedSender<VoiceCmd>>>,
    pub inbound_rx: Mutex<VecDeque<(u32, Vec<u8>)>>,
    pub inbound_video_rx: Mutex<VecDeque<(u32, Vec<u8>)>>,
}

impl VoiceAudioHub {
    pub fn send_opus(&self, opus: Vec<u8>) {
        if let Ok(guard) = self.outbound_tx.lock() {
            if let Some(ref tx) = *guard {
                let _ = tx.send(VoiceCmd::SendOpus(opus));
            }
        }
    }

    pub fn send_video_h264(&self, frame: Vec<u8>) {
        if let Ok(guard) = self.outbound_tx.lock() {
            if let Some(ref tx) = *guard {
                let _ = tx.send(VoiceCmd::SendVideoH264(frame));
            }
        }
    }

    pub fn set_video(&self, active: bool) {
        if let Ok(guard) = self.outbound_tx.lock() {
            if let Some(ref tx) = *guard {
                let _ = tx.send(VoiceCmd::SetVideo { active });
            }
        }
    }

    pub fn push_inbound_video(&self, ssrc: u32, frame: Vec<u8>) {
        if let Ok(mut q) = self.inbound_video_rx.lock() {
            if q.len() >= MAX_INBOUND_VIDEO_FRAMES {
                if is_h264_keyframe(&frame) {
                    // Drop stale queued frames for this SSRC so decoder jumps cleanly to the new keyframe
                    q.retain(|(s, _)| *s != ssrc);
                }
                while q.len() >= MAX_INBOUND_VIDEO_FRAMES {
                    if let Some(pos) = q.iter().position(|(_, f)| !is_h264_keyframe(f)) {
                        q.remove(pos);
                    } else {
                        q.pop_front();
                    }
                }
            }
            q.push_back((ssrc, frame));
        }
    }

    /// Drain queued inbound H.264 Annex-B video frames into binary format:
    /// repeated `[4-byte BE ssrc][4-byte BE len][len bytes h264_annexb]`.
    pub fn drain_inbound_video_packed(&self) -> Vec<u8> {
        let mut out = Vec::new();
        if let Ok(mut q) = self.inbound_video_rx.lock() {
            while let Some((ssrc, frame)) = q.pop_front() {
                if frame.is_empty() || frame.len() > 2 * 1024 * 1024 {
                    continue;
                }
                out.extend_from_slice(&ssrc.to_be_bytes());
                out.extend_from_slice(&(frame.len() as u32).to_be_bytes());
                out.extend_from_slice(&frame);
            }
        }
        out
    }

    pub fn set_mute_deaf(&self, self_mute: bool, self_deaf: bool) {
        if let Ok(guard) = self.outbound_tx.lock() {
            if let Some(ref tx) = *guard {
                let _ = tx.send(VoiceCmd::SetMuteDeaf {
                    self_mute,
                    self_deaf,
                });
            }
        }
    }

    pub fn push_inbound(&self, ssrc: u32, opus: Vec<u8>) {
        if let Ok(mut q) = self.inbound_rx.lock() {
            if q.len() >= MAX_INBOUND_AUDIO_PACKETS {
                q.pop_front();
            }
            q.push_back((ssrc, opus));
        }
    }

    /// Drain all queued inbound Opus frames into compact binary format:
    /// repeated `[4-byte BE ssrc][2-byte BE len][len bytes opus]`.
    pub fn drain_inbound_packed(&self) -> Vec<u8> {
        let mut out = Vec::new();
        if let Ok(mut q) = self.inbound_rx.lock() {
            while let Some((ssrc, opus)) = q.pop_front() {
                if opus.len() > u16::MAX as usize {
                    continue;
                }
                out.extend_from_slice(&ssrc.to_be_bytes());
                out.extend_from_slice(&(opus.len() as u16).to_be_bytes());
                out.extend_from_slice(&opus);
            }
        }
        out
    }

    pub fn clear_inbound(&self) {
        if let Ok(mut q) = self.inbound_rx.lock() {
            q.clear();
        }
        if let Ok(mut vq) = self.inbound_video_rx.lock() {
            vq.clear();
        }
    }
}

#[derive(Clone, Debug)]
pub struct VoiceConnectInfo {
    pub guild_id: String,
    pub channel_id: String,
    pub user_id: String,
    pub session_id: String,
    pub token: String,
    pub endpoint: String,
    pub self_mute: bool,
    pub self_deaf: bool,
}

pub fn spawn_voice_session(
    info: VoiceConnectInfo,
    event_queue: Arc<Mutex<Vec<UiGatewayEvent>>>,
    audio_hub: Arc<VoiceAudioHub>,
) -> mpsc::UnboundedSender<VoiceCmd> {
    let (tx, mut rx) = mpsc::unbounded_channel::<VoiceCmd>();

    let my_gen = audio_hub.active_gen.fetch_add(1, Ordering::SeqCst) + 1;
    if let Ok(mut guard) = audio_hub.outbound_tx.lock() {
        *guard = Some(tx.clone());
    }
    audio_hub.clear_inbound();

    struct VoiceCleanupGuard {
        audio_hub: Arc<VoiceAudioHub>,
        my_gen: u64,
    }

    impl Drop for VoiceCleanupGuard {
        fn drop(&mut self) {
            if self.audio_hub.active_gen.load(Ordering::SeqCst) == self.my_gen {
                if let Ok(mut guard) = self.audio_hub.outbound_tx.lock() {
                    *guard = None;
                }
                self.audio_hub.clear_inbound();
            }
        }
    }

    tokio::spawn(async move {
        let _cleanup_guard = VoiceCleanupGuard {
            audio_hub: Arc::clone(&audio_hub),
            my_gen,
        };
        push_event(
            &event_queue,
            "VOICE_STATUS",
            json!({
                "state": "CONNECTING",
                "guild_id": info.guild_id,
                "channel_id": info.channel_id
            }),
        );

        let user_id_u64 = match info.user_id.parse::<u64>() {
            Ok(v) if v != 0 => v,
            _ => {
                emit_voice_error(&event_queue, "Invalid voice user ID");
                return;
            }
        };
        let channel_id_u64 = match info.channel_id.parse::<u64>() {
            Ok(v) if v != 0 => v,
            _ => {
                emit_voice_error(&event_queue, "Invalid voice channel ID");
                return;
            }
        };

        let mut dave = match DaveManager::new(user_id_u64, channel_id_u64) {
            Ok(d) => d,
            Err(e) => {
                emit_voice_error(&event_queue, e);
                return;
            }
        };

        let clean_ep = info
            .endpoint
            .trim()
            .trim_start_matches("wss://")
            .trim_start_matches("https://")
            .trim_end_matches('/');
        if clean_ep.is_empty() {
            emit_voice_error(&event_queue, "Voice server returned an empty endpoint");
            return;
        }
        let url = format!("wss://{}/?v=8", clean_ep);

        let mut nonce: u64 = 1;
        let mut seq_ack: i64 = -1;

        let mut keepalive_timer = tokio::time::interval(Duration::from_secs(5));
        keepalive_timer.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
        let mut keepalive_seq: u64 = 1;

        let mut tick_timer = tokio::time::interval(Duration::from_millis(20));
        tick_timer.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);

        let mut udp_socket: Option<UdpSocket> = None;
        let mut transport: Option<RtpTransport> = None;
        let mut my_ssrc: u32 = 0;
        let mut rtp_seq: u16 = 1;
        let mut rtp_ts: u32 = 0;
        let mut video_seq: u16 = 1;
        let mut video_ts: u32 = 0;
        let mut video_active: bool = false;
        let mut ssrc_to_user: HashMap<u32, u64> = HashMap::new();
        let mut video_ssrc_to_user: HashMap<u32, u64> = HashMap::new();
        let mut video_reasm: HashMap<u32, VideoReasmState> = HashMap::new();

        let mut self_mute = info.self_mute;
        let mut self_deaf = info.self_deaf;
        let mut is_speaking = false;
        let mut last_opus_sent_at: Option<Instant> = None;
        let mut trailing_silence_left: u8 = 0;
        let mut secured_at: Option<Instant> = None;
        let mut connected_announced = false;
        let mut last_hb_sent: Option<Instant> = None;
        let mut last_ping_ms: u64 = 0;
        let mut tx_packets: u64 = 0;
        let mut rx_packets: u64 = 0;
        let mut last_stats_emit = Instant::now();

        let mut recv_buf = [0u8; MAX_PACKET];
        let mut had_error = false;
        let mut requested_shutdown = false;
        let mut has_identified = false;
        let mut resume_attempts: u32 = 0;
        let mut resume_backoff_secs: u64 = 1;

        'voice_reconnect: loop {
            let (ws_stream, _) = match tokio::time::timeout(
                Duration::from_secs(15),
                tokio_tungstenite::connect_async(&url),
            )
            .await
            {
                Ok(Ok(pair)) => pair,
                Ok(Err(e)) => {
                    if has_identified && resume_attempts < MAX_VOICE_RESUME_ATTEMPTS {
                        resume_attempts += 1;
                        let sleep = tokio::time::sleep(Duration::from_secs(resume_backoff_secs));
                        tokio::pin!(sleep);
                        loop {
                            tokio::select! {
                                _ = &mut sleep => break,
                                cmd = rx.recv() => {
                                    if matches!(cmd, None | Some(VoiceCmd::Shutdown)) {
                                        requested_shutdown = true;
                                        break 'voice_reconnect;
                                    }
                                }
                            }
                        }
                        resume_backoff_secs = (resume_backoff_secs * 2).min(10);
                        continue 'voice_reconnect;
                    }
                    emit_voice_error(&event_queue, format!("Voice WS error: {}", e));
                    had_error = true;
                    break 'voice_reconnect;
                }
                Err(_) => {
                    if has_identified && resume_attempts < MAX_VOICE_RESUME_ATTEMPTS {
                        resume_attempts += 1;
                        let sleep = tokio::time::sleep(Duration::from_secs(resume_backoff_secs));
                        tokio::pin!(sleep);
                        loop {
                            tokio::select! {
                                _ = &mut sleep => break,
                                cmd = rx.recv() => {
                                    if matches!(cmd, None | Some(VoiceCmd::Shutdown)) {
                                        requested_shutdown = true;
                                        break 'voice_reconnect;
                                    }
                                }
                            }
                        }
                        resume_backoff_secs = (resume_backoff_secs * 2).min(10);
                        continue 'voice_reconnect;
                    }
                    emit_voice_error(&event_queue, "Voice WS connection timed out");
                    had_error = true;
                    break 'voice_reconnect;
                }
            };

            let (mut sink, mut stream) = ws_stream.split();

            let auth_msg = if has_identified {
                json!({
                    "op": 7,
                    "d": {
                        "server_id": info.guild_id,
                        "session_id": info.session_id,
                        "token": info.token,
                        "seq_ack": seq_ack
                    }
                })
            } else {
                json!({
                    "op": 0,
                    "d": {
                        "server_id": info.guild_id,
                        "user_id": info.user_id,
                        "session_id": info.session_id,
                        "token": info.token,
                        "max_dave_protocol_version": 1
                    }
                })
            };
            if let Err(e) = sink.send(WsMessage::Text(auth_msg.to_string())).await {
                if has_identified && resume_attempts < MAX_VOICE_RESUME_ATTEMPTS {
                    resume_attempts += 1;
                    tokio::time::sleep(Duration::from_secs(resume_backoff_secs)).await;
                    resume_backoff_secs = (resume_backoff_secs * 2).min(10);
                    continue 'voice_reconnect;
                }
                emit_voice_error(&event_queue, format!("Voice auth send failed: {}", e));
                had_error = true;
                break 'voice_reconnect;
            }
            has_identified = true;

            let mut hb_timer = tokio::time::interval(Duration::from_secs(15));
            hb_timer.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
            let mut hb_active = false;
            let mut waiting_for_ack = false;
            let mut should_resume = false;
            let mut last_disconnect_reason = String::new();

            loop {
            tokio::select! {
                _ = hb_timer.tick(), if hb_active => {
                    if waiting_for_ack {
                        let _ = sink.send(WsMessage::Close(None)).await;
                        should_resume = true;
                        last_disconnect_reason = "Voice heartbeat ACK timeout".to_string();
                        break;
                    }
                    nonce = nonce.wrapping_add(1);
                    let hb = json!({
                        "op": 3,
                        "d": {
                            "t": nonce,
                            "seq_ack": seq_ack
                        }
                    });
                    if let Err(e) = sink.send(WsMessage::Text(hb.to_string())).await {
                        should_resume = true;
                        last_disconnect_reason = format!("Voice heartbeat send failed: {}", e);
                        break;
                    }
                    waiting_for_ack = true;
                    last_hb_sent = Some(Instant::now());
                }
                _ = keepalive_timer.tick(), if udp_socket.is_some() => {
                    if let Some(ref sock) = udp_socket {
                        keepalive_seq = keepalive_seq.wrapping_add(1);
                        let _ = sock.send(&keepalive_seq.to_le_bytes()).await;
                    }
                }
                _ = tick_timer.tick() => {
                    if connected_announced && last_stats_emit.elapsed() >= Duration::from_secs(2) {
                        last_stats_emit = Instant::now();
                        push_event(
                            &event_queue,
                            "VOICE_STATS",
                            json!({
                                "ping_ms": last_ping_ms,
                                "tx_packets": tx_packets,
                                "rx_packets": rx_packets,
                                "dave": dave.ready
                            }),
                        );
                    }
                    // If alone in channel after grace window, enter sole-member waiting mode so UI shows Connected
                    if let Some(sec_time) = secured_at {
                        let sole_ready = (sec_time.elapsed() >= Duration::from_millis(700)
                            && dave.should_wait_for_peer())
                            || (sec_time.elapsed() >= Duration::from_millis(2500)
                                && transport.is_some()
                                && !dave.ready
                                && !dave.waiting
                                && !dave.transitioning()
                                && dave.alone());
                        if sole_ready {
                            if dave.enter_sole_member_waiting().is_ok() && !connected_announced {
                                connected_announced = true;
                                push_event(
                                    &event_queue,
                                    "VOICE_STATUS",
                                    json!({
                                        "state": "CONNECTED",
                                        "guild_id": info.guild_id,
                                        "channel_id": info.channel_id,
                                        "dave_e2ee": !dave.is_transport_only()
                                    }),
                                );
                            }
                        }
                    }

                    // Announce CONNECTED once AEAD transport + DAVE are both ready
                    if transport.is_some() && dave.ready && !connected_announced {
                        connected_announced = true;
                        push_event(
                            &event_queue,
                            "VOICE_STATUS",
                            json!({
                                "state": "CONNECTED",
                                "guild_id": info.guild_id,
                                "channel_id": info.channel_id,
                                "dave_e2ee": !dave.is_transport_only()
                            }),
                        );
                    }

                    // Send trailing Opus silence frames & speaking=0 when mic goes quiet
                    if is_speaking {
                        let idle = last_opus_sent_at
                            .map(|t| t.elapsed() >= Duration::from_millis(120))
                            .unwrap_or(true);
                        if idle {
                            if trailing_silence_left > 0 {
                                trailing_silence_left -= 1;
                                if let (Some(ref sock), Some(ref mut crypto)) = (&udp_socket, &mut transport) {
                                    if dave.can_send() {
                                        if let Ok(enc_opus) = dave.encrypt_opus(&OPUS_SILENCE) {
                                            let hdr = rtp_header(rtp_seq, rtp_ts, my_ssrc);
                                            rtp_seq = rtp_seq.wrapping_add(1);
                                            rtp_ts = rtp_ts.wrapping_add(960);
                                            if let Ok(pkt) = crypto.seal(&hdr, &enc_opus) {
                                                if sock.send(&pkt).await.is_ok() { tx_packets = tx_packets.wrapping_add(1); }
                                            }
                                        }
                                    }
                                }
                            } else {
                                is_speaking = false;
                                let sp = json!({
                                    "op": 5,
                                    "d": { "speaking": 0, "delay": 0, "ssrc": my_ssrc }
                                });
                                let _ = sink.send(WsMessage::Text(sp.to_string())).await;
                            }
                        }
                    }
                }
                udp_res = async {
                    match &udp_socket {
                        Some(sock) => sock.recv(&mut recv_buf).await,
                        None => std::future::pending().await,
                    }
                } => {
                    if let Ok(n) = udp_res {
                        if !self_deaf && dave.ready {
                            if let Some(ref crypto) = transport {
                                if let Some(rtp) = crypto.open(&recv_buf[..n]) {
                                    if rtp.payload_type == OPUS_PAYLOAD_TYPE {
                                        if rtp.ssrc != my_ssrc {
                                            if let Some(&uid) = ssrc_to_user.get(&rtp.ssrc) {
                                                if dave.contains(uid) {
                                                    if let Some(opus) = dave.decrypt_audio(uid, &rtp.payload) {
                                                        rx_packets = rx_packets.wrapping_add(1);
                                                        audio_hub.push_inbound(rtp.ssrc, opus);
                                                    }
                                                }
                                            }
                                        }
                                    } else if rtp.payload_type == H264_PAYLOAD_TYPE {
                                        let my_video_ssrc = my_ssrc.wrapping_add(1);
                                        if rtp.ssrc != my_video_ssrc {
                                            if let Some(full_frame) = reassemble_h264_frame(
                                                &mut video_reasm,
                                                rtp.ssrc,
                                                rtp.sequence,
                                                rtp.timestamp,
                                                rtp.marker,
                                                &rtp.payload,
                                            ) {
                                                let uid_opt = video_ssrc_to_user
                                                    .get(&rtp.ssrc)
                                                    .or_else(|| ssrc_to_user.get(&rtp.ssrc))
                                                    .copied();
                                                let decoded_frame = if dave.is_transport_only() {
                                                    Some(full_frame)
                                                } else {
                                                    match uid_opt {
                                                        Some(uid) if dave.contains(uid) => {
                                                            dave.decrypt_video(uid, &full_frame)
                                                        }
                                                        _ => None,
                                                    }
                                                };
                                                if let Some(clean_frame) = decoded_frame {
                                                    rx_packets = rx_packets.wrapping_add(1);
                                                    audio_hub.push_inbound_video(rtp.ssrc, clean_frame);
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                cmd = rx.recv() => {
                    match cmd {
                        None | Some(VoiceCmd::Shutdown) => {
                            requested_shutdown = true;
                            let _ = sink.send(WsMessage::Close(None)).await;
                            break;
                        }
                        Some(VoiceCmd::SetMuteDeaf { self_mute: m, self_deaf: d }) => {
                            self_mute = m;
                            self_deaf = d;
                            if self_deaf {
                                audio_hub.clear_inbound();
                            }
                            if self_mute && is_speaking {
                                is_speaking = false;
                                trailing_silence_left = 0;
                                let sp = json!({
                                    "op": 5,
                                    "d": { "speaking": 0, "delay": 0, "ssrc": my_ssrc }
                                });
                                let _ = sink.send(WsMessage::Text(sp.to_string())).await;
                            }
                        }
                        Some(VoiceCmd::SendOpus(opus)) => {
                            if self_mute || opus.is_empty() || !dave.can_send() {
                                continue;
                            }
                            let (Some(ref sock), Some(ref mut crypto)) = (&udp_socket, &mut transport) else {
                                continue;
                            };
                            if !is_speaking {
                                is_speaking = true;
                                let sp = json!({
                                    "op": 5,
                                    "d": { "speaking": 1, "delay": 0, "ssrc": my_ssrc }
                                });
                                let _ = sink.send(WsMessage::Text(sp.to_string())).await;
                            }
                            last_opus_sent_at = Some(Instant::now());
                            trailing_silence_left = 5;
                            if let Ok(enc_opus) = dave.encrypt_opus(&opus) {
                                let hdr = rtp_header(rtp_seq, rtp_ts, my_ssrc);
                                rtp_seq = rtp_seq.wrapping_add(1);
                                rtp_ts = rtp_ts.wrapping_add(960);
                                if let Ok(pkt) = crypto.seal(&hdr, &enc_opus) {
                                    if sock.send(&pkt).await.is_ok() {
                                        tx_packets = tx_packets.wrapping_add(1);
                                    }
                                }
                            }
                        }
                        Some(VoiceCmd::SetVideo { active }) => {
                            video_active = active;
                            if my_ssrc != 0 {
                                let v_ssrc = if active { my_ssrc.wrapping_add(1) } else { 0 };
                                let rtx_ssrc = if active { my_ssrc.wrapping_add(2) } else { 0 };
                                let op12 = json!({
                                    "op": 12,
                                    "d": {
                                        "audio_ssrc": my_ssrc,
                                        "video_ssrc": v_ssrc,
                                        "rtx_ssrc": rtx_ssrc,
                                        "streams": if active {
                                            json!([{
                                                "type": "video",
                                                "rid": "100",
                                                "ssrc": v_ssrc,
                                                "rtx_ssrc": rtx_ssrc,
                                                "active": true,
                                                "quality": 100,
                                                "max_bitrate": 2500000,
                                                "max_framerate": 30
                                            }])
                                        } else {
                                            json!([])
                                        }
                                    }
                                });
                                let _ = sink.send(WsMessage::Text(op12.to_string())).await;
                            }
                        }
                        Some(VoiceCmd::SendVideoH264(frame)) => {
                            if !video_active || frame.is_empty() || my_ssrc == 0 || !dave.can_send() {
                                continue;
                            }
                            let (Some(ref sock), Some(ref mut crypto)) = (&udp_socket, &mut transport) else {
                                continue;
                            };
                            let v_ssrc = my_ssrc.wrapping_add(1);
                            let Ok(payload_to_send) = dave.encrypt_video_h264(&frame) else {
                                continue;
                            };
                            let rtp_chunks = packetize_h264_rfc6184(&payload_to_send, MAX_RTP_VIDEO_PAYLOAD);
                            let total = rtp_chunks.len();
                            video_ts = video_ts.wrapping_add(3000);
                            for (idx, chunk) in rtp_chunks.into_iter().enumerate() {
                                let marker = idx + 1 == total;
                                let hdr = rtp_header_video(video_seq, video_ts, v_ssrc, marker);
                                video_seq = video_seq.wrapping_add(1);
                                if let Ok(pkt) = crypto.seal(&hdr, &chunk) {
                                    if sock.send(&pkt).await.is_ok() {
                                        tx_packets = tx_packets.wrapping_add(1);
                                    }
                                }
                            }
                        }
                    }
                }
                msg = stream.next() => {
                    let frame = match msg {
                        Some(Ok(m)) => m,
                        Some(Err(e)) => {
                            should_resume = true;
                            last_disconnect_reason = format!("Voice WS read error: {}", e);
                            break;
                        }
                        None => {
                            should_resume = true;
                            last_disconnect_reason = "Voice WS closed unexpectedly".to_string();
                            break;
                        }
                    };
                    match frame {
                        WsMessage::Ping(p) => {
                            let _ = sink.send(WsMessage::Pong(p)).await;
                        }
                        WsMessage::Close(close_frame) => {
                            let code = close_frame.as_ref().map(|c| u16::from(c.code)).unwrap_or(1000);
                            // Only transient close codes (1001, 1005, 1006, 4015) are resumable on Discord Voice.
                            if matches!(code, 1001 | 1005 | 1006 | 4015) {
                                should_resume = true;
                                last_disconnect_reason = format!("Voice WS closed with code {}", code);
                            } else if code != 1000 {
                                emit_voice_error(
                                    &event_queue,
                                    format!("Voice WS closed with code {}", code),
                                );
                                had_error = true;
                            }
                            break;
                        }
                        WsMessage::Binary(bytes) => {
                            if bytes.len() < 3 {
                                continue;
                            }
                            seq_ack = i64::from(u16::from_be_bytes([bytes[0], bytes[1]]));
                            if dave.is_transport_only() {
                                continue;
                            }
                            let opcode = bytes[2];
                            let data = &bytes[3..];
                            match opcode {
                                // Op 25: External Sender Package
                                25 => {
                                    if let Err(e) = dave.set_external_sender(data) {
                                        emit_voice_error(&event_queue, e);
                                        had_error = true;
                                        break;
                                    }
                                }
                                // Op 27: MLS Proposals -> send Op 28 Commit/Welcome
                                27 => {
                                    match dave.proposals(data) {
                                        Ok(Some(cw_frame)) => {
                                            if let Err(e) = sink.send(WsMessage::Binary(cw_frame)).await {
                                                emit_voice_error(&event_queue, format!("DAVE commit send failed: {}", e));
                                                had_error = true;
                                                break;
                                            }
                                        }
                                        Ok(None) => {}
                                        Err(e) => {
                                            emit_voice_error(&event_queue, e);
                                            had_error = true;
                                            break;
                                        }
                                    }
                                }
                                // Op 29: Announce Commit / Op 30: Welcome
                                29 | 30 => {
                                    match dave.group_changed(opcode, data) {
                                        Ok(tid) => {
                                            if tid != 0 {
                                                let ready_msg = json!({
                                                    "op": 23,
                                                    "d": { "transition_id": tid }
                                                });
                                                let _ = sink.send(WsMessage::Text(ready_msg.to_string())).await;
                                            }
                                        }
                                        Err(_) => {
                                            if data.len() >= 2 {
                                                let tid = u16::from_be_bytes([data[0], data[1]]);
                                                let invalid = json!({
                                                    "op": 31,
                                                    "d": { "transition_id": tid }
                                                });
                                                let _ = sink.send(WsMessage::Text(invalid.to_string())).await;
                                            }
                                            if let Err(e) = dave.reset() {
                                                emit_voice_error(&event_queue, e);
                                                had_error = true;
                                                break;
                                            }
                                            if let Ok(kp) = dave.key_package_frame() {
                                                let _ = sink.send(WsMessage::Binary(kp)).await;
                                            }
                                        }
                                    }
                                }
                                _ => {}
                            }
                        }
                        WsMessage::Text(text) => {
                            let Ok(v) = serde_json::from_str::<Value>(&text) else { continue };
                            if let Some(seq) = v.get("seq").and_then(|s| s.as_i64()) {
                                seq_ack = seq;
                            }
                            let op = v.get("op").and_then(|o| o.as_u64()).unwrap_or(999);
                            match op {
                                // Op 9: Resumed
                                9 => {
                                    resume_attempts = 0;
                                    resume_backoff_secs = 1;
                                }
                                // Op 8: Hello
                                8 => {
                                    let interval_ms = v
                                        .pointer("/d/heartbeat_interval")
                                        .and_then(|h| h.as_f64())
                                        .map(|f| (f as u64).clamp(1000, 60_000))
                                        .unwrap_or(13_750);
                                    hb_timer = tokio::time::interval(Duration::from_millis(interval_ms));
                                    hb_timer.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
                                    hb_timer.tick().await;
                                    hb_active = true;
                                    waiting_for_ack = false;
                                }
                                // Op 6: Heartbeat ACK
                                6 => {
                                    waiting_for_ack = false;
                                    if let Some(sent) = last_hb_sent.take() {
                                        last_ping_ms = sent.elapsed().as_millis() as u64;
                                        push_event(
                                            &event_queue,
                                            "VOICE_STATS",
                                            json!({
                                                "ping_ms": last_ping_ms,
                                                "tx_packets": tx_packets,
                                                "rx_packets": rx_packets,
                                                "dave": dave.ready
                                            }),
                                        );
                                    }
                                }
                                // Op 2: Ready -> UDP IP discovery & Select Protocol
                                2 => {
                                    my_ssrc = v.pointer("/d/ssrc").and_then(|s| s.as_u64()).unwrap_or(0) as u32;
                                    let ip = v.pointer("/d/ip").and_then(|s| s.as_str()).unwrap_or("").to_string();
                                    let port = v.pointer("/d/port").and_then(|p| p.as_u64()).unwrap_or(0) as u16;
                                    let modes: Vec<String> = v
                                        .pointer("/d/modes")
                                        .and_then(|m| m.as_array())
                                        .map(|arr| arr.iter().filter_map(|x| x.as_str().map(|s| s.to_string())).collect())
                                        .unwrap_or_default();

                                    if ip.is_empty() || port == 0 {
                                        emit_voice_error(&event_queue, "Voice Ready missing UDP endpoint");
                                        had_error = true;
                                        break;
                                    }
                                    if !modes.iter().any(|m| m == MODE_AEAD_XCHACHA20) {
                                        emit_voice_error(&event_queue, "Server does not offer aead_xchacha20_poly1305_rtpsize");
                                        had_error = true;
                                        break;
                                    }

                                    match discover_udp_address(&ip, port, my_ssrc).await {
                                        Ok((sock, ext_ip, ext_port)) => {
                                            udp_socket = Some(sock);
                                            let select_proto = json!({
                                                "op": 1,
                                                "d": {
                                                    "protocol": "udp",
                                                    "data": {
                                                        "address": ext_ip,
                                                        "port": ext_port,
                                                        "mode": MODE_AEAD_XCHACHA20
                                                    },
                                                    "codecs": [
                                                        {
                                                            "name": "opus",
                                                            "type": "audio",
                                                            "priority": 1000,
                                                            "payload_type": 120
                                                        },
                                                        {
                                                            "name": "H264",
                                                            "type": "video",
                                                            "priority": 1000,
                                                            "payload_type": H264_PAYLOAD_TYPE,
                                                            "rtx_payload_type": H264_RTX_PAYLOAD_TYPE,
                                                            "encode": true,
                                                            "decode": true
                                                        }
                                                    ]
                                                }
                                            });
                                            if let Err(e) = sink.send(WsMessage::Text(select_proto.to_string())).await {
                                                emit_voice_error(&event_queue, format!("Voice Select Protocol failed: {}", e));
                                                had_error = true;
                                                break;
                                            }
                                        }
                                        Err(e) => {
                                            emit_voice_error(&event_queue, format!("UDP discovery failed: {}", e));
                                            had_error = true;
                                            break;
                                        }
                                    }
                                }
                                // Op 4: Session Description -> AEAD key + DAVE version
                                4 => {
                                    let mode = v.pointer("/d/mode").and_then(|m| m.as_str()).unwrap_or("");
                                    if mode != MODE_AEAD_XCHACHA20 {
                                        emit_voice_error(&event_queue, format!("Unsupported voice mode: {}", mode));
                                        had_error = true;
                                        break;
                                    }
                                    let key_arr = v.pointer("/d/secret_key").and_then(|k| k.as_array());
                                    let Some(arr) = key_arr else {
                                        emit_voice_error(&event_queue, "Voice Session Description missing secret_key");
                                        had_error = true;
                                        break;
                                    };
                                    if arr.len() != 32 {
                                        emit_voice_error(&event_queue, "Invalid 32-byte voice secret_key");
                                        had_error = true;
                                        break;
                                    }
                                    let mut key = Zeroizing::new([0u8; 32]);
                                    for (dst, val) in key.iter_mut().zip(arr.iter()) {
                                        *dst = val.as_u64().unwrap_or(0) as u8;
                                    }
                                    transport = Some(RtpTransport::new(&key));
                                    secured_at = Some(Instant::now());

                                    let dave_ver = v.pointer("/d/dave_protocol_version").and_then(|d| d.as_u64()).unwrap_or(0);
                                    if dave_ver == 0 {
                                        dave.enter_transport_only();
                                    }

                                    // Register SSRC with initial speaking=0
                                    let sp = json!({
                                        "op": 5,
                                        "d": { "speaking": 0, "delay": 0, "ssrc": my_ssrc }
                                    });
                                    let _ = sink.send(WsMessage::Text(sp.to_string())).await;

                                    if !dave.is_transport_only() {
                                        push_event(
                                            &event_queue,
                                            "VOICE_STATUS",
                                            json!({
                                                "state": "SECURING",
                                                "guild_id": info.guild_id,
                                                "channel_id": info.channel_id
                                            }),
                                        );
                                        match dave.key_package_frame() {
                                            Ok(kp) => {
                                                if let Err(e) = sink.send(WsMessage::Binary(kp)).await {
                                                    emit_voice_error(&event_queue, format!("DAVE key package send failed: {}", e));
                                                    had_error = true;
                                                    break;
                                                }
                                            }
                                            Err(e) => {
                                                emit_voice_error(&event_queue, e);
                                                had_error = true;
                                                break;
                                            }
                                        }
                                    }
                                }
                                // Op 5: Speaking -> map remote user SSRC + forward UI speaking event
                                5 => {
                                    if let Some(d) = v.get("d") {
                                        if let (Some(uid_str), Some(ssrc_val)) = (
                                            d.get("user_id").and_then(|u| u.as_str()),
                                            d.get("ssrc").and_then(|s| s.as_u64()),
                                        ) {
                                            if let Ok(uid) = uid_str.parse::<u64>() {
                                                if uid != user_id_u64 && ssrc_val > 0 {
                                                    ssrc_to_user.insert(ssrc_val as u32, uid);
                                                }
                                            }
                                        }
                                        push_event(&event_queue, "VOICE_SPEAKING", d.clone());
                                    }
                                }
                                // Op 11: Clients Connect
                                11 => {
                                    if let Some(ids) = v.pointer("/d/user_ids").and_then(|u| u.as_array()) {
                                        let parsed: Vec<u64> = ids
                                            .iter()
                                            .filter_map(|x| x.as_str().and_then(|s| s.parse::<u64>().ok()))
                                            .collect();
                                        let _ = dave.connect_users(&parsed);
                                    }
                                }
                                // Op 12: Client Connect / Video with audio_ssrc and video_ssrc
                                12 => {
                                    if let Some(uid_str) = v.pointer("/d/user_id").and_then(|u| u.as_str()) {
                                        if let Ok(uid) = uid_str.parse::<u64>() {
                                            if let Some(ssrc_val) = v.pointer("/d/audio_ssrc").and_then(|s| s.as_u64()) {
                                                if uid != user_id_u64 && ssrc_val > 0 {
                                                    ssrc_to_user.insert(ssrc_val as u32, uid);
                                                    let _ = dave.connect_users(&[uid]);
                                                }
                                            }
                                            if let Some(vssrc) = v.pointer("/d/video_ssrc").and_then(|s| s.as_u64()) {
                                                if uid != user_id_u64 {
                                                    if vssrc > 0 {
                                                        video_ssrc_to_user.insert(vssrc as u32, uid);
                                                        let _ = dave.connect_users(&[uid]);
                                                    } else {
                                                        video_ssrc_to_user.retain(|_, v_uid| *v_uid != uid);
                                                    }
                                                    push_event(
                                                        &event_queue,
                                                        "VOICE_VIDEO_SSRC",
                                                        json!({ "user_id": uid_str, "ssrc": vssrc }),
                                                    );
                                                }
                                            }
                                            if let Some(streams) = v.pointer("/d/streams").and_then(|s| s.as_array()) {
                                                for st in streams {
                                                    if let Some(st_ssrc) = st.get("ssrc").and_then(|x| x.as_u64()) {
                                                        if uid != user_id_u64 && st_ssrc > 0 {
                                                            video_ssrc_to_user.insert(st_ssrc as u32, uid);
                                                            let _ = dave.connect_users(&[uid]);
                                                            push_event(
                                                                &event_queue,
                                                                "VOICE_VIDEO_SSRC",
                                                                json!({ "user_id": uid_str, "ssrc": st_ssrc }),
                                                            );
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                // Op 13: Client Disconnect
                                13 => {
                                    if let Some(uid_str) = v.pointer("/d/user_id").and_then(|u| u.as_str()) {
                                        if let Ok(uid) = uid_str.parse::<u64>() {
                                            ssrc_to_user.retain(|_, v_uid| *v_uid != uid);
                                            video_ssrc_to_user.retain(|_, v_uid| *v_uid != uid);
                                            dave.disconnect_user(uid);
                                            push_event(
                                                &event_queue,
                                                "VOICE_VIDEO_SSRC",
                                                json!({ "user_id": uid_str, "ssrc": 0 }),
                                            );
                                        }
                                    }
                                }
                                // Op 21: DAVE Prepare Transition
                                21 => {
                                    let proto = v.pointer("/d/protocol_version").and_then(|p| p.as_u64()).unwrap_or(0);
                                    let tid = v.pointer("/d/transition_id").and_then(|t| t.as_u64()).unwrap_or(0) as u16;
                                    if proto == 0 {
                                        dave.enter_transport_only();
                                    } else {
                                        dave.prepare_protocol(tid);
                                    }
                                    if tid == 0 {
                                        let _ = dave.execute(0);
                                    } else {
                                        let ready_msg = json!({
                                            "op": 23,
                                            "d": { "transition_id": tid }
                                        });
                                        let _ = sink.send(WsMessage::Text(ready_msg.to_string())).await;
                                    }
                                }
                                // Op 22: DAVE Execute Transition
                                22 => {
                                    let tid = v.pointer("/d/transition_id").and_then(|t| t.as_u64()).unwrap_or(0) as u16;
                                    let _ = dave.execute(tid);
                                }
                                // Op 24: DAVE Prepare Epoch
                                24 => {
                                    let epoch = v.pointer("/d/epoch").and_then(|e| e.as_u64()).unwrap_or(0);
                                    if epoch == 1 && !dave.is_transport_only() {
                                        if dave.reinitialize().is_ok() {
                                            if let Ok(kp) = dave.key_package_frame() {
                                                let _ = sink.send(WsMessage::Binary(kp)).await;
                                            }
                                        }
                                    }
                                }
                                _ => {}
                            }
                        }
                        _ => {}
                    }
                }
                }
            }

            if requested_shutdown || had_error || !should_resume || transport.is_none() {
                if !requested_shutdown && !had_error && should_resume && transport.is_none() {
                    emit_voice_error(&event_queue, last_disconnect_reason);
                    had_error = true;
                }
                break 'voice_reconnect;
            }
            if resume_attempts >= MAX_VOICE_RESUME_ATTEMPTS {
                emit_voice_error(&event_queue, last_disconnect_reason);
                had_error = true;
                break 'voice_reconnect;
            }
            resume_attempts += 1;
            let sleep = tokio::time::sleep(Duration::from_secs(resume_backoff_secs));
            tokio::pin!(sleep);
            loop {
                tokio::select! {
                    _ = &mut sleep => break,
                    cmd = rx.recv() => {
                        match cmd {
                            None | Some(VoiceCmd::Shutdown) => {
                                requested_shutdown = true;
                                break 'voice_reconnect;
                            }
                            Some(VoiceCmd::SetMuteDeaf { self_mute: m, self_deaf: d }) => {
                                self_mute = m;
                                self_deaf = d;
                                if self_deaf {
                                    audio_hub.clear_inbound();
                                }
                            }
                            Some(VoiceCmd::SetVideo { active }) => {
                                video_active = active;
                            }
                            _ => {}
                        }
                    }
                }
            }
            resume_backoff_secs = (resume_backoff_secs * 2).min(10);
        }

        let is_current = audio_hub.active_gen.load(Ordering::SeqCst) == my_gen;
        if is_current {
            if let Ok(mut guard) = audio_hub.outbound_tx.lock() {
                *guard = None;
            }
            audio_hub.clear_inbound();
            if requested_shutdown || !had_error {
                push_event(
                    &event_queue,
                    "VOICE_STATUS",
                    json!({ "state": "DISCONNECTED" }),
                );
            }
        }
    });

    tx
}

fn emit_voice_error(queue: &Arc<Mutex<Vec<UiGatewayEvent>>>, reason: impl ToString) {
    push_event(
        queue,
        "VOICE_STATUS",
        json!({ "state": "ERROR", "reason": reason.to_string() }),
    );
}

async fn discover_udp_address(
    server_ip: &str,
    server_port: u16,
    ssrc: u32,
) -> Result<(UdpSocket, String, u16), String> {
    let sock = UdpSocket::bind("0.0.0.0:0")
        .await
        .map_err(|e| e.to_string())?;
    sock.connect((server_ip, server_port))
        .await
        .map_err(|e| e.to_string())?;

    let mut req = [0u8; 74];
    req[0..2].copy_from_slice(&1u16.to_be_bytes());
    req[2..4].copy_from_slice(&70u16.to_be_bytes());
    req[4..8].copy_from_slice(&ssrc.to_be_bytes());

    sock.send(&req).await.map_err(|e| e.to_string())?;

    let mut resp = [0u8; 74];
    let n = tokio::time::timeout(Duration::from_secs(5), sock.recv(&mut resp))
        .await
        .map_err(|_| "UDP discovery timeout".to_string())?
        .map_err(|e| e.to_string())?;

    if n < 74 {
        return Err("Short UDP discovery packet".to_string());
    }
    let ip_end = resp[8..72].iter().position(|&b| b == 0).unwrap_or(64);
    let ext_ip = String::from_utf8_lossy(&resp[8..8 + ip_end]).to_string();
    if ext_ip.is_empty() {
        return Err("UDP discovery returned empty IP".to_string());
    }
    let ext_port = u16::from_be_bytes([resp[72], resp[73]]);
    if ext_port == 0 {
        return Err("UDP discovery returned port 0".to_string());
    }
    Ok((sock, ext_ip, ext_port))
}

/// Splits Annex-B H.264 stream into NAL units and packetizes per RFC 6184 (Single NAL + FU-A).
fn packetize_h264_rfc6184(annex_b: &[u8], max_payload: usize) -> Vec<Vec<u8>> {
    let mut nals: Vec<&[u8]> = Vec::new();
    let mut i = 0usize;
    let len = annex_b.len();
    let mut nal_start: Option<usize> = None;

    while i < len {
        let sc_len = if i + 4 <= len && annex_b[i..i + 4] == [0, 0, 0, 1] {
            4
        } else if i + 3 <= len && annex_b[i..i + 3] == [0, 0, 1] {
            3
        } else {
            0
        };
        if sc_len > 0 {
            if let Some(s) = nal_start {
                if i > s {
                    nals.push(&annex_b[s..i]);
                }
            }
            i += sc_len;
            nal_start = Some(i);
        } else {
            i += 1;
        }
    }
    if let Some(s) = nal_start {
        if len > s {
            nals.push(&annex_b[s..len]);
        }
    }
    if nals.is_empty() && !annex_b.is_empty() {
        nals.push(annex_b);
    }

    let mut out = Vec::new();
    for nal in nals {
        if nal.is_empty() {
            continue;
        }
        if nal.len() <= max_payload {
            out.push(nal.to_vec());
        } else {
            let nal_hdr = nal[0];
            let fu_indicator = (nal_hdr & 0xE0) | 28;
            let nal_type = nal_hdr & 0x1F;
            let body = &nal[1..];
            let chunk_cap = max_payload.saturating_sub(2).max(64);
            let total_chunks = (body.len() + chunk_cap - 1) / chunk_cap;
            for (c_idx, chunk) in body.chunks(chunk_cap).enumerate() {
                let mut fu_hdr = nal_type;
                if c_idx == 0 {
                    fu_hdr |= 0x80;
                }
                if c_idx + 1 == total_chunks {
                    fu_hdr |= 0x40;
                }
                let mut pkt = Vec::with_capacity(2 + chunk.len());
                pkt.push(fu_indicator);
                pkt.push(fu_hdr);
                pkt.extend_from_slice(chunk);
                out.push(pkt);
            }
        }
    }
    out
}

#[derive(Default)]
struct VideoReasmState {
    last_seq: Option<u16>,
    current_ts: Option<u32>,
    fu_buf: Vec<u8>,
    frame_buf: Vec<u8>,
    corrupted: bool,
}

/// Checks whether an Annex-B H.264 access unit contains an IDR (type 5) or SPS (type 7) NAL.
fn is_h264_keyframe(annex_b: &[u8]) -> bool {
    let mut i = 0usize;
    let len = annex_b.len();
    while i + 3 < len {
        let sc_len = if i + 4 <= len && annex_b[i..i + 4] == [0, 0, 0, 1] {
            4
        } else if annex_b[i..i + 3] == [0, 0, 1] {
            3
        } else {
            0
        };
        if sc_len > 0 && i + sc_len < len {
            let nal_type = annex_b[i + sc_len] & 0x1F;
            if nal_type == 5 || nal_type == 7 {
                return true;
            }
            i += sc_len + 1;
        } else {
            i += 1;
        }
    }
    false
}

/// Reassembles RFC 6184 Single NAL, STAP-A, and FU-A packets into complete Annex-B
/// H.264 access units (frames), validating RTP sequence continuity and flushing on the marker bit.
fn reassemble_h264_frame(
    buffers: &mut HashMap<u32, VideoReasmState>,
    ssrc: u32,
    seq: u16,
    ts: u32,
    marker: bool,
    payload: &[u8],
) -> Option<Vec<u8>> {
    if payload.is_empty() {
        return None;
    }
    let state = buffers.entry(ssrc).or_default();

    // New RTP timestamp means a new access unit started; discard any incomplete previous frame.
    if state.current_ts != Some(ts) {
        state.fu_buf.clear();
        state.frame_buf.clear();
        state.corrupted = false;
        state.current_ts = Some(ts);
    }

    // Detect missing or out-of-order packets within the same frame.
    if let Some(prev_seq) = state.last_seq {
        if seq != prev_seq.wrapping_add(1) && (!state.frame_buf.is_empty() || !state.fu_buf.is_empty()) {
            state.corrupted = true;
            state.fu_buf.clear();
        }
    }
    state.last_seq = Some(seq);

    let nal_type = payload[0] & 0x1F;
    const MAX_FRAME_BYTES: usize = 2 * 1024 * 1024;

    if !state.corrupted {
        if nal_type >= 1 && nal_type <= 23 {
            state.fu_buf.clear();
            if state.frame_buf.len() + 4 + payload.len() <= MAX_FRAME_BYTES {
                state.frame_buf.extend_from_slice(&[0, 0, 0, 1]);
                state.frame_buf.extend_from_slice(payload);
            }
        } else if nal_type == 24 {
            // STAP-A aggregation packet
            state.fu_buf.clear();
            let mut offset = 1usize;
            while offset + 2 <= payload.len() {
                let nalu_len = u16::from_be_bytes([payload[offset], payload[offset + 1]]) as usize;
                offset += 2;
                if nalu_len == 0 || offset + nalu_len > payload.len() {
                    break;
                }
                if state.frame_buf.len() + 4 + nalu_len <= MAX_FRAME_BYTES {
                    state.frame_buf.extend_from_slice(&[0, 0, 0, 1]);
                    state.frame_buf.extend_from_slice(&payload[offset..offset + nalu_len]);
                }
                offset += nalu_len;
            }
        } else if nal_type == 28 && payload.len() >= 2 {
            // FU-A fragmented NAL unit
            let fu_indicator = payload[0];
            let fu_header = payload[1];
            let start = (fu_header & 0x80) != 0;
            let end = (fu_header & 0x40) != 0;
            let orig_nal_hdr = (fu_indicator & 0xE0) | (fu_header & 0x1F);
            if start {
                state.fu_buf.clear();
                state.fu_buf.extend_from_slice(&[0, 0, 0, 1, orig_nal_hdr]);
                state.fu_buf.extend_from_slice(&payload[2..]);
            } else if !state.fu_buf.is_empty() && state.fu_buf.len() + payload.len() <= MAX_FRAME_BYTES {
                state.fu_buf.extend_from_slice(&payload[2..]);
            } else {
                // Mid-fragment without a start packet -> frame is incomplete
                state.corrupted = true;
                state.fu_buf.clear();
            }
            if end && !state.fu_buf.is_empty() && !state.corrupted {
                if state.frame_buf.len() + state.fu_buf.len() <= MAX_FRAME_BYTES {
                    state.frame_buf.extend_from_slice(&state.fu_buf);
                }
                state.fu_buf.clear();
            }
        }
    }

    if marker {
        let frame = std::mem::take(&mut state.frame_buf);
        state.fu_buf.clear();
        let was_corrupted = state.corrupted;
        state.corrupted = false;
        state.current_ts = None;
        if !was_corrupted && !frame.is_empty() {
            return Some(frame);
        }
    }
    None
}
