# OpenFy

A fast, local-first Android music player with a Rust audio indexing engine, Material 3 dark UI, and AndroidX Media3 background playback.

## Features

- **Rust Core Engine (`openfy-core`)**:
  - Fast local audio scanning (`FLAC`, `M4A`, `MP3`, `OGG`, `WAV`) via `lofty`.
  - Metadata, ISRC, codec, bitrate (`kbps`), sample rate extraction, and `blake3`-hashed cover art caching.
  - Local SQLite library (`rusqlite`) with instant search, favorites, and playlist management.
  - Offline CSV & JSON playlist importer (including Spotify privacy export structures) with ISRC-first and normalized title/artist/duration matching.
- **Android App (`android/`)**:
  - Native **Kotlin + Jetpack Compose (Material 3)** dark interface.
  - **AndroidX Media3 (`ExoPlayer` + `MediaSessionService`)** background playback with lock-screen, notification, and Bluetooth/headset controls.
  - **Home, Search & Library** tabs with Recently Played & Most Played history.
  - **Now Playing** screen with dynamic cover-tinted dark gradient, interactive seek bar, shuffle, repeat modes, and audio quality badges.
  - **Interactive Queue** & track options menu (play now, play next, add to queue, favorite, track details) + mini-player swipe gestures.
  - **In-App Updater**: checks GitHub Releases, verifies APK SHA-256 checksums via `update-manifest.json`, and installs updates safely after user confirmation.
- **Automated Releases**: GitHub Actions runs Rust checks (`check`, `clippy`, `test`), cross-compiles ARM64 Rust FFI bindings, and publishes `OpenFy.apk` on each push.

## Download & Install (Android)

1. Open the [**Releases**](https://github.com/viralu2/OpenFy/releases/latest) page on your Android phone (`arm64-v8a`).
2. Download and install **`OpenFy.apk`**.
3. Grant media audio access and scan your local music folder.

## Architecture

~~~text
OpenFy/
├── crates/
│   ├── core/       # SQLite library, lofty tag scanner, cover cache, playlist matching
│   ├── cli/        # openfy-cli (scan, search, match, import-playlist)
│   └── ffi/        # UniFFI 0.33 bindings for Kotlin/Android
├── android/        # Kotlin + Jetpack Compose + Media3 Android app
├── docs/           # Architecture & roadmap notes (Obsidian-compatible)
└── examples/       # Sample CSV/JSON playlist files
~~~

## Build from Source

### Prerequisites
- Rust stable (`rustup target add aarch64-linux-android`) & `cargo-ndk`
- Android Studio / Android SDK + NDK + JDK 17
- Gradle `8.14.5` (used by CI; Android Studio syncs automatically)

### 1. Run Rust checks & CLI
~~~bash
cargo check --all-targets
cargo test
cargo clippy --all-targets
~~~

### 2. Build Rust FFI for Android (Windows)
~~~powershell
powershell -ExecutionPolicy Bypass -File .\android\build-rust.ps1
~~~

### 3. Build Android APK
Open `android/` in Android Studio or run:
~~~bash
cd android
gradle :app:assembleDebug
~~~

## Disclaimer

OpenFy is strictly an offline/local audio player and library organizer. It does not bypass DRM or download copyrighted audio from third-party streaming services.
