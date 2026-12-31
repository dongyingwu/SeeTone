# SeeTone

English | [简体中文](README.zh-CN.md)

[![Release](https://img.shields.io/github/v/release/dongyingwu/SeeTone)](https://github.com/dongyingwu/SeeTone/releases)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3E6A8D?logo=android&logoColor=white)](https://github.com/dongyingwu/SeeTone/releases)
[![License: GPL-3.0-or-later](https://img.shields.io/badge/License-GPL--3.0--or--later-blue.svg)](LICENSE)

A minimalist, folder-first Android audio player focused on clean browsing, **gapless playback**, **ALAC & multi-format decoding**, **SMB1/2/3 LAN shares**, and **live Internet Radio** — with no complex playlists.

## Screenshots

> *Note: Rendered UI previews generated from SeeTone's actual theme tokens and layouts.*

| Home (Dark) | Home (Light · 中文) | Folder Track List | Now Playing |
| :---: | :---: | :---: | :---: |
| ![Home Dark](docs/screenshots/home-dark.png) | ![Home Light Chinese](docs/screenshots/home-light.png) | ![Folder List](docs/screenshots/folder-list-dark.png) | ![Now Playing](docs/screenshots/now-playing-dark.png) |

## Features

- **Simple Folder-Based Home (up to 12 slots)**
  - Visual 12-segment slot bar replaces cluttered counters. The **Add Folder** button hides automatically when all 12 slots are filled.
  - Active/playing folder rises to the top slot with an inline **Play / Pause** button separated from the rest by a divider line (remains empty when nothing is playing).
- **Direct Files Only (Subfolders Ignored)**
  - Lists only direct child files inside each folder and sorts naturally (`p2` before `p10`, `第2章` before `第10章`).
- **Two-Step Playback Flow**
  - Tap a folder → **Track List** screen (with compact bottom mini-player bar).
  - Tap a song → focused **Now Playing** screen with gapless playback, timeline seek, **True Fisher-Yates Shuffle**, **Folder Loop / Song Loop / Repeat Off**, **Sleep Timer**, and a distinct **12-bar stepped vertical volume control** synced with hardware volume keys.
- **Per-Folder Position Memory**
  - Remembers the last played track, position, shuffle cycle, and repeat mode per folder. If the remembered file is deleted or missing, memory clears automatically.
- **Multi-Format Audio + Video Soundtrack Playback**
  - Bundles Media3 FFmpeg audio decoder (`org.jellyfin.media3:media3-ffmpeg-decoder`) covering **ALAC, FLAC, MP3, M4A, AAC, OGG, Opus, WAV, AIFF, WMA, APE, WV, AC3, EAC3, DTS**, and more on all devices.
  - Plays **audio track only** for video files (`MP4, MKV, WebM, MOV, M4V, AVI, TS, FLV, WMV`), with video decoding completely disabled.
- **Three Sources**
  - **File Browser (SAF)** — Local device folders as well as cloud providers integrated into Android's system file browser (including Google Drive).
  - **SMB Shared Folders (SMB1 / SMB2 / SMB3)** — Auto-scans local LAN (`NsdManager` mDNS + parallel TCP port 445/139 sweep + NetBIOS/reverse-DNS names), enumerates shares and browses subfolders, remembers per-host credentials & encrypted passwords (Android Keystore AES-256-GCM), and supports legacy **SMB1/CIFS** routers/NAS via `jcifs-ng` fallback.
  - **Internet Radio** — Search live stations via the public [Radio Browser](https://www.radio-browser.info/) API (no API key required) with smart keyword / Chinese bigram fallback (e.g. searching `KQED` or `上海戏曲` → `上海戏剧曲艺广播`), HLS (`.m3u8`) support, ICY now-playing titles, and manual stream URL entry.
- **Background Playback & Smart Lifecycle**
  - **Minimize / screen off** → keeps playing in the background via `MediaSessionService` with media notification & wake lock.
  - **Swipe away from Recents** → saves the current position, stops playback immediately, and clears the notification.
- **Bilingual EN / 中文 & Dark / Light Themes**
  - Live **EN / 中文** toggle and **Dark / Light** theme toggle in the top bar of **every** screen.

## Download / Install Distribution APK

Grab the latest signed release APK from [**GitHub Releases**](https://github.com/dongyingwu/SeeTone/releases) and sideload it on Android 7.0+ (`minSdk 24`):

- `SeeTone-1.0.0.apk` — signed Android release APK (~25.5 MB, includes FFmpeg native audio decoders for `arm64-v8a`, `armeabi-v7a`, `x86`, and `x86_64`)
- `SHA256SUMS.txt` — SHA-256 verification checksum

- **Version:** `1.0.0`
- **Package ID:** `com.seetone.app`

## Build from Source

### Requirements
- JDK 17–21
- Android SDK (`compileSdk 37`, `targetSdk 36`, `minSdk 24`)

### Commands

```bash
# Run unit tests & build debug APK
./gradlew testDebugUnitTest assembleDebug

# Build signed release APK (optional: create keystore.properties in project root)
./gradlew assembleRelease
```

`keystore.properties` (gitignored):

```properties
storeFile=keystore/seetone-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=seetone
keyPassword=YOUR_KEY_PASSWORD
```

## Tech Stack

- **UI:** Kotlin, Jetpack Compose, Material 3
- **Media:** AndroidX Media3 (`ExoPlayer`, `MediaSessionService`, `HLS`), `org.jellyfin.media3:media3-ffmpeg-decoder`
- **SMB:** `com.hierynomus:smbj` + `com.rapid7.client:dcerpc` (SMB2/3 & share listing), `eu.agno3.jcifs:jcifs-ng` (SMB1/CIFS fallback)
- **Security:** Android Keystore AES-256-GCM encrypted credential storage

## License

- **License:** [GNU General Public License v3.0 (GPLv3)](LICENSE) — see [NOTICE](NOTICE).
- **Name & Branding Policy:** Pursuant to **GPLv3 Section 7(e)**, this license does **not** grant trademark or branding rights. Forks and modified distributions must use a different app name, icon/logo, and Android `applicationId` — see [TRADEMARK.md](TRADEMARK.md) and [NOTICE](NOTICE).
- **Third-Party Libraries:** SeeTone bundles `org.jellyfin.media3:media3-ffmpeg-decoder` (FFmpeg-based audio decoder, GPLv3-compatible), `com.hierynomus:smbj`, `com.rapid7.client:dcerpc`, and `eu.agno3.jcifs:jcifs-ng`.
