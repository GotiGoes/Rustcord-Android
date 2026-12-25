//! Transport encryption (`aead_xchacha20_poly1305_rtpsize`) and DAVE (MLS) E2EE state.
//! Adapted for Android from RustCord / Serein (MIT OR Apache-2.0).

use chacha20poly1305::{
    aead::{Aead, Payload},
    KeyInit, XChaCha20Poly1305, XNonce,
};
use davey::{Codec, DaveSession, MediaType, ProposalsOperationType, SigningKeyPair};
use openmls::prelude::{
    tls_codec::{DeserializeBytes, VLBytes},
    ContentType, MlsMessageBodyIn, MlsMessageIn, Proposal, ProposalOrRefType, Sender,
    SenderExtensionIndex,
};
use std::num::NonZeroU16;
use zeroize::Zeroize;

pub const MODE_AEAD_XCHACHA20: &str = "aead_xchacha20_poly1305_rtpsize";
pub const MAX_PACKET: usize = 4096;
pub const MAX_SIGNAL: usize = 64 * 1024;
pub const MAX_PARTICIPANTS: usize = 128;
pub const OPUS_PAYLOAD_TYPE: u8 = 120;
pub const H264_PAYLOAD_TYPE: u8 = 101;
pub const H264_RTX_PAYLOAD_TYPE: u8 = 102;
pub const OPUS_SILENCE: [u8; 3] = [0xF8, 0xFF, 0xFE];

pub struct RtpPacket {
    pub ssrc: u32,
    pub sequence: u16,
    pub timestamp: u32,
    pub payload_type: u8,
    pub marker: bool,
    pub payload: Vec<u8>,
}

pub struct RtpTransport {
    cipher: XChaCha20Poly1305,
    counter: u32,
}

impl RtpTransport {
    pub fn new(key: &[u8; 32]) -> Self {
        Self {
            cipher: XChaCha20Poly1305::new(key.into()),
            counter: 0,
        }
    }

    /// `aead_xchacha20_poly1305_rtpsize`: 12-byte RTP header as AAD, 4-byte BE nonce suffix.
    pub fn seal(&mut self, header: &[u8; 12], frame: &[u8]) -> Result<Vec<u8>, &'static str> {
        self.counter = self
            .counter
            .checked_add(1)
            .ok_or("Voice transport nonce exhausted; rejoin the call")?;
        let mut nonce = [0u8; 24];
        nonce[..4].copy_from_slice(&self.counter.to_be_bytes());
        let ciphertext = self
            .cipher
            .encrypt(
                XNonce::from_slice(&nonce),
                Payload {
                    msg: frame,
                    aad: header,
                },
            )
            .map_err(|_| "Voice transport encryption failed")?;
        let mut packet = Vec::with_capacity(header.len() + ciphertext.len() + 4);
        packet.extend_from_slice(header);
        packet.extend_from_slice(&ciphertext);
        packet.extend_from_slice(&nonce[..4]);
        Ok(packet)
    }

    /// Authenticate and decrypt an incoming RTP packet, stripping encrypted extensions & padding.
    pub fn open(&self, packet: &[u8]) -> Option<RtpPacket> {
        if packet.len() < 32 || packet.len() > MAX_PACKET || (packet[0] >> 6) != 2 {
            return None;
        }
        let marker = (packet[1] & 0x80) != 0;
        let payload_type = packet[1] & 0x7f;
        if payload_type != OPUS_PAYLOAD_TYPE && payload_type != H264_PAYLOAD_TYPE {
            return None;
        }
        let csrc_end = 12 + usize::from(packet[0] & 0x0f) * 4;
        let extended = (packet[0] & 0x10) != 0;
        let header_len = csrc_end + if extended { 4 } else { 0 };
        if header_len + 20 > packet.len() {
            return None;
        }

        let mut nonce = [0u8; 24];
        nonce[..4].copy_from_slice(&packet[packet.len() - 4..]);
        let mut frame = self
            .cipher
            .decrypt(
                XNonce::from_slice(&nonce),
                Payload {
                    msg: &packet[header_len..packet.len() - 4],
                    aad: &packet[..header_len],
                },
            )
            .ok()?;

        if extended {
            let ext_words = u16::from_be_bytes([packet[csrc_end + 2], packet[csrc_end + 3]]);
            let extension_len = usize::from(ext_words) * 4;
            if extension_len > frame.len() {
                return None;
            }
            frame.drain(..extension_len);
        }
        if (packet[0] & 0x20) != 0 {
            let padding = usize::from(*frame.last()?);
            if padding == 0 || padding > frame.len() {
                return None;
            }
            frame.truncate(frame.len() - padding);
        }

        Some(RtpPacket {
            ssrc: u32::from_be_bytes([packet[8], packet[9], packet[10], packet[11]]),
            sequence: u16::from_be_bytes([packet[2], packet[3]]),
            timestamp: u32::from_be_bytes([packet[4], packet[5], packet[6], packet[7]]),
            payload_type,
            marker,
            payload: frame,
        })
    }
}

pub fn rtp_header(sequence: u16, timestamp: u32, ssrc: u32) -> [u8; 12] {
    let mut header = [0u8; 12];
    header[0] = 0x80;
    header[1] = OPUS_PAYLOAD_TYPE;
    header[2..4].copy_from_slice(&sequence.to_be_bytes());
    header[4..8].copy_from_slice(&timestamp.to_be_bytes());
    header[8..12].copy_from_slice(&ssrc.to_be_bytes());
    header
}

pub fn rtp_header_video(sequence: u16, timestamp: u32, ssrc: u32, marker: bool) -> [u8; 12] {
    let mut header = [0u8; 12];
    header[0] = 0x80;
    header[1] = H264_PAYLOAD_TYPE | if marker { 0x80 } else { 0x00 };
    header[2..4].copy_from_slice(&sequence.to_be_bytes());
    header[4..8].copy_from_slice(&timestamp.to_be_bytes());
    header[8..12].copy_from_slice(&ssrc.to_be_bytes());
    header
}

pub struct DaveManager {
    pub session: DaveSession,
    identity: SigningKeyPair,
    own: u64,
    channel: u64,
    participants: Vec<u64>,
    announced: Vec<u64>,
    pub ready: bool,
    pub waiting: bool,
    pub pending: Option<u16>,
    pub pending_protocol: Option<u16>,
    pending_commit: Option<Vec<u8>>,
    resets: u8,
    epochs: u16,
    transport_only: bool,
}

impl DaveManager {
    pub fn new(own: u64, channel: u64) -> Result<Self, &'static str> {
        let identity = SigningKeyPair::generate();
        let version = NonZeroU16::new(1).ok_or("Invalid DAVE version")?;
        let session = DaveSession::new(version, own, channel, Some(&identity))
            .map_err(|_| "DAVE session initialization failed")?;
        Ok(Self {
            session,
            identity,
            own,
            channel,
            participants: vec![own],
            announced: vec![own],
            ready: false,
            waiting: false,
            pending: None,
            pending_protocol: None,
            pending_commit: None,
            resets: 0,
            epochs: 0,
            transport_only: false,
        })
    }

    pub fn enter_transport_only(&mut self) {
        self.transport_only = true;
        self.ready = true;
        self.waiting = false;
    }

    pub fn is_transport_only(&self) -> bool {
        self.transport_only
    }

    pub fn transitioning(&self) -> bool {
        self.pending.is_some() || self.pending_protocol.is_some()
    }

    pub fn alone(&self) -> bool {
        self.announced.len() <= 1
    }

    pub fn should_wait_for_peer(&self) -> bool {
        !self.ready
            && !self.waiting
            && !self.transitioning()
            && self.alone()
            && self.session.group().is_some()
    }

    pub fn can_send(&self) -> bool {
        self.ready && !self.transitioning() && (self.transport_only || self.session.is_ready())
    }

    pub fn contains(&self, user: u64) -> bool {
        self.transport_only || self.participants.contains(&user)
    }

    pub fn encrypt_opus(&mut self, opus: &[u8]) -> Result<Vec<u8>, &'static str> {
        if self.transport_only {
            return Ok(opus.to_vec());
        }
        Ok(self
            .session
            .encrypt_opus(opus)
            .map_err(|_| "DAVE Opus encryption failed")?
            .into_owned())
    }

    pub fn decrypt_audio(&mut self, user: u64, data: &[u8]) -> Option<Vec<u8>> {
        if self.transport_only {
            return Some(data.to_vec());
        }
        self.session.decrypt(user, MediaType::AUDIO, data).ok()
    }

    pub fn encrypt_video_h264(&mut self, frame: &[u8]) -> Result<Vec<u8>, &'static str> {
        if self.transport_only {
            return Ok(frame.to_vec());
        }
        Ok(self
            .session
            .encrypt(MediaType::VIDEO, Codec::H264, frame)
            .map_err(|_| "DAVE H264 video encryption failed")?
            .into_owned())
    }

    pub fn decrypt_video(&mut self, user: u64, data: &[u8]) -> Option<Vec<u8>> {
        if self.transport_only {
            return Some(data.to_vec());
        }
        self.session.decrypt(user, MediaType::VIDEO, data).ok()
    }

    pub fn set_external_sender(&mut self, data: &[u8]) -> Result<(), &'static str> {
        if data.len() > MAX_SIGNAL {
            return Err("DAVE external sender payload too large");
        }
        self.session
            .set_external_sender(data)
            .map_err(|_| "DAVE external sender validation failed")
    }

    pub fn key_package_frame(&mut self) -> Result<Vec<u8>, &'static str> {
        let mut out = vec![26u8];
        let kp = self
            .session
            .create_key_package()
            .map_err(|_| "DAVE key package creation failed")?;
        out.extend_from_slice(&kp);
        Ok(out)
    }

    pub fn connect_users(&mut self, users: &[u64]) -> Result<bool, &'static str> {
        if self.transport_only {
            return Ok(false);
        }
        if users.len() > MAX_PARTICIPANTS {
            return Err("Voice channel exceeds participant limit");
        }
        let mut changed = false;
        for &u in users {
            if u == 0 {
                continue;
            }
            if !self.participants.contains(&u) {
                self.participants.push(u);
                changed = true;
            }
            if !self.announced.contains(&u) {
                self.announced.push(u);
                changed = true;
            }
        }
        if changed {
            self.waiting = false;
        }
        Ok(changed)
    }

    pub fn disconnect_user(&mut self, user: u64) -> bool {
        if self.transport_only || user == self.own {
            return false;
        }
        let before = self.participants.len() + self.announced.len();
        let in_group = self
            .session
            .get_user_ids()
            .map(|ids| ids.contains(&user))
            .unwrap_or(false);
        if !in_group {
            self.participants.retain(|&id| id != user);
        }
        self.announced.retain(|&id| id != user);
        let changed = before != self.participants.len() + self.announced.len();
        if changed && self.alone() {
            self.ready = false;
            self.waiting = true;
        }
        changed
    }

    pub fn enter_sole_member_waiting(&mut self) -> Result<(), &'static str> {
        let at_epoch_zero = self
            .session
            .epoch()
            .map(|e| e.as_u64() == 0)
            .unwrap_or(false);
        if self.session.group().is_some() && !at_epoch_zero {
            self.reinitialize()?;
        }
        self.pending = None;
        self.pending_protocol = None;
        self.ready = false;
        self.waiting = true;
        Ok(())
    }

    pub fn proposals(&mut self, payload: &[u8]) -> Result<Option<Vec<u8>>, &'static str> {
        if payload.len() > MAX_SIGNAL {
            return Err("DAVE proposals exceed signaling limit");
        }
        if self.session.group().is_none() {
            return Ok(None);
        }
        let (&op_byte, data) = payload.split_first().ok_or("Truncated DAVE proposal")?;
        let operation = match op_byte {
            0 => ProposalsOperationType::APPEND,
            1 => ProposalsOperationType::REVOKE,
            _ => return Err("Unsupported DAVE proposal operation"),
        };

        if operation == ProposalsOperationType::APPEND {
            let wire = VLBytes::tls_deserialize_exact_bytes(data)
                .map_err(|_| "Invalid DAVE proposal vector")?;
            let mut remaining = wire.as_slice();
            let mut count = 0usize;
            while !remaining.is_empty() {
                count += 1;
                if count > MAX_PARTICIPANTS * 2 {
                    return Err("Too many DAVE proposals");
                }
                let (message, rest) = MlsMessageIn::tls_deserialize_bytes(remaining)
                    .map_err(|_| "Invalid MLS proposal message")?;
                remaining = rest;
                let public = match message.extract() {
                    MlsMessageBodyIn::PublicMessage(p) => p,
                    _ => return Err("DAVE requires external public proposals"),
                };
                if *public.sender() != Sender::External(SenderExtensionIndex::new(0))
                    || public.content_type() != ContentType::Proposal
                {
                    return Err("DAVE proposal was not sent by external sender");
                }
            }
        }

        let result = self
            .session
            .process_proposals(operation, data, Some(&self.participants))
            .map_err(|_| "DAVE proposal validation failed")?;

        if let Some(group) = self.session.group() {
            let too_many = group.pending_proposals().count() > MAX_PARTICIPANTS * 2;
            let disallowed = group.pending_proposals().any(|p| {
                !matches!(p.proposal(), Proposal::Add(_) | Proposal::Remove(_))
                    || *p.sender() != Sender::External(SenderExtensionIndex::new(0))
                    || p.proposal_or_ref_type() != ProposalOrRefType::Reference
            });
            if too_many || disallowed {
                return Err("Disallowed DAVE proposal");
            }
        }

        match result {
            Some(cw) => {
                self.pending_commit = Some(cw.commit.clone());
                let mut frame = vec![28u8];
                frame.extend_from_slice(&cw.commit);
                if let Some(welcome) = cw.welcome {
                    frame.extend_from_slice(&welcome);
                }
                if frame.len() > MAX_SIGNAL {
                    return Err("DAVE commit/welcome exceeds signaling limit");
                }
                Ok(Some(frame))
            }
            None => {
                self.pending_commit = None;
                Ok(None)
            }
        }
    }

    pub fn group_changed(&mut self, opcode: u8, payload: &[u8]) -> Result<u16, &'static str> {
        if payload.len() < 3 || payload.len() > MAX_SIGNAL {
            return Err("Truncated DAVE group transition");
        }
        let was_ready = self.ready;
        self.ready = false;
        self.waiting = false;
        self.bump_epoch_budget()?;

        let transition_id = u16::from_be_bytes([payload[0], payload[1]]);
        if opcode == 29 {
            let epoch_zero = self
                .session
                .epoch()
                .map(|e| e.as_u64() == 0)
                .unwrap_or(false);
            if epoch_zero && self.pending_commit.as_deref() != Some(&payload[2..]) {
                return Err("Initial DAVE commit mismatch");
            }
            self.session
                .process_commit(&payload[2..])
                .map_err(|_| "DAVE commit processing failed")?;
        } else {
            self.session
                .process_welcome(&payload[2..])
                .map_err(|_| "DAVE welcome processing failed")?;
        }

        self.pending_commit = None;
        self.prune_participants();
        self.pending = Some(transition_id);
        if transition_id == 0 {
            self.execute(0)?;
        } else {
            self.ready = was_ready;
        }
        Ok(transition_id)
    }

    pub fn prepare_protocol(&mut self, id: u16) {
        self.pending_protocol = Some(id);
    }

    pub fn execute(&mut self, id: u16) -> Result<(), &'static str> {
        let is_protocol = self.pending_protocol == Some(id);
        let is_mls = self.pending == Some(id);
        if !is_protocol && !is_mls {
            return Ok(());
        }
        if is_protocol {
            self.pending_protocol = None;
        }
        if !self.session.is_ready() {
            return Ok(());
        }
        if !is_mls && self.pending.is_some() {
            return Ok(());
        }
        self.pending = None;
        self.ready = true;
        Ok(())
    }

    pub fn reinitialize(&mut self) -> Result<(), &'static str> {
        self.bump_epoch_budget()?;
        self.ready = false;
        self.waiting = false;
        self.pending = None;
        self.pending_protocol = None;
        self.pending_commit = None;
        let version = NonZeroU16::new(1).ok_or("Invalid DAVE version")?;
        self.session
            .reinit(version, self.own, self.channel, Some(&self.identity))
            .map_err(|_| "DAVE reinit failed")?;
        self.prune_participants();
        Ok(())
    }

    pub fn reset(&mut self) -> Result<(), &'static str> {
        self.resets = self.resets.saturating_add(1);
        if self.resets > 3 {
            return Err("DAVE recovery limit reached; rejoin the call");
        }
        self.reinitialize()
    }

    fn prune_participants(&mut self) {
        let members = self.session.get_user_ids().unwrap_or_default();
        let own = self.own;
        let announced = &self.announced;
        self.participants
            .retain(|id| *id == own || announced.contains(id) || members.contains(id));
    }

    fn bump_epoch_budget(&mut self) -> Result<(), &'static str> {
        self.epochs = self
            .epochs
            .checked_add(1)
            .ok_or("DAVE transition budget exhausted")?;
        if self.epochs > 1024 {
            return Err("DAVE transition budget exhausted; rejoin the call");
        }
        Ok(())
    }
}

impl Drop for DaveManager {
    fn drop(&mut self) {
        let _ = self.session.reset();
        self.identity.private.zeroize();
        self.identity.public.zeroize();
    }
}
