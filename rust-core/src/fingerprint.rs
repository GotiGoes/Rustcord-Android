//! Client identity headers presented to Discord REST v9 and Gateway v9,
//! adapted from RustCord's `crates/discord/src/fingerprint.rs`.

use base64::engine::general_purpose::STANDARD;
use base64::Engine;
use serde_json::json;
use std::sync::RwLock;

pub const CLIENT_BUILD_NUMBER: u64 = 700_817;
pub const CAPABILITIES: u64 = 1_767_421;
pub const DEBUG_OPTIONS: &str = "bugReporterEnabled";
pub const USER_AGENT: &str = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

static LOCALE: RwLock<String> = RwLock::new(String::new());
static TIMEZONE: RwLock<String> = RwLock::new(String::new());

pub fn set_locale_and_timezone(locale: &str, timezone: &str) {
    if let Ok(mut l) = LOCALE.write() {
        *l = if locale.is_empty() {
            "en-US".to_string()
        } else {
            locale.to_string()
        };
    }
    if let Ok(mut tz) = TIMEZONE.write() {
        *tz = timezone.to_string();
    }
}

pub fn current_locale() -> String {
    LOCALE
        .read()
        .ok()
        .filter(|s| !s.is_empty())
        .map(|s| s.clone())
        .unwrap_or_else(|| "en-US".to_string())
}

pub fn current_timezone() -> String {
    TIMEZONE
        .read()
        .ok()
        .map(|s| s.clone())
        .unwrap_or_default()
}

pub fn properties_json() -> serde_json::Value {
    json!({
        "os": "Android",
        "browser": "Chrome",
        "device": "",
        "system_locale": current_locale(),
        "browser_user_agent": USER_AGENT,
        "browser_version": "131.0.0.0",
        "os_version": "14",
        "referrer": "",
        "referring_domain": "",
        "referrer_current": "",
        "referring_domain_current": "",
        "release_channel": "stable",
        "client_build_number": CLIENT_BUILD_NUMBER,
        "client_event_source": serde_json::Value::Null
    })
}

pub fn super_properties_base64() -> String {
    let raw = serde_json::to_string(&properties_json()).unwrap_or_default();
    STANDARD.encode(raw.as_bytes())
}
