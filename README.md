# Photos — Kotlin + Rust

Offline-first Android photo gallery. UI and Android platform integration use native Kotlin and Jetpack Compose. CPU-intensive image decoding and thumbnail resizing run in Rust through JNI.

## Features
- Three-column local photo grid and device albums.
- Newest-first order: capture timestamp, fallback media-added timestamp, then media ID.
- Full-screen viewer with pinch-to-zoom.
- Rust-based image decoding and thumbnail resizing.
- Android 14+ selected-photo access.
- Offline privacy: no Internet permission, upload, analytics, or tracking.
- ARM64 release APK from GitHub Actions.

## Architecture
- Kotlin: lifecycle, permissions, MediaStore, albums, UI and viewer.
- Rust/JNI: CPU-heavy image decoding and resizing in native/src/lib.rs.
- MediaStore: local photo and album source of truth.

MediaStore and permission operations remain Kotlin because they are Android framework APIs; image processing runs in Rust.

## Build
Install JDK 17+, Android SDK/build tools, Android NDK, Rust, and cargo-ndk. Configure ANDROID_HOME and ANDROID_NDK_HOME, then run `cargo install cargo-ndk --locked` and `gradle assembleRelease`. Gradle's preBuild task compiles Rust automatically.

APK: `app/build/outputs/apk/release/app-release.apk`.

## CI
GitHub Actions installs Java, Android SDK/NDK, Rust and cargo-ndk; it runs unit tests, lint and release build, then verifies the ARM64 JNI library is packaged.

## Privacy
Photos are read from the device media library only. No network permission is requested and photos are never uploaded.
