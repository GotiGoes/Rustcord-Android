# RustCord for Android

A mobile-first Android port of **RustCord**, combining a native **Rust Discord core** (`rust-core/`, compiled via `cargo-ndk` to `librustcord_android.so`) with a **Jetpack Compose Material 3 UI** (`android/`).

> **Warning:** Like desktop RustCord, this is an unofficial client and is not affiliated with or endorsed by Discord. Third-party clients are against Discord's Terms of Service. Use at your own risk.

## Architecture

- **`rust-core/` (Rust `cdylib` + JNI)**
  - Discord REST v9 client over `reqwest` (`rustls-tls-webpki-roots` — bundles Mozilla root CA certs for Android with zero OpenSSL/BoringSSL NDK build headaches) with automatic `429` rate-limit backoff.
  - Resumable Discord Gateway v9 WebSocket (`tokio-tungstenite` + `flate2` `zlib-stream` decompression, heartbeating, `RESUME`, and exponential backoff).
  - Client identity headers (`X-Super-Properties`, `X-Discord-Locale`, `X-Discord-Timezone`) adapted from desktop RustCord's `crates/discord`.
  - Clean JSON-over-JNI bridge (`Java_app_rustcord_android_RustCordBridge_*`).
- **`android/` (Kotlin + Jetpack Compose)**
  - Two-pane mobile Discord navigation drawer (Server Rail + Channel/DM List + User Status Bar).
  - Real-time message feed with grouped messages, replies, inline image attachments with full-screen lightbox, rich embeds, reactions, pinned messages, typing indicators, message editing/deletion, and file uploads.
  - Secure token persistence via `EncryptedSharedPreferences`.
  - RustCord launcher icons generated from `apps/rustcord/assets/icon-256.png`.

## Building the APK via GitHub Actions (Recommended)

1. Create a new GitHub repository and upload the contents of this folder to `main`.
2. Open the **Actions** tab on GitHub — **Build RustCord Android APK** runs automatically on every push to `main` (or click **Run workflow** manually).
3. When the job completes, download **`RustCord-Android-debug-apk`** from the workflow run's **Artifacts** section and install `app-debug.apk` on your Android device (ARM64 `arm64-v8a` and ARMv7 `armeabi-v7a` are both bundled).

## Local Build

```bash
# 1. Install targets and cargo-ndk
rustup target add aarch64-linux-android armv7-linux-androideabi
cargo install cargo-ndk --locked

# 2. Compile Rust JNI libraries into android/app/src/main/jniLibs/
cd rust-core
cargo ndk -t arm64-v8a -t armeabi-v7a -o ../android/app/src/main/jniLibs build --release

# 3. Build the Android APK
cd ../android
gradle assembleDebug
```
