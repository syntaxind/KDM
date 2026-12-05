# Katalis Download Manager (KDM)

[Bahasa Indonesia](README.md)

An open source download manager for Android. No account, no ads.

> Early development.

## Features

- HTTP/HTTPS downloads with pause, resume and automatic retry
- Up to 8 connections per file when the server allows it (default 4)
- Watch a video while it is still downloading
- All, Active, Completed and Failed tabs, with automatic categories
- Built-in browser that captures download links and direct video files (MP4, WebM, MKV and similar)
- Accepts links from the Share menu, the `katalisdm://` scheme, or Firefox for Android
- Indonesian and English, light and dark themes

## Not available yet

Torrent/magnet, HLS/DASH streams, desktop browser extensions, forwarding login cookies, and iOS. DRM content is not supported. YouTube downloads are blocked in the built-in browser.

## Privacy

KDM includes no ads or analytics libraries. The built-in browser uses Google for its start page and search, and the sites you visit have their own privacy policies.

## Install

Android 7.0 (API 24) or newer. Debug APKs are in the **Actions** tab: open the latest `main` build and download `kdm-debug-apk` (GitHub sign-in required).

## Build

Requires JDK 21 and the Android SDK.

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

The APK is written to `app/build/outputs/apk/debug/`.

## Contributing

Open an issue or a pull request. Include your Android version and steps to reproduce.

Only download content you are allowed to download.

## License

[GNU GPL v3.0](LICENSE). The Plus Jakarta Sans and Space Grotesk fonts use the SIL Open Font License 1.1, see [licenses](licenses).
