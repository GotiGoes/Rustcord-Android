//! JNI entrypoints exposing RustCord's Discord REST v9 & Gateway v9 engine to Android Kotlin.

mod fingerprint;
mod folders;
mod gateway;
mod http;
mod model;
mod voice;
mod voice_crypto;

use gateway::GatewayCmd;
use http::DiscordHttp;
use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jboolean, jbyteArray, jint, jstring};
use voice::VoiceAudioHub;
use jni::JNIEnv;
use model::UiGatewayEvent;
use once_cell::sync::OnceCell;
use serde_json::{json, Value};
use std::sync::{Arc, Mutex};
use tokio::runtime::Runtime;
use tokio::sync::mpsc::UnboundedSender;

struct AppCore {
    http: Option<DiscordHttp>,
    gateway_tx: Option<UnboundedSender<GatewayCmd>>,
    events: Arc<Mutex<Vec<UiGatewayEvent>>>,
    voice_audio: Arc<VoiceAudioHub>,
    voice_guild_id: Option<String>,
    voice_channel_id: Option<String>,
}

static RUNTIME: OnceCell<Runtime> = OnceCell::new();
static CORE: OnceCell<Mutex<AppCore>> = OnceCell::new();

fn runtime() -> &'static Runtime {
    RUNTIME.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .expect("Failed to create Tokio runtime")
    })
}

fn core_state() -> &'static Mutex<AppCore> {
    CORE.get_or_init(|| {
        Mutex::new(AppCore {
            http: None,
            gateway_tx: None,
            events: Arc::new(Mutex::new(Vec::new())),
            voice_audio: Arc::new(VoiceAudioHub::default()),
            voice_guild_id: None,
            voice_channel_id: None,
        })
    })
}

fn ok_json(data: Value) -> String {
    json!({ "ok": true, "data": data }).to_string()
}

fn err_json(msg: impl ToString) -> String {
    json!({ "ok": false, "error": msg.to_string() }).to_string()
}

fn to_jstring(env: &JNIEnv, s: &str) -> jstring {
    env.new_string(s)
        .map(|js| js.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

fn get_string(env: &mut JNIEnv, input: JString) -> String {
    if input.is_null() {
        return String::new();
    }
    env.get_string(&input)
        .map(|s| s.into())
        .unwrap_or_default()
}

fn current_http() -> Result<DiscordHttp, String> {
    core_state()
        .lock()
        .map_err(|_| "Core lock poisoned".to_string())?
        .http
        .clone()
        .ok_or_else(|| "Not connected".to_string())
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeInit(
    _env: JNIEnv,
    _class: JClass,
) {
    android_logger::init_once(
        android_logger::Config::default()
            .with_max_level(log::LevelFilter::Info)
            .with_tag("RustCord"),
    );
    let _ = rustls::crypto::ring::default_provider().install_default();
    let _ = runtime();
    let _ = core_state();
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeConnect(
    mut env: JNIEnv,
    _class: JClass,
    token: JString,
    locale: JString,
    timezone: JString,
) -> jstring {
    let token_str = get_string(&mut env, token).trim().to_string();
    let locale_str = get_string(&mut env, locale);
    let tz_str = get_string(&mut env, timezone);

    if token_str.is_empty() {
        return to_jstring(&env, &err_json("Token cannot be empty"));
    }

    fingerprint::set_locale_and_timezone(&locale_str, &tz_str);

    let http = match DiscordHttp::new(token_str.clone()) {
        Ok(h) => h,
        Err(e) => return to_jstring(&env, &err_json(e)),
    };

    let me = match runtime().block_on(http.get_me()) {
        Ok(u) => u,
        Err(e) => return to_jstring(&env, &err_json(e)),
    };

    if let Ok(mut guard) = core_state().lock() {
        if let Some(old_tx) = guard.gateway_tx.take() {
            let _ = old_tx.send(GatewayCmd::Shutdown);
        }
        if let Ok(mut q) = guard.events.lock() {
            q.clear();
        }
        let events_arc = Arc::clone(&guard.events);
        let audio_arc = Arc::clone(&guard.voice_audio);
        audio_arc.clear_inbound();
        let tx = runtime().block_on(async { gateway::spawn_gateway(token_str, events_arc, audio_arc) });
        guard.voice_guild_id = None;
        guard.voice_channel_id = None;
        guard.http = Some(http);
        guard.gateway_tx = Some(tx);
    }

    let out = serde_json::to_value(&me).map(ok_json).unwrap_or_else(err_json);
    to_jstring(&env, &out)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeDisconnect(
    _env: JNIEnv,
    _class: JClass,
) {
    if let Ok(mut guard) = core_state().lock() {
        if let Some(tx) = guard.gateway_tx.take() {
            let _ = tx.send(GatewayCmd::Shutdown);
        }
        guard.voice_guild_id = None;
        guard.voice_channel_id = None;
        guard.voice_audio.clear_inbound();
        guard.http = None;
        if let Ok(mut q) = guard.events.lock() {
            q.clear();
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativePollEvents(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let drained: Vec<UiGatewayEvent> = core_state()
        .lock()
        .ok()
        .and_then(|g| g.events.lock().ok().map(|mut q| std::mem::take(&mut *q)))
        .unwrap_or_default();

    let out = serde_json::to_string(&drained).unwrap_or_else(|_| "[]".to_string());
    to_jstring(&env, &out)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuilds(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guilds())
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuildChannels(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guild_channels(&gid))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetDmChannels(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_dm_channels())
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetMessages(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    before_id: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let bid = get_string(&mut env, before_id);
    let before = if bid.is_empty() { None } else { Some(bid.as_str()) };
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_messages(&cid, before))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetPinnedMessages(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_pinned_messages(&cid))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSendMessage(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    content: JString,
    reply_to_id: JString,
    ping_reply: jni::sys::jboolean,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let text = get_string(&mut env, content);
    let reply = get_string(&mut env, reply_to_id);
    let reply_opt = if reply.is_empty() { None } else { Some(reply.as_str()) };
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.send_message(&cid, &text, reply_opt, ping_reply != 0))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSendAttachment(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    content: JString,
    filename: JString,
    bytes: JByteArray,
    mime_type: JString,
    reply_to_id: JString,
    ping_reply: jboolean,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let text = get_string(&mut env, content);
    let fname = get_string(&mut env, filename);
    let mime = get_string(&mut env, mime_type);
    let reply = get_string(&mut env, reply_to_id);
    let reply_opt = if reply.is_empty() { None } else { Some(reply.as_str()) };
    let raw_bytes = match env.convert_byte_array(&bytes) {
        Ok(b) => b,
        Err(e) => return to_jstring(&env, &err_json(format!("Failed to read attachment bytes: {}", e))),
    };

    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.send_attachment(&cid, &text, &fname, raw_bytes, &mime, reply_opt, ping_reply != 0))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeEditMessage(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    message_id: JString,
    content: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let mid = get_string(&mut env, message_id);
    let text = get_string(&mut env, content);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.edit_message(&cid, &mid, &text))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeDeleteMessage(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    message_id: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let mid = get_string(&mut env, message_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.delete_message(&cid, &mid))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeToggleReaction(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    message_id: JString,
    emoji: JString,
    add: jboolean,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let mid = get_string(&mut env, message_id);
    let em = get_string(&mut env, emoji);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.toggle_reaction(&cid, &mid, &em, add != 0))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeTriggerTyping(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.trigger_typing(&cid))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeUpdatePresence(
    mut env: JNIEnv,
    _class: JClass,
    status: JString,
    custom_text: JString,
) {
    let st = get_string(&mut env, status);
    let ct = get_string(&mut env, custom_text);
    if let Ok(guard) = core_state().lock() {
        if let Some(ref tx) = guard.gateway_tx {
            let _ = tx.send(GatewayCmd::UpdatePresence {
                status: st,
                custom_text: if ct.is_empty() { None } else { Some(ct) },
            });
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSearchMessages(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    query: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let q = get_string(&mut env, query);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.search_guild_messages(&gid, &q))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeJoinVoice(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    channel_id: JString,
    self_mute: jboolean,
    self_deaf: jboolean,
) {
    let gid = get_string(&mut env, guild_id);
    let cid = get_string(&mut env, channel_id);
    if let Ok(mut guard) = core_state().lock() {
        guard.voice_guild_id = if gid.is_empty() { None } else { Some(gid.clone()) };
        guard.voice_channel_id = if cid.is_empty() { None } else { Some(cid.clone()) };
        guard.voice_audio.set_mute_deaf(self_mute != 0, self_deaf != 0);
        if let Some(ref tx) = guard.gateway_tx {
            let _ = tx.send(GatewayCmd::VoiceStateUpdate {
                guild_id: guard.voice_guild_id.clone(),
                channel_id: guard.voice_channel_id.clone(),
                self_mute: self_mute != 0,
                self_deaf: self_deaf != 0,
                self_video: false,
            });
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeLeaveVoice(
    _env: JNIEnv,
    _class: JClass,
) {
    if let Ok(mut guard) = core_state().lock() {
        let gid = guard.voice_guild_id.take();
        guard.voice_channel_id = None;
        guard.voice_audio.clear_inbound();
        if let Some(ref tx) = guard.gateway_tx {
            let _ = tx.send(GatewayCmd::VoiceStateUpdate {
                guild_id: gid,
                channel_id: None,
                self_mute: false,
                self_deaf: false,
                self_video: false,
            });
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeUpdateVoiceState(
    _env: JNIEnv,
    _class: JClass,
    self_mute: jboolean,
    self_deaf: jboolean,
) {
    if let Ok(guard) = core_state().lock() {
        guard.voice_audio.set_mute_deaf(self_mute != 0, self_deaf != 0);
        if let Some(ref tx) = guard.gateway_tx {
            let _ = tx.send(GatewayCmd::VoiceStateUpdate {
                guild_id: guard.voice_guild_id.clone(),
                channel_id: guard.voice_channel_id.clone(),
                self_mute: self_mute != 0,
                self_deaf: self_deaf != 0,
                self_video: false,
            });
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeOpenDm(
    mut env: JNIEnv,
    _class: JClass,
    recipient_id: JString,
) -> jstring {
    let rid = get_string(&mut env, recipient_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.open_dm(&rid))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeTogglePin(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    message_id: JString,
    pin: jboolean,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let mid = get_string(&mut env, message_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.toggle_pin(&cid, &mid, pin != 0))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSendVoiceOpus(
    env: JNIEnv,
    _class: JClass,
    opus: JByteArray,
) {
    if let Ok(bytes) = env.convert_byte_array(&opus) {
        if let Ok(guard) = core_state().lock() {
            guard.voice_audio.send_opus(bytes);
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativePollVoiceAudio(
    env: JNIEnv,
    _class: JClass,
) -> jbyteArray {
    let packed = core_state()
        .lock()
        .map(|g| g.voice_audio.drain_inbound_packed())
        .unwrap_or_default();
    env.byte_array_from_slice(&packed)
        .map(|arr| arr.into_raw())
        .unwrap_or(std::ptr::null_mut())
}


#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetRelationships(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_relationships())
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSendFriendRequest(
    mut env: JNIEnv,
    _class: JClass,
    username: JString,
) -> jstring {
    let uname = get_string(&mut env, username);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.send_friend_request(&uname))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeManageRelationship(
    mut env: JNIEnv,
    _class: JClass,
    user_id: JString,
    action: JString,
) -> jstring {
    let uid = get_string(&mut env, user_id);
    let act = get_string(&mut env, action);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.manage_relationship(&uid, &act))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}


#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetThreads(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    channel_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let cid = get_string(&mut env, channel_id);
    let cid_opt = if cid.is_empty() { None } else { Some(cid.as_str()) };
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_threads(&gid, cid_opt))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeCreateThread(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    name: JString,
    message_id: JString,
    initial_content: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let tname = get_string(&mut env, name);
    let mid = get_string(&mut env, message_id);
    let content = get_string(&mut env, initial_content);
    let mid_opt = if mid.is_empty() { None } else { Some(mid.as_str()) };
    let content_opt = if content.is_empty() { None } else { Some(content.as_str()) };
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.create_thread(&cid, &tname, mid_opt, content_opt))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeVotePoll(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    message_id: JString,
    answer_ids_csv: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let mid = get_string(&mut env, message_id);
    let csv = get_string(&mut env, answer_ids_csv);
    let ids: Vec<i32> = csv
        .split(',')
        .filter_map(|s| s.trim().parse::<i32>().ok())
        .collect();
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.vote_poll(&cid, &mid, ids))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeForwardMessage(
    mut env: JNIEnv,
    _class: JClass,
    target_channel_id: JString,
    source_channel_id: JString,
    source_message_id: JString,
) -> jstring {
    let tcid = get_string(&mut env, target_channel_id);
    let scid = get_string(&mut env, source_channel_id);
    let smid = get_string(&mut env, source_message_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.forward_message(&tcid, &scid, &smid))
            .and_then(|v| Ok(serde_json::to_value(v)?))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetUserProfile(
    mut env: JNIEnv,
    _class: JClass,
    user_id: JString,
    guild_id: JString,
) -> jstring {
    let uid = get_string(&mut env, user_id);
    let gid = get_string(&mut env, guild_id);
    let gid_opt = if gid.is_empty() { None } else { Some(gid.as_str()) };
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_user_profile(&uid, gid_opt))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuildRoles(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guild_roles(&gid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSendVoiceMessage(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    ogg_bytes: jbyteArray,
    duration_secs: jni::sys::jfloat,
    waveform_b64: JString,
    reply_to_id: JString,
    ping_reply: jboolean,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let wf = get_string(&mut env, waveform_b64);
    let rid = get_string(&mut env, reply_to_id);
    let bytes_res = if ogg_bytes.is_null() {
        Err(anyhow::anyhow!("Voice recording buffer is null"))
    } else {
        let jb = unsafe { JByteArray::from_raw(ogg_bytes) };
        let res = env
            .convert_byte_array(&jb)
            .map_err(|e| anyhow::anyhow!("Failed to read voice bytes: {}", e));
        std::mem::forget(jb);
        res
    };
    let res = match bytes_res {
        Err(e) => err_json(e),
        Ok(bytes) => {
            if bytes.is_empty() {
                err_json(anyhow::anyhow!("Voice recording is empty"))
            } else {
                let rid_opt = if rid.is_empty() { None } else { Some(rid.as_str()) };
                match current_http() {
                    Ok(h) => runtime()
                        .block_on(h.send_voice_message(&cid, bytes, duration_secs, &wf, rid_opt, ping_reply != 0))
                        .and_then(|m| Ok(serde_json::to_value(m)?))
                        .map(ok_json)
                        .unwrap_or_else(err_json),
                    Err(e) => err_json(e),
                }
            }
        }
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuildCommands(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guild_commands(&gid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSetVoiceVideo(
    _env: JNIEnv,
    _class: JClass,
    self_mute: jboolean,
    self_deaf: jboolean,
    self_video: jboolean,
) {
    if let Ok(guard) = core_state().lock() {
        let active = self_video != 0;
        guard.voice_audio.set_video(active);
        if let Some(ref tx) = guard.gateway_tx {
            let _ = tx.send(GatewayCmd::VoiceStateUpdate {
                guild_id: guard.voice_guild_id.clone(),
                channel_id: guard.voice_channel_id.clone(),
                self_mute: self_mute != 0,
                self_deaf: self_deaf != 0,
                self_video: active,
            });
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeStartScreenShare(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    channel_id: JString,
) {
    let gid = get_string(&mut env, guild_id);
    let cid = get_string(&mut env, channel_id);
    if let Ok(guard) = core_state().lock() {
        guard.voice_audio.set_video(true);
        if let Some(ref tx) = guard.gateway_tx {
            let _ = tx.send(GatewayCmd::StreamCreate {
                guild_id: gid,
                channel_id: cid,
            });
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeStopScreenShare(
    mut env: JNIEnv,
    _class: JClass,
    stream_key: JString,
) {
    let sk = get_string(&mut env, stream_key);
    if let Ok(guard) = core_state().lock() {
        guard.voice_audio.set_video(false);
        if let Some(ref tx) = guard.gateway_tx {
            let _ = tx.send(GatewayCmd::StreamDelete { stream_key: sk });
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSendVideoH264(
    env: JNIEnv,
    _class: JClass,
    frame_bytes: jbyteArray,
) {
    if frame_bytes.is_null() {
        return;
    }
    let jarr = unsafe { JByteArray::from_raw(frame_bytes) };
    if let Ok(bytes) = env.convert_byte_array(jarr) {
        if let Ok(guard) = core_state().lock() {
            guard.voice_audio.send_video_h264(bytes);
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativePollVideoFrames(
    env: JNIEnv,
    _class: JClass,
) -> jbyteArray {
    let packed = core_state()
        .lock()
        .map(|g| g.voice_audio.drain_inbound_video_packed())
        .unwrap_or_default();
    env.byte_array_from_slice(&packed)
        .map(|arr| arr.into_raw())
        .unwrap_or(std::ptr::null_mut())
}


#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetInvite(
    mut env: JNIEnv,
    _class: JClass,
    code: JString,
) -> jstring {
    let c = get_string(&mut env, code);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_invite(&c))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeAcceptInvite(
    mut env: JNIEnv,
    _class: JClass,
    code: JString,
) -> jstring {
    let c = get_string(&mut env, code);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.accept_invite(&c))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeCreateInvite(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    max_age: jint,
    max_uses: jint,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.create_invite(&cid, max_age, max_uses))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetFolders(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.server_folders())
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGames(
    mut env: JNIEnv,
    _class: JClass,
    ids: JString,
) -> jstring {
    let ids = get_string(&mut env, ids);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_games(&ids))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuild(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guild(&gid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeLeaveGuild(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.leave_guild(&gid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeCreateGuild(
    mut env: JNIEnv,
    _class: JClass,
    name: JString,
    captcha: JString,
) -> jstring {
    let name = get_string(&mut env, name);
    let captcha = get_string(&mut env, captcha);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.create_guild(&name, &captcha))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeLeaveGroup(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    silent: jboolean,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.leave_group(&cid, silent != 0))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeDeleteMention(
    mut env: JNIEnv,
    _class: JClass,
    message_id: JString,
) -> jstring {
    let mid = get_string(&mut env, message_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.delete_mention(&mid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSetServerTag(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.set_server_tag(&gid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeCreateChannel(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    name: JString,
    channel_type: jint,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let n = get_string(&mut env, name);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.create_channel(&gid, &n, channel_type))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeKickMember(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    user_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let uid = get_string(&mut env, user_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.kick_member(&gid, &uid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeBanMember(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    user_id: JString,
    delete_seconds: jint,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let uid = get_string(&mut env, user_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.ban_member(&gid, &uid, delete_seconds))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeTimeoutMember(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    user_id: JString,
    until_iso: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let uid = get_string(&mut env, user_id);
    let until = get_string(&mut env, until_iso);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.timeout_member(&gid, &uid, &until))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSetMemberNick(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    user_id: JString,
    nick: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let uid = get_string(&mut env, user_id);
    let n = get_string(&mut env, nick);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.set_member_nick(&gid, &uid, &n))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeUpdateMyProfile(
    mut env: JNIEnv,
    _class: JClass,
    global_name: JString,
    bio: JString,
    pronouns: JString,
) -> jstring {
    let gn = get_string(&mut env, global_name);
    let b = get_string(&mut env, bio);
    let p = get_string(&mut env, pronouns);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.update_my_profile(&gn, &b, &p))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSearchGifs(
    mut env: JNIEnv,
    _class: JClass,
    query: JString,
) -> jstring {
    let q = get_string(&mut env, query);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.search_gifs(&q))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeCreatePoll(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    question: JString,
    answers_json: JString,
    duration_hours: jint,
    allow_multiselect: jboolean,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let q = get_string(&mut env, question);
    let a = get_string(&mut env, answers_json);
    let multi = allow_multiselect != 0;
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.create_poll(&cid, &q, &a, duration_hours, multi))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeCreateGroupDm(
    mut env: JNIEnv,
    _class: JClass,
    recipient_ids_json: JString,
) -> jstring {
    let rec = get_string(&mut env, recipient_ids_json);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.create_group_dm(&rec))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeUpdateChannel(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    name: JString,
    topic: JString,
    rate_limit_per_user: jint,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let n = get_string(&mut env, name);
    let t = get_string(&mut env, topic);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.update_channel(&cid, &n, &t, rate_limit_per_user))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeDeleteChannel(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.delete_channel(&cid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuildBans(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guild_bans(&gid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeUnbanMember(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    user_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let uid = get_string(&mut env, user_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.unban_member(&gid, &uid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuildEmojis(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guild_emojis(&gid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuildStickers(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guild_stickers(&gid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSendSticker(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    sticker_id: JString,
    reply_to: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let sid = get_string(&mut env, sticker_id);
    let rep = get_string(&mut env, reply_to);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.send_sticker(&cid, &sid, &rep))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuildAuditLogs(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    limit: jint,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guild_audit_logs(&gid, limit))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuildSoundboardSounds(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guild_soundboard_sounds(&gid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSendSoundboardSound(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    sound_id: JString,
    source_guild_id: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let sid = get_string(&mut env, sound_id);
    let sgid = get_string(&mut env, source_guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.send_soundboard_sound(&cid, &sid, &sgid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeRingDmCall(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.ring_dm_call(&cid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeStopRingingDmCall(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.stop_ringing_dm_call(&cid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeCreateGuildRole(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    name: JString,
    color: jint,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let n = get_string(&mut env, name);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.create_guild_role(&gid, &n, color))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeDeleteGuildRole(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    role_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let rid = get_string(&mut env, role_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.delete_guild_role(&gid, &rid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeAddMemberRole(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    user_id: JString,
    role_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let uid = get_string(&mut env, user_id);
    let rid = get_string(&mut env, role_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.add_member_role(&gid, &uid, &rid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeRemoveMemberRole(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    user_id: JString,
    role_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let uid = get_string(&mut env, user_id);
    let rid = get_string(&mut env, role_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.remove_member_role(&gid, &uid, &rid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetGuildScheduledEvents(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.get_guild_scheduled_events(&gid))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeUpdateThreadState(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    archived: jboolean,
    locked: jboolean,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.update_thread_state(&cid, archived != 0, locked != 0))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeUpdateStageVoiceState(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    channel_id: JString,
    request_to_speak: jni::sys::jboolean,
    suppress_mode: jni::sys::jint,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let cid = get_string(&mut env, channel_id);
    let rts = request_to_speak != 0;
    let suppress = match suppress_mode {
        0 => Some(false),
        1 => Some(true),
        _ => None,
    };
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.update_stage_voice_state(&gid, &cid, rts, suppress))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeAckMessage(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    message_id: JString,
) -> jstring {
    let channel_id = get_string(&mut env, channel_id);
    let message_id = get_string(&mut env, message_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.ack_message(&channel_id, &message_id))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeGetReactionUsers(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    message_id: JString,
    emoji: JString,
) -> jstring {
    let channel_id = get_string(&mut env, channel_id);
    let message_id = get_string(&mut env, message_id);
    let emoji = get_string(&mut env, emoji);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.reaction_users(&channel_id, &message_id, &emoji))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeComponentInteraction(
    mut env: JNIEnv,
    _class: JClass,
    body: JString,
) -> jstring {
    let body = get_string(&mut env, body);
    let res = match (current_http(), serde_json::from_str::<Value>(&body)) {
        (Ok(h), Ok(v)) => runtime()
            .block_on(h.component_interaction(v))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        (Err(e), _) => err_json(e),
        (_, Err(e)) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeSetGuildMuted(
    mut env: JNIEnv,
    _class: JClass,
    guild_id: JString,
    muted: jboolean,
) -> jstring {
    let gid = get_string(&mut env, guild_id);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.set_guild_muted(&gid, muted != 0))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeRunCommand(
    mut env: JNIEnv,
    _class: JClass,
    channel_id: JString,
    command_id: JString,
    args: JString,
) -> jstring {
    let cid = get_string(&mut env, channel_id);
    let id = get_string(&mut env, command_id);
    let args = get_string(&mut env, args);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.run_command(&cid, &id, &args))
            .map(|_| ok_json(Value::Null))
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}

#[no_mangle]
pub extern "system" fn Java_app_rustcord_android_RustCordBridge_nativeJoinApi(
    mut env: JNIEnv,
    _class: JClass,
    method: JString,
    path: JString,
    body: JString,
) -> jstring {
    let method = get_string(&mut env, method);
    let path = get_string(&mut env, path);
    let body = get_string(&mut env, body);
    let res = match current_http() {
        Ok(h) => runtime()
            .block_on(h.join_api(&method, &path, &body))
            .map(ok_json)
            .unwrap_or_else(err_json),
        Err(e) => err_json(e),
    };
    to_jstring(&env, &res)
}
