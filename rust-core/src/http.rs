//! Discord REST v9 client over rustls-webpki-roots with automatic 429 retry.

use crate::fingerprint;
use crate::model::{Channel, Guild, Message, User};
use anyhow::{anyhow, Context, Result};
use reqwest::header::{HeaderMap, HeaderValue, AUTHORIZATION, USER_AGENT};
use reqwest::{Client, Method, StatusCode};
use serde_json::{json, Value};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, RwLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

pub const API_BASE: &str = "https://discord.com/api/v9";

const MAX_RATE_LIMIT_RETRIES: u32 = 5;

static NONCE_SEQ: AtomicU64 = AtomicU64::new(0);

fn generate_nonce() -> String {
    let ms = now_epoch_ms();
    let seq = NONCE_SEQ.fetch_add(1, Ordering::Relaxed) & 0xFFF;
    let snowflake = (ms.saturating_sub(1_420_070_400_000) << 22) | seq;
    snowflake.to_string()
}

fn format_api_error(prefix: &str, status: StatusCode, body: &str) -> String {
    if let Ok(v) = serde_json::from_str::<Value>(body) {
        if let Some(msg) = v.get("message").and_then(|m| m.as_str()) {
            let code_part = v
                .get("code")
                .and_then(|c| c.as_i64())
                .map(|c| format!(" [code {}]", c))
                .unwrap_or_default();
            return format!("{} ({}): {}{}", prefix, status.as_u16(), msg, code_part);
        }
    }
    let clean = body.trim().replace("\n", " ").replace("\r", " ");
    let snippet: String = clean.chars().take(160).collect();
    if snippet.is_empty() {
        format!("{} ({})", prefix, status.as_u16())
    } else {
        format!("{} ({}): {}", prefix, status.as_u16(), snippet)
    }
}
const MAX_RETRY_AFTER_SECS: f64 = 60.0;

#[derive(Clone)]
pub struct DiscordHttp {
    client: Client,
    token: Arc<RwLock<String>>,
    global_rate_limit_until_ms: Arc<AtomicU64>,
}

fn now_epoch_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

const SUPPRESS_NOTIFICATIONS_FLAG: u64 = 1 << 12;

fn parse_rate_limit(headers: &HeaderMap, body: &str) -> (f64, bool) {
    let parsed = serde_json::from_str::<Value>(body).ok();
    let is_global = parsed
        .as_ref()
        .and_then(|v| v.get("global").and_then(|g| g.as_bool()))
        .unwrap_or(false)
        || headers
            .get("x-ratelimit-global")
            .and_then(|v| v.to_str().ok())
            .map(|s| s.eq_ignore_ascii_case("true"))
            .unwrap_or(false);

    let body_wait = parsed
        .as_ref()
        .and_then(|v| v.get("retry_after").and_then(|r| r.as_f64()));
    let header_wait = headers
        .get("retry-after")
        .or_else(|| headers.get("x-ratelimit-reset-after"))
        .and_then(|v| v.to_str().ok())
        .and_then(|s| s.parse::<f64>().ok());

    let wait_secs = body_wait
        .or(header_wait)
        .unwrap_or(if is_global { 2.0 } else { 1.5 })
        .clamp(0.25, MAX_RETRY_AFTER_SECS);
    (wait_secs, is_global)
}

impl DiscordHttp {
    pub fn new(token: String) -> Result<Self> {
        let client = Client::builder()
            .use_rustls_tls()
            .timeout(Duration::from_secs(25))
            .build()
            .context("Failed to initialize rustls HTTP client")?;
        Ok(Self {
            client,
            token: Arc::new(RwLock::new(token)),
            global_rate_limit_until_ms: Arc::new(AtomicU64::new(0)),
        })
    }

    async fn wait_for_global_rate_limit(&self) {
        let until_ms = self.global_rate_limit_until_ms.load(Ordering::Relaxed);
        let now_ms = now_epoch_ms();
        if until_ms > now_ms {
            let sleep_ms = (until_ms - now_ms).min((MAX_RETRY_AFTER_SECS * 1000.0) as u64);
            tokio::time::sleep(Duration::from_millis(sleep_ms)).await;
        }
    }

    async fn handle_rate_limit(&self, headers: &HeaderMap, body: &str) {
        let (wait_secs, is_global) = parse_rate_limit(headers, body);
        let wait_ms = (wait_secs * 1000.0).ceil() as u64;
        if is_global {
            let target = now_epoch_ms().saturating_add(wait_ms);
            self.global_rate_limit_until_ms.fetch_max(target, Ordering::Relaxed);
        }
        tokio::time::sleep(Duration::from_millis(wait_ms)).await;
    }

    pub fn set_token(&self, new_token: String) {
        if let Ok(mut guard) = self.token.write() {
            *guard = new_token;
        }
    }

    fn current_token(&self) -> String {
        self.token.read().map(|g| g.clone()).unwrap_or_default()
    }

    fn base_headers(&self) -> Result<HeaderMap> {
        let mut h = HeaderMap::new();
        let tok = self.current_token();
        h.insert(
            AUTHORIZATION,
            HeaderValue::from_str(&tok).context("Invalid token header characters")?,
        );
        h.insert(
            USER_AGENT,
            HeaderValue::from_static(fingerprint::USER_AGENT),
        );
        h.insert(
            "x-super-properties",
            HeaderValue::from_str(&fingerprint::super_properties_base64())?,
        );
        h.insert(
            "x-discord-locale",
            HeaderValue::from_str(&fingerprint::current_locale())?,
        );
        let tz = fingerprint::current_timezone();
        if !tz.is_empty() {
            if let Ok(v) = HeaderValue::from_str(&tz) {
                h.insert("x-discord-timezone", v);
            }
        }
        h.insert(
            "x-debug-options",
            HeaderValue::from_static(fingerprint::DEBUG_OPTIONS),
        );
        h.insert("origin", HeaderValue::from_static("https://discord.com"));
        h.insert(
            "referer",
            HeaderValue::from_static("https://discord.com/channels/@me"),
        );
        Ok(h)
    }

    async fn request_json(
        &self,
        method: Method,
        path: &str,
        body: Option<Value>,
    ) -> Result<Value> {
        let url = format!("{}{}", API_BASE, path);
        let mut attempts = 0;

        loop {
            attempts += 1;
            self.wait_for_global_rate_limit().await;
            let mut req = self
                .client
                .request(method.clone(), &url)
                .headers(self.base_headers()?);
            if let Some(ref b) = body {
                req = req.json(b);
            }

            let resp = req.send().await.with_context(|| format!("Network error on {}", path))?;
            let status = resp.status();
            let resp_headers = resp.headers().clone();
            let text = resp.text().await.unwrap_or_default();

            if status == StatusCode::TOO_MANY_REQUESTS && attempts <= MAX_RATE_LIMIT_RETRIES {
                self.handle_rate_limit(&resp_headers, &text).await;
                continue;
            }

            if !status.is_success() {
                let msg = serde_json::from_str::<Value>(&text)
                    .ok()
                    .and_then(|v| v.get("message").and_then(|m| m.as_str()).map(|s| s.to_string()))
                    .unwrap_or_else(|| text.chars().take(200).collect());
                return Err(anyhow!("Discord API {} ({}): {}", status.as_u16(), path, msg));
            }

            if text.trim().is_empty() {
                return Ok(Value::Null);
            }
            return serde_json::from_str(&text)
                .with_context(|| format!("Failed to parse JSON from {}", path));
        }
    }

    pub async fn get_me(&self) -> Result<User> {
        let v = self.request_json(Method::GET, "/users/@me", None).await?;
        Ok(serde_json::from_value(v)?)
    }

    pub async fn get_guilds(&self) -> Result<Vec<Guild>> {
        let v = self.request_json(Method::GET, "/users/@me/guilds", None).await?;
        Ok(serde_json::from_value(v)?)
    }

    pub async fn get_guild_channels(&self, guild_id: &str) -> Result<Vec<Channel>> {
        let path = format!("/guilds/{}/channels", guild_id);
        let v = self.request_json(Method::GET, &path, None).await?;
        let raw: Vec<Channel> = serde_json::from_value(v)?;

        // Separate categories (kind == 4) from regular channels
        let mut categories: Vec<Channel> = raw.iter().filter(|c| c.kind == 4).cloned().collect();
        categories.sort_by_key(|c| c.position);

        let is_voice = |k: u8| k == 2 || k == 13;
        let mut uncategorized: Vec<Channel> = raw
            .iter()
            .filter(|c| c.kind != 4 && c.parent_id.is_none())
            .cloned()
            .collect();
        uncategorized.sort_by_key(|c| (is_voice(c.kind), c.position));

        let mut ordered = Vec::with_capacity(raw.len());
        ordered.extend(uncategorized);

        for cat in categories {
            let cat_id = cat.id.clone();
            let mut children: Vec<Channel> = raw
                .iter()
                .filter(|c| c.kind != 4 && c.parent_id.as_deref() == Some(cat_id.as_str()))
                .cloned()
                .collect();
            children.sort_by_key(|c| (is_voice(c.kind), c.position));
            ordered.push(cat);
            ordered.extend(children);
        }

        // Include any orphan channels whose parent_id wasn't in categories
        let seen: std::collections::HashSet<String> = ordered.iter().map(|c| c.id.clone()).collect();
        for ch in raw {
            if !seen.contains(&ch.id) {
                ordered.push(ch);
            }
        }

        Ok(ordered)
    }

    pub async fn search_guild_messages(&self, guild_id: &str, query: &str) -> Result<Vec<Message>> {
        let mut params: Vec<String> = Vec::new();
        let mut content_parts: Vec<&str> = Vec::new();
        for token in query.split_whitespace() {
            let lower = token.to_ascii_lowercase();
            if let Some(val) = lower.strip_prefix("has:") {
                if !val.is_empty() {
                    params.push(format!("has={}", url_encode(val)));
                }
            } else if let Some(val) = lower.strip_prefix("from:") {
                if val.chars().all(|c| c.is_ascii_digit()) && !val.is_empty() {
                    params.push(format!("author_id={}", url_encode(val)));
                } else {
                    content_parts.push(token);
                }
            } else if let Some(val) = lower.strip_prefix("in:") {
                if val.chars().all(|c| c.is_ascii_digit()) && !val.is_empty() {
                    params.push(format!("channel_id={}", url_encode(val)));
                } else {
                    content_parts.push(token);
                }
            } else if let Some(val) = lower.strip_prefix("min_id:") {
                if val.chars().all(|c| c.is_ascii_digit()) && !val.is_empty() {
                    params.push(format!("min_id={}", val));
                }
            } else if lower == "sort:oldest" {
                params.push("sort_by=timestamp".to_string());
                params.push("sort_order=asc".to_string());
            } else if let Some(val) = lower.strip_prefix("pinned:") {
                if val == "true" || val == "false" {
                    params.push(format!("pinned={}", val));
                }
            } else {
                content_parts.push(token);
            }
        }
        let content_str = content_parts.join(" ");
        if !content_str.trim().is_empty() {
            params.push(format!("content={}", url_encode(content_str.trim())));
        }
        if params.is_empty() {
            params.push(format!("content={}", url_encode(query.trim())));
        }
        let path = format!("/guilds/{}/messages/search?{}", guild_id, params.join("&"));
        let url = format!("{}{}", API_BASE, path);
        let mut attempts = 0;

        let v: Value = loop {
            attempts += 1;
            self.wait_for_global_rate_limit().await;
            let resp = self
                .client
                .get(&url)
                .headers(self.base_headers()?)
                .send()
                .await
                .with_context(|| format!("Network error on {}", path))?;
            let status = resp.status();
            let resp_headers = resp.headers().clone();
            let text = resp.text().await.unwrap_or_default();

            if status == StatusCode::ACCEPTED {
                return Err(anyhow!(
                    "Discord is still indexing this server's messages. Please try again in a moment."
                ));
            }
            if status == StatusCode::TOO_MANY_REQUESTS && attempts <= MAX_RATE_LIMIT_RETRIES {
                self.handle_rate_limit(&resp_headers, &text).await;
                continue;
            }
            if !status.is_success() {
                let msg = serde_json::from_str::<Value>(&text)
                    .ok()
                    .and_then(|j| j.get("message").and_then(|m| m.as_str()).map(|s| s.to_string()))
                    .unwrap_or_else(|| text.chars().take(200).collect());
                return Err(anyhow!("Discord API {} ({}): {}", status.as_u16(), path, msg));
            }
            break serde_json::from_str(&text)
                .with_context(|| format!("Failed to parse JSON from {}", path))?;
        };

        let mut results = Vec::new();
        if let Some(groups) = v.get("messages").and_then(|m| m.as_array()) {
            for group in groups {
                if let Some(arr) = group.as_array() {
                    if let Some(hit) = arr
                        .iter()
                        .find(|m| m.get("hit").and_then(|h| h.as_bool()).unwrap_or(false))
                        .or_else(|| arr.first())
                    {
                        if let Ok(msg) = serde_json::from_value::<Message>(hit.clone()) {
                            results.push(msg);
                        }
                    }
                }
            }
        }
        Ok(results)
    }

    pub async fn get_dm_channels(&self) -> Result<Vec<Channel>> {
        let v = self.request_json(Method::GET, "/users/@me/channels", None).await?;
        let mut dms: Vec<Channel> = serde_json::from_value(v)?;
        dms.sort_by(|a, b| b.last_message_id.cmp(&a.last_message_id));
        Ok(dms)
    }

    pub async fn get_messages(&self, channel_id: &str, before: Option<&str>) -> Result<Vec<Message>> {
        let path = match before {
            Some(b) if !b.is_empty() => format!("/channels/{}/messages?limit=50&before={}", channel_id, b),
            _ => format!("/channels/{}/messages?limit=50", channel_id),
        };
        let v = self.request_json(Method::GET, &path, None).await?;
        let mut msgs: Vec<Message> = serde_json::from_value(v)?;
        // Discord returns newest-first; reverse to chronological oldest->newest
        msgs.reverse();
        Ok(msgs)
    }

    pub async fn get_pinned_messages(&self, channel_id: &str) -> Result<Vec<Message>> {
        let path = format!("/channels/{}/pins", channel_id);
        let v = self.request_json(Method::GET, &path, None).await?;
        Ok(serde_json::from_value(v)?)
    }

    pub async fn send_message(
        &self,
        channel_id: &str,
        content: &str,
        reply_to_id: Option<&str>,
        ping_reply: bool,
    ) -> Result<Message> {
        let path = format!("/channels/{}/messages", channel_id);
        let mut payload = json!({
            "content": content,
            "tts": false,
            "nonce": generate_nonce(),
            "enforce_nonce": true
        });
        if let Some(ref_id) = reply_to_id {
            if !ref_id.is_empty() {
                payload["message_reference"] = json!({
                    "message_id": ref_id,
                    "fail_if_not_exists": false
                });
                payload["allowed_mentions"] = json!({
                    "parse": ["users", "roles", "everyone"],
                    "replied_user": ping_reply
                });
            }
        }
        if let Some(rest) = content.strip_prefix("@silent ") {
            payload["content"] = json!(rest);
            payload["flags"] = json!(SUPPRESS_NOTIFICATIONS_FLAG);
        }
        let v = self.request_json(Method::POST, &path, Some(payload)).await?;
        Ok(serde_json::from_value(v)?)
    }

    pub async fn send_attachment(
        &self,
        channel_id: &str,
        content: &str,
        filename: &str,
        bytes: Vec<u8>,
        mime_type: &str,
        reply_to_id: Option<&str>,
        ping_reply: bool,
    ) -> Result<Message> {
        let url = format!("{}/channels/{}/messages", API_BASE, channel_id);
        let mut payload = json!({
            "content": content,
            "nonce": generate_nonce(),
            "enforce_nonce": true
        });
        if let Some(ref_id) = reply_to_id {
            if !ref_id.is_empty() {
                payload["message_reference"] = json!({
                    "message_id": ref_id,
                    "fail_if_not_exists": false
                });
                payload["allowed_mentions"] = json!({
                    "parse": ["users", "roles", "everyone"],
                    "replied_user": ping_reply
                });
            }
        }
        let payload_json = serde_json::to_string(&payload)?;
        let mime = if mime_type.is_empty() {
            "application/octet-stream"
        } else {
            mime_type
        };

        let mut attempts = 0;
        loop {
            attempts += 1;
            let file_part = reqwest::multipart::Part::bytes(bytes.clone())
                .file_name(filename.to_string())
                .mime_str(mime)
                .context("Invalid MIME type")?;

            let form = reqwest::multipart::Form::new()
                .text("payload_json", payload_json.clone())
                .part("files[0]", file_part);

            self.wait_for_global_rate_limit().await;
            let resp = self
                .client
                .post(&url)
                .headers(self.base_headers()?)
                .multipart(form)
                .send()
                .await
                .context("Failed to upload attachment")?;

            let status = resp.status();
            let resp_headers = resp.headers().clone();
            let text = resp.text().await.unwrap_or_default();

            if status == StatusCode::TOO_MANY_REQUESTS && attempts <= MAX_RATE_LIMIT_RETRIES {
                self.handle_rate_limit(&resp_headers, &text).await;
                continue;
            }

            if !status.is_success() {
                return Err(anyhow!("{}", format_api_error("Upload failed", status, &text)));
            }
            return Ok(serde_json::from_str(&text)?);
        }
    }

    pub async fn edit_message(
        &self,
        channel_id: &str,
        message_id: &str,
        content: &str,
    ) -> Result<Message> {
        let path = format!("/channels/{}/messages/{}", channel_id, message_id);
        let v = self
            .request_json(Method::PATCH, &path, Some(json!({ "content": content })))
            .await?;
        Ok(serde_json::from_value(v)?)
    }

    pub async fn delete_message(&self, channel_id: &str, message_id: &str) -> Result<()> {
        let path = format!("/channels/{}/messages/{}", channel_id, message_id);
        let _ = self.request_json(Method::DELETE, &path, None).await?;
        Ok(())
    }

    pub async fn toggle_reaction(
        &self,
        channel_id: &str,
        message_id: &str,
        emoji: &str,
        add: bool,
    ) -> Result<()> {
        let encoded = url_encode(emoji);
        let path = format!(
            "/channels/{}/messages/{}/reactions/{}/@me",
            channel_id, message_id, encoded
        );
        let method = if add { Method::PUT } else { Method::DELETE };
        let _ = self.request_json(method, &path, None).await?;
        Ok(())
    }

    pub async fn ack_message(&self, channel_id: &str, message_id: &str) -> Result<()> {
        let path = format!("/channels/{}/messages/{}/ack", channel_id, message_id);
        self.request_json(Method::POST, &path, Some(json!({ "token": null }))).await?;
        Ok(())
    }

    /// First 100 users who reacted with `emoji`.
    pub async fn reaction_users(&self, channel_id: &str, message_id: &str, emoji: &str) -> Result<Value> {
        let path = format!(
            "/channels/{}/messages/{}/reactions/{}?limit=100",
            channel_id, message_id, url_encode(emoji)
        );
        self.request_json(Method::GET, &path, None).await
    }

    /// Clicks a button or submits a select menu on a bot's message.
    pub async fn component_interaction(&self, mut body: Value) -> Result<()> {
        let channel = body["channel_id"].as_str().unwrap_or_default().to_string();
        let info = self.request_json(Method::GET, &format!("/channels/{}", channel), None).await?;
        if let Some(guild) = info.get("guild_id") {
            body["guild_id"] = guild.clone();
        }
        let session = crate::gateway::SESSION_ID.read().map(|s| s.clone()).unwrap_or_default();
        let ms = SystemTime::now().duration_since(UNIX_EPOCH)?.as_millis() as u64;
        if body.get("type").is_none() {
            body["type"] = json!(3);
        }
        body["session_id"] = json!(session);
        body["nonce"] = json!((ms.saturating_sub(1_420_070_400_000) << 22).to_string());
        self.request_json(Method::POST, "/interactions", Some(body)).await?;
        Ok(())
    }

    pub async fn set_guild_muted(&self, guild_id: &str, muted: bool) -> Result<()> {
        let path = format!("/users/@me/guilds/{}/settings", guild_id);
        self.request_json(Method::PATCH, &path, Some(json!({ "muted": muted }))).await?;
        Ok(())
    }

    /// Runs a bot's slash command from the text typed after its name, e.g. `sub option:value`.
    pub async fn run_command(&self, channel_id: &str, command_id: &str, args: &str) -> Result<()> {
        let info = self.request_json(Method::GET, &format!("/channels/{}", channel_id), None).await?;
        let guild = info["guild_id"].as_str().ok_or_else(|| anyhow!("Bot commands only work in servers for now"))?;
        let index = self.get_guild_commands(guild).await?;
        let cmd = index["application_commands"]
            .as_array()
            .and_then(|a| a.iter().find(|c| c["id"].as_str() == Some(command_id)))
            .ok_or_else(|| anyhow!("That command is no longer available"))?;
        let mut data = json!({
            "id": command_id, "name": cmd["name"], "version": cmd["version"], "type": 1,
            "options": command_options(&cmd["options"], args.trim())?
        });
        if cmd.get("guild_id").is_some() {
            data["guild_id"] = cmd["guild_id"].clone();
        }
        self.component_interaction(json!({
            "type": 2, "channel_id": channel_id, "application_id": cmd["application_id"], "data": data
        }))
        .await
    }

    /// For the server-joining screens, which build their own requests in Kotlin.
    pub async fn join_api(&self, method: &str, path: &str, body: &str) -> Result<Value> {
        if !(path.starts_with("/guilds/") || path.starts_with("/discoverable-guilds") || path.starts_with("/channels/") || path.starts_with("/webhooks/") || path.starts_with("/users/@me/guilds/") || path.starts_with("/users/@me/notes/") || (path == "/auth/sessions" && method == "GET")) {
            return Err(anyhow!("Path not allowed"));
        }
        let method = Method::from_bytes(method.as_bytes())?;
        let body = if body.is_empty() { None } else { Some(serde_json::from_str(body)?) };
        self.request_json(method, path, body).await
    }

    pub async fn open_dm(&self, recipient_id: &str) -> Result<Channel> {
        let v = self
            .request_json(
                Method::POST,
                "/users/@me/channels",
                Some(json!({ "recipient_id": recipient_id })),
            )
            .await?;
        Ok(serde_json::from_value(v)?)
    }

    pub async fn toggle_pin(&self, channel_id: &str, message_id: &str, pin: bool) -> Result<()> {
        let path = format!("/channels/{}/pins/{}", channel_id, message_id);
        let method = if pin { Method::PUT } else { Method::DELETE };
        let _ = self.request_json(method, &path, None).await?;
        Ok(())
    }

    pub async fn trigger_typing(&self, channel_id: &str) -> Result<()> {
        let path = format!("/channels/{}/typing", channel_id);
        let _ = self.request_json(Method::POST, &path, Some(json!({}))).await?;
        Ok(())
    }

    pub async fn get_relationships(&self) -> Result<Value> {
        self.request_json(Method::GET, "/users/@me/relationships", None).await
    }

    pub async fn send_friend_request(&self, username: &str) -> Result<()> {
        let trimmed = username.trim();
        let body = if let Some((name, disc)) = trimmed.split_once('#') {
            let disc_num: Option<u32> = disc.trim().parse().ok();
            if let Some(d) = disc_num {
                json!({ "username": name.trim(), "discriminator": d })
            } else {
                json!({ "username": trimmed, "discriminator": Value::Null })
            }
        } else {
            json!({ "username": trimmed, "discriminator": Value::Null })
        };
        let _ = self
            .request_json(Method::POST, "/users/@me/relationships", Some(body))
            .await?;
        Ok(())
    }

    pub async fn manage_relationship(&self, user_id: &str, action: &str) -> Result<()> {
        let path = format!("/users/@me/relationships/{}", user_id);
        match action {
            "accept" => {
                let _ = self.request_json(Method::PUT, &path, Some(json!({}))).await?;
            }
            "block" => {
                let _ = self
                    .request_json(Method::PUT, &path, Some(json!({ "type": 2 })))
                    .await?;
            }
            _ => {
                let _ = self.request_json(Method::DELETE, &path, None).await?;
            }
        }
        Ok(())
    }

    pub async fn get_threads(&self, guild_id: &str, channel_id: Option<&str>) -> Result<Vec<Channel>> {
        let mut out: Vec<Channel> = Vec::new();
        let mut seen = std::collections::HashSet::<String>::new();

        if !guild_id.is_empty() {
            let active_path = format!("/guilds/{}/threads/active", guild_id);
            if let Ok(v) = self.request_json(Method::GET, &active_path, None).await {
                if let Some(arr) = v.get("threads").and_then(|t| t.as_array()) {
                    for item in arr {
                        if let Ok(ch) = serde_json::from_value::<Channel>(item.clone()) {
                            let matches_parent = match channel_id {
                                Some(cid) if !cid.is_empty() => ch.parent_id.as_deref() == Some(cid),
                                _ => true,
                            };
                            if matches_parent && seen.insert(ch.id.clone()) {
                                out.push(ch);
                            }
                        }
                    }
                }
            }
        }

        if let Some(cid) = channel_id {
            if !cid.is_empty() {
                let arch_path = format!("/channels/{}/threads/archived/public?limit=25", cid);
                if let Ok(v) = self.request_json(Method::GET, &arch_path, None).await {
                    if let Some(arr) = v.get("threads").and_then(|t| t.as_array()) {
                        for item in arr {
                            if let Ok(ch) = serde_json::from_value::<Channel>(item.clone()) {
                                if seen.insert(ch.id.clone()) {
                                    out.push(ch);
                                }
                            }
                        }
                    }
                }
            }
        }

        Ok(out)
    }

    pub async fn create_thread(
        &self,
        channel_id: &str,
        name: &str,
        message_id: Option<&str>,
        initial_content: Option<&str>,
    ) -> Result<Channel> {
        let clean_name = name.trim();
        let v = if let Some(mid) = message_id.filter(|s| !s.is_empty()) {
            let path = format!("/channels/{}/messages/{}/threads", channel_id, mid);
            self.request_json(Method::POST, &path, Some(json!({ "name": clean_name })))
                .await?
        } else if let Some(content) = initial_content.filter(|s| !s.trim().is_empty()) {
            let path = format!("/channels/{}/threads", channel_id);
            self.request_json(
                Method::POST,
                &path,
                Some(json!({
                    "name": clean_name,
                    "message": { "content": content.trim() }
                })),
            )
            .await?
        } else {
            let path = format!("/channels/{}/threads", channel_id);
            self.request_json(
                Method::POST,
                &path,
                Some(json!({ "name": clean_name, "type": 11 })),
            )
            .await?
        };
        Ok(serde_json::from_value(v)?)
    }

    pub async fn vote_poll(
        &self,
        channel_id: &str,
        message_id: &str,
        answer_ids: Vec<i32>,
    ) -> Result<()> {
        let path = format!(
            "/channels/{}/polls/{}/answers/@me",
            channel_id, message_id
        );
        let _ = self
            .request_json(Method::PUT, &path, Some(json!({ "answer_ids": answer_ids })))
            .await?;
        Ok(())
    }

    pub async fn forward_message(
        &self,
        target_channel_id: &str,
        source_channel_id: &str,
        source_message_id: &str,
    ) -> Result<Message> {
        let path = format!("/channels/{}/messages", target_channel_id);
        let body = json!({
            "message_reference": {
                "type": 1,
                "channel_id": source_channel_id,
                "message_id": source_message_id
            }
        });
        let v = self.request_json(Method::POST, &path, Some(body)).await?;
        Ok(serde_json::from_value(v)?)
    }

    pub async fn get_user_profile(&self, user_id: &str, guild_id: Option<&str>) -> Result<Value> {
        let mut path = format!(
            "/users/{}/profile?with_mutual_guilds=true&with_mutual_friends=true",
            user_id
        );
        if let Some(gid) = guild_id.filter(|s| !s.is_empty()) {
            path.push_str("&guild_id=");
            path.push_str(gid);
        }
        match self.request_json(Method::GET, &path, None).await {
            Ok(v) => Ok(v),
            Err(_) => {
                let fallback = format!("/users/{}", user_id);
                let user = self.request_json(Method::GET, &fallback, None).await?;
                Ok(json!({ "user": user }))
            }
        }
    }

    /// `GET /games?game_ids=…` for a comma-separated list, as desktop RustCord asks.
    pub async fn get_games(&self, ids: &str) -> Result<Value> {
        let query: Vec<String> = ids
            .split(',')
            .filter(|id| !id.is_empty() && id.bytes().all(|b| b.is_ascii_digit()))
            .take(20)
            .map(|id| format!("game_ids={id}"))
            .collect();
        let path = format!("/games?{}", query.join("&"));
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn get_guild(&self, guild_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}?with_counts=true", guild_id);
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn get_guild_roles(&self, guild_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}/roles", guild_id);
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn send_voice_message(
        &self,
        channel_id: &str,
        ogg_bytes: Vec<u8>,
        duration_secs: f32,
        waveform_b64: &str,
        reply_to: Option<&str>,
        ping_reply: bool,
    ) -> Result<Message> {
        let url = format!("{}/channels/{}/messages", API_BASE, channel_id);
        let mut payload = json!({
            "flags": 8192,
            "nonce": generate_nonce(),
            "enforce_nonce": true,
            "attachments": [{
                "id": "0",
                "filename": "voice-message.ogg",
                "duration_secs": duration_secs,
                "waveform": waveform_b64
            }]
        });
        if let Some(ref_id) = reply_to.filter(|s| !s.is_empty()) {
            payload["message_reference"] = json!({
                "message_id": ref_id,
                "fail_if_not_exists": false
            });
            payload["allowed_mentions"] = json!({
                "parse": ["users", "roles", "everyone"],
                "replied_user": ping_reply
            });
        }
        let payload_json = payload.to_string();
        let mut attempts = 0;

        loop {
            attempts += 1;
            self.wait_for_global_rate_limit().await;

            let file_part = reqwest::multipart::Part::bytes(ogg_bytes.clone())
                .file_name("voice-message.ogg")
                .mime_str("audio/ogg")
                .context("Invalid audio/ogg MIME type")?;
            let form = reqwest::multipart::Form::new()
                .text("payload_json", payload_json.clone())
                .part("files[0]", file_part);

            let resp = self
                .client
                .post(&url)
                .headers(self.base_headers()?)
                .multipart(form)
                .send()
                .await
                .context("Failed to upload voice message")?;

            let status = resp.status();
            let resp_headers = resp.headers().clone();
            let text = resp.text().await.unwrap_or_default();

            if status == StatusCode::TOO_MANY_REQUESTS && attempts <= MAX_RATE_LIMIT_RETRIES {
                self.handle_rate_limit(&resp_headers, &text).await;
                continue;
            }

            if !status.is_success() {
                return Err(anyhow!("{}", format_api_error("Voice message upload failed", status, &text)));
            }
            let v: Value = serde_json::from_str(&text)?;
            return Ok(serde_json::from_value(v)?);
        }
    }

    pub async fn get_guild_commands(&self, guild_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}/application-command-index", guild_id);
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn get_invite(&self, code: &str) -> Result<Value> {
        let clean = code
            .trim()
            .trim_start_matches("https://")
            .trim_start_matches("http://")
            .trim_start_matches("discord.gg/")
            .trim_start_matches("discord.com/invite/")
            .trim_start_matches("discordapp.com/invite/")
            .split(['?', '#', '/'])
            .next()
            .unwrap_or(code)
            .trim();
        let path = format!(
            "/invites/{}?with_counts=true&with_expiration=true",
            url_encode(clean)
        );
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn accept_invite(&self, code: &str) -> Result<Value> {
        let clean = code
            .trim()
            .trim_start_matches("https://")
            .trim_start_matches("http://")
            .trim_start_matches("discord.gg/")
            .trim_start_matches("discord.com/invite/")
            .trim_start_matches("discordapp.com/invite/")
            .split(['?', '#', '/'])
            .next()
            .unwrap_or(code)
            .trim();
        let path = format!("/invites/{}", url_encode(clean));
        self.request_json(Method::POST, &path, Some(json!({}))).await
    }

    pub async fn create_invite(
        &self,
        channel_id: &str,
        max_age: i32,
        max_uses: i32,
    ) -> Result<Value> {
        let path = format!("/channels/{}/invites", channel_id);
        let body = json!({
            "max_age": max_age.max(0),
            "max_uses": max_uses.max(0),
            "temporary": false,
            "unique": true
        });
        self.request_json(Method::POST, &path, Some(body)).await
    }

    pub async fn server_folders(&self) -> Result<Value> {
        use base64::Engine as _;
        let v = self
            .request_json(Method::GET, "/users/@me/settings-proto/1", None)
            .await?;
        let b64 = v.get("settings").and_then(Value::as_str).unwrap_or_default();
        let bytes = base64::engine::general_purpose::STANDARD.decode(b64).ok();
        let status = bytes.as_deref().and_then(crate::folders::custom_status).unwrap_or_default();
        let folders = bytes.and_then(|bytes| crate::folders::decode(&bytes));
        // A decode failure must not look like "no folders".
        let folders = folders.ok_or_else(|| anyhow!("couldn't read server folders"))?;
        let mut list: Vec<Value> = folders
                .into_iter()
                .map(|f| {
                    json!({
                        "id": f.id.to_string(),
                        "name": f.name,
                        "color": f.color,
                        "guild_ids": f.guild_ids.iter().map(u64::to_string).collect::<Vec<_>>(),
                    })
                })
                .collect();
        list.push(json!({ "id": "status", "name": status, "guild_ids": [] }));
        Ok(Value::Array(list))
    }

    pub async fn leave_guild(&self, guild_id: &str) -> Result<Value> {
        let path = format!("/users/@me/guilds/{}", guild_id);
        self.request_json(Method::DELETE, &path, Some(json!({ "lurking": false })))
            .await
    }

    pub async fn create_guild(&self, name: &str, captcha: &str) -> Result<Value> {
        self.wait_for_global_rate_limit().await;
        let mut req = self
            .client
            .post(format!("{}/guilds", API_BASE))
            .headers(self.base_headers()?)
            .json(&json!({ "name": name.trim() }));
        if let Ok(c) = serde_json::from_str::<Value>(captcha) {
            for (field, header) in [
                ("key", "X-Captcha-Key"),
                ("rqtoken", "X-Captcha-Rqtoken"),
                ("session_id", "X-Captcha-Session-Id"),
            ] {
                if let Some(v) = c[field].as_str().filter(|v| !v.is_empty()) {
                    req = req.header(header, v);
                }
            }
        }
        let resp = req.send().await.context("Network error creating server")?;
        let status = resp.status();
        let text = resp.text().await.unwrap_or_default();
        if !status.is_success() {
            if text.contains("captcha_sitekey") {
                return Err(anyhow!("CAPTCHA:{}", text));
            }
            return Err(anyhow!(
                "Discord API {}: {}",
                status.as_u16(),
                text.chars().take(200).collect::<String>()
            ));
        }
        serde_json::from_str(&text).context("Failed to parse the new server")
    }

    pub async fn delete_mention(&self, message_id: &str) -> Result<Value> {
        let path = format!("/users/@me/mentions/{}", message_id);
        self.request_json(Method::DELETE, &path, None).await
    }

    pub async fn leave_group(&self, channel_id: &str, silent: bool) -> Result<Value> {
        let path = format!("/channels/{}?silent={}", channel_id, silent);
        self.request_json(Method::DELETE, &path, None).await
    }

    pub async fn create_channel(
        &self,
        guild_id: &str,
        name: &str,
        channel_type: i32,
    ) -> Result<Value> {
        let path = format!("/guilds/{}/channels", guild_id);
        let body = json!({
            "name": name.trim(),
            "type": channel_type
        });
        self.request_json(Method::POST, &path, Some(body)).await
    }

    pub async fn kick_member(&self, guild_id: &str, user_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}/members/{}", guild_id, user_id);
        self.request_json(Method::DELETE, &path, None).await
    }

    pub async fn ban_member(
        &self,
        guild_id: &str,
        user_id: &str,
        delete_message_seconds: i32,
    ) -> Result<Value> {
        let path = format!("/guilds/{}/bans/{}", guild_id, user_id);
        let body = json!({
            "delete_message_seconds": delete_message_seconds.clamp(0, 604800)
        });
        self.request_json(Method::PUT, &path, Some(body)).await
    }

    pub async fn timeout_member(
        &self,
        guild_id: &str,
        user_id: &str,
        until_iso: &str,
    ) -> Result<Value> {
        let path = format!("/guilds/{}/members/{}", guild_id, user_id);
        let val = if until_iso.trim().is_empty() {
            Value::Null
        } else {
            Value::String(until_iso.trim().to_string())
        };
        let body = json!({ "communication_disabled_until": val });
        self.request_json(Method::PATCH, &path, Some(body)).await
    }

    pub async fn set_member_nick(
        &self,
        guild_id: &str,
        user_id: &str,
        nick: &str,
    ) -> Result<Value> {
        let path = format!("/guilds/{}/members/{}", guild_id, user_id);
        let val = if nick.trim().is_empty() {
            Value::Null
        } else {
            Value::String(nick.trim().to_string())
        };
        let body = json!({ "nick": val });
        self.request_json(Method::PATCH, &path, Some(body)).await
    }

    /// An empty guild id takes the tag off.
    pub async fn set_server_tag(&self, guild_id: &str) -> Result<Value> {
        let body = json!({
            "identity_guild_id": if guild_id.is_empty() { None } else { Some(guild_id) },
            "identity_enabled": !guild_id.is_empty()
        });
        self.request_json(Method::PUT, "/users/@me/clan", Some(body)).await
    }

    pub async fn update_my_profile(
        &self,
        global_name: &str,
        bio: &str,
        pronouns: &str,
    ) -> Result<Value> {
        let profile_body = json!({
            "bio": bio,
            "pronouns": pronouns
        });
        let profile_res = self
            .request_json(Method::PATCH, "/users/@me/profile", Some(profile_body))
            .await?;
        if !global_name.trim().is_empty() {
            if let Err(e) = self
                .request_json(
                    Method::PATCH,
                    "/users/@me",
                    Some(json!({ "global_name": global_name.trim() })),
                )
                .await
            {
                let msg = e.to_string();
                if msg.contains("captcha_key") || msg.contains("hcaptcha") {
                    return Err(anyhow!(
                        "Bio & pronouns saved, but Discord requires CAPTCHA to change Display Name — update Display Name in the official Discord app."
                    ));
                }
                return Err(e);
            }
        }
        Ok(profile_res)
    }

    pub async fn search_gifs(&self, query: &str) -> Result<Value> {
        let trimmed = query.trim();
        let path = if trimmed.is_empty() {
            "/gifs/trending?media_format=gif&provider=tenor&locale=en-US&limit=24".to_string()
        } else {
            format!(
                "/gifs/search?q={}&media_format=gif&provider=tenor&locale=en-US&limit=24",
                url_encode(trimmed)
            )
        };
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn create_poll(
        &self,
        channel_id: &str,
        question: &str,
        answers_json: &str,
        duration_hours: i32,
        allow_multiselect: bool,
    ) -> Result<Value> {
        let raw_answers: Vec<Value> = serde_json::from_str(answers_json)
            .map_err(|e| anyhow!("Invalid poll answers JSON: {}", e))?;
        let mut answers = Vec::new();
        for (idx, item) in raw_answers.into_iter().enumerate() {
            let text = item
                .get("text")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim()
                .to_string();
            if text.is_empty() {
                continue;
            }
            let emoji_name = item
                .get("emoji")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim()
                .to_string();
            let poll_media = if emoji_name.is_empty() {
                json!({ "text": text })
            } else {
                json!({ "text": text, "emoji": { "name": emoji_name } })
            };
            answers.push(json!({
                "answer_id": (idx + 1) as i32,
                "poll_media": poll_media
            }));
        }
        if answers.len() < 2 {
            return Err(anyhow!("A poll needs at least 2 answers"));
        }
        let path = format!("/channels/{}/messages", channel_id);
        let body = json!({
            "content": "",
            "poll": {
                "question": { "text": question.trim() },
                "answers": answers,
                "duration": duration_hours.clamp(1, 168),
                "allow_multiselect": allow_multiselect,
                "layout_type": 1
            }
        });
        self.request_json(Method::POST, &path, Some(body)).await
    }

    pub async fn create_group_dm(&self, recipient_ids_json: &str) -> Result<Value> {
        let recipients: Vec<String> = serde_json::from_str(recipient_ids_json)
            .map_err(|e| anyhow!("Invalid recipients JSON: {}", e))?;
        if recipients.is_empty() {
            return Err(anyhow!("Select at least 1 recipient"));
        }
        let body = json!({ "recipients": recipients });
        self.request_json(Method::POST, "/users/@me/channels", Some(body))
            .await
    }

    pub async fn update_channel(
        &self,
        channel_id: &str,
        name: &str,
        topic: &str,
        rate_limit_per_user: i32,
    ) -> Result<Value> {
        let path = format!("/channels/{}", channel_id);
        let mut obj = serde_json::Map::new();
        if !name.trim().is_empty() {
            obj.insert("name".to_string(), Value::String(name.trim().to_string()));
        }
        if topic != "__KEEP__" {
            obj.insert("topic".to_string(), Value::String(topic.trim().to_string()));
        }
        if rate_limit_per_user >= 0 {
            obj.insert(
                "rate_limit_per_user".to_string(),
                json!(rate_limit_per_user.clamp(0, 21600)),
            );
        }
        self.request_json(Method::PATCH, &path, Some(Value::Object(obj)))
            .await
    }

    pub async fn delete_channel(&self, channel_id: &str) -> Result<Value> {
        let path = format!("/channels/{}", channel_id);
        self.request_json(Method::DELETE, &path, None).await
    }

    pub async fn get_guild_bans(&self, guild_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}/bans?limit=100", guild_id);
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn unban_member(&self, guild_id: &str, user_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}/bans/{}", guild_id, user_id);
        self.request_json(Method::DELETE, &path, None).await
    }

    pub async fn get_guild_emojis(&self, guild_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}/emojis", guild_id);
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn get_guild_stickers(&self, guild_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}/stickers", guild_id);
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn send_sticker(
        &self,
        channel_id: &str,
        sticker_id: &str,
        reply_to: &str,
    ) -> Result<Value> {
        let path = format!("/channels/{}/messages", channel_id);
        let mut body = json!({
            "sticker_ids": [sticker_id.trim()]
        });
        if !reply_to.trim().is_empty() {
            if let Some(map) = body.as_object_mut() {
                map.insert(
                    "message_reference".to_string(),
                    json!({ "message_id": reply_to.trim(), "fail_if_not_exists": false }),
                );
            }
        }
        self.request_json(Method::POST, &path, Some(body)).await
    }

    pub async fn get_guild_audit_logs(&self, guild_id: &str, limit: i32) -> Result<Value> {
        let path = format!(
            "/guilds/{}/audit-logs?limit={}",
            guild_id,
            limit.clamp(1, 50)
        );
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn get_guild_soundboard_sounds(&self, guild_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}/soundboard-sounds", guild_id);
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn send_soundboard_sound(
        &self,
        channel_id: &str,
        sound_id: &str,
        source_guild_id: &str,
    ) -> Result<Value> {
        let path = format!("/channels/{}/send-soundboard-sound", channel_id);
        let mut body = json!({ "sound_id": sound_id.trim() });
        if !source_guild_id.trim().is_empty() {
            if let Some(map) = body.as_object_mut() {
                map.insert(
                    "source_guild_id".to_string(),
                    Value::String(source_guild_id.trim().to_string()),
                );
            }
        }
        self.request_json(Method::POST, &path, Some(body)).await
    }

    pub async fn ring_dm_call(&self, channel_id: &str) -> Result<Value> {
        let path = format!("/channels/{}/call/ring", channel_id);
        self.request_json(Method::POST, &path, Some(json!({ "recipients": Value::Null })))
            .await
    }

    pub async fn stop_ringing_dm_call(&self, channel_id: &str) -> Result<Value> {
        let path = format!("/channels/{}/call/stop-ringing", channel_id);
        self.request_json(Method::POST, &path, Some(json!({ "recipients": Value::Null })))
            .await
    }

    pub async fn create_guild_role(
        &self,
        guild_id: &str,
        name: &str,
        color: i32,
    ) -> Result<Value> {
        let path = format!("/guilds/{}/roles", guild_id);
        let body = json!({
            "name": name.trim(),
            "color": color.max(0),
            "hoist": false,
            "mentionable": true
        });
        self.request_json(Method::POST, &path, Some(body)).await
    }

    pub async fn delete_guild_role(&self, guild_id: &str, role_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}/roles/{}", guild_id, role_id);
        self.request_json(Method::DELETE, &path, None).await
    }

    pub async fn add_member_role(
        &self,
        guild_id: &str,
        user_id: &str,
        role_id: &str,
    ) -> Result<Value> {
        let path = format!("/guilds/{}/members/{}/roles/{}", guild_id, user_id, role_id);
        self.request_json(Method::PUT, &path, None).await
    }

    pub async fn remove_member_role(
        &self,
        guild_id: &str,
        user_id: &str,
        role_id: &str,
    ) -> Result<Value> {
        let path = format!("/guilds/{}/members/{}/roles/{}", guild_id, user_id, role_id);
        self.request_json(Method::DELETE, &path, None).await
    }

    pub async fn get_guild_scheduled_events(&self, guild_id: &str) -> Result<Value> {
        let path = format!("/guilds/{}/scheduled-events?with_user_count=true", guild_id);
        self.request_json(Method::GET, &path, None).await
    }

    pub async fn update_stage_voice_state(
        &self,
        guild_id: &str,
        channel_id: &str,
        request_to_speak: bool,
        suppress: Option<bool>,
    ) -> Result<Value> {
        let path = format!("/guilds/{}/voice-states/@me", guild_id);
        let mut body = json!({
            "channel_id": channel_id,
            "request_to_speak_timestamp": if request_to_speak {
                Value::String(iso8601_utc_now())
            } else {
                Value::Null
            }
        });
        if let Some(sup) = suppress {
            body["suppress"] = json!(sup);
        }
        self.request_json(Method::PATCH, &path, Some(body)).await
    }

    pub async fn update_thread_state(
        &self,
        channel_id: &str,
        archived: bool,
        locked: bool,
    ) -> Result<Value> {
        let path = format!("/channels/{}", channel_id);
        let body = json!({
            "archived": archived,
            "locked": locked
        });
        self.request_json(Method::PATCH, &path, Some(body)).await
    }
}

fn url_encode(input: &str) -> String {
    let mut out = String::new();
    for b in input.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' | b':' => {
                out.push(b as char);
            }
            _ => {
                out.push_str(&format!("%{:02X}", b));
            }
        }
    }
    out
}

fn iso8601_utc_now() -> String {
    let secs = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0);
    let days = (secs / 86_400) as i64;
    let rem = secs % 86_400;
    let hour = rem / 3600;
    let minute = (rem % 3600) / 60;
    let second = rem % 60;
    // Howard Hinnant's civil-from-days algorithm
    let z = days + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = (z - era * 146_097) as u64;
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let y = (yoe as i64) + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let day = doy - (153 * mp + 2) / 5 + 1;
    let month = if mp < 10 { mp + 3 } else { mp - 9 };
    let year = if month <= 2 { y + 1 } else { y };
    format!(
        "{:04}-{:02}-{:02}T{:02}:{:02}:{:02}.000Z",
        year, month, day, hour, minute, second
    )
}

fn command_options(spec: &Value, args: &str) -> Result<Vec<Value>> {
    let spec: &[Value] = spec.as_array().map(Vec::as_slice).unwrap_or(&[]);
    // Types 1 and 2 are subcommands and subcommand groups.
    if spec.iter().any(|o| matches!(o["type"].as_u64(), Some(1 | 2))) {
        let (head, rest) = args.split_once(' ').unwrap_or((args, ""));
        let sub = spec.iter().find(|o| o["name"].as_str() == Some(head)).ok_or_else(|| {
            let names: Vec<&str> = spec.iter().filter_map(|o| o["name"].as_str()).collect();
            anyhow!("Type a subcommand: {}", names.join(", "))
        })?;
        let inner = command_options(&sub["options"], rest.trim())?;
        return Ok(vec![json!({ "type": sub["type"], "name": head, "options": inner })]);
    }
    // Find each `name:` that starts a word; a value runs until the next one.
    let mut found: Vec<(usize, usize, &Value)> = Vec::new();
    for o in spec {
        let key = format!("{}:", o["name"].as_str().unwrap_or_default());
        if let Some((at, _)) = args.match_indices(&key).find(|(i, _)| *i == 0 || args[..*i].ends_with(' ')) {
            found.push((at, at + key.len(), o));
        }
    }
    found.sort_by_key(|f| f.0);
    let mut values: Vec<(&Value, &str)> = Vec::new();
    for (i, (_, start, o)) in found.iter().enumerate() {
        let end = found.get(i + 1).map_or(args.len(), |n| n.0);
        values.push((*o, args[*start..end].trim()));
    }
    // Plain text with no names goes to the first option.
    if values.is_empty() && !args.is_empty() {
        if let Some(first) = spec.first() {
            values.push((first, args));
        }
    }
    for o in spec {
        if o["required"].as_bool() == Some(true) && !values.iter().any(|(v, _)| v["name"] == o["name"]) {
            return Err(anyhow!("Missing option {}:", o["name"].as_str().unwrap_or_default()));
        }
    }
    values
        .into_iter()
        .map(|(o, text)| {
            let kind = o["type"].as_u64().unwrap_or(3);
            let choice = o["choices"]
                .as_array()
                .and_then(|c| c.iter().find(|c| c["name"].as_str() == Some(text)));
            let bad = || anyhow!("Invalid value for {}", o["name"].as_str().unwrap_or_default());
            let value = if let Some(c) = choice {
                c["value"].clone()
            } else {
                match kind {
                    4 => json!(text.parse::<i64>().map_err(|_| bad())?),
                    5 => json!(text.parse::<bool>().map_err(|_| bad())?),
                    10 => json!(text.parse::<f64>().map_err(|_| bad())?),
                    6..=9 => json!(text.chars().filter(char::is_ascii_digit).collect::<String>()),
                    11 => return Err(anyhow!("File options aren't supported yet")),
                    _ => json!(text),
                }
            };
            Ok(json!({ "type": kind, "name": o["name"], "value": value }))
        })
        .collect()
}
