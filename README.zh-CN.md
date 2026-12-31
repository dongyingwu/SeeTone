# SeeTone

[English](README.md) | 简体中文

[![Release](https://img.shields.io/github/v/release/dongyingwu/SeeTone)](https://github.com/dongyingwu/SeeTone/releases)
[![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3E6A8D?logo=android&logoColor=white)](https://github.com/dongyingwu/SeeTone/releases)
[![License: GPL-3.0-or-later](https://img.shields.io/badge/License-GPL--3.0--or--later-blue.svg)](LICENSE)

一款极简、以**文件夹为核心**的 Android 音频播放器，主打干净直观的浏览体验、**无缝播放（Gapless）**、**ALAC 等全格式解码**、**SMB1/2/3 局域网共享**与**网络直播电台**，没有繁琐的歌单系统。

## 界面预览

> *说明：以下为根据 SeeTone 实际主题配色与布局生成的界面预览图。*

| 主页（深色） | 主页（浅色 · 中文） | 文件夹直属列表 | 单曲播放界面 |
| :---: | :---: | :---: | :---: |
| ![主页深色](docs/screenshots/home-dark.png) | ![主页浅色中文](docs/screenshots/home-light.png) | ![文件夹列表](docs/screenshots/folder-list-dark.png) | ![播放界面](docs/screenshots/now-playing-dark.png) |

## 核心功能

- **极简文件夹主页（最多 12 个槽位）**
  - 顶部采用 12 段式进度槽直观显示已添加数量，无需多余文字；12 个槽位填满后自动隐藏 **添加文件夹** 按钮。
  - 当前播放的文件夹自动置顶并附带 **播放 / 暂停** 按钮，下方留白并以分割线与其余文件夹隔开；无播放任务时该区域保持空白。
- **仅扫描直属文件（自动忽略子文件夹）**
  - 每个文件夹只读取直属媒体文件，支持自然文件名排序（`p2` 排在 `p10` 前面，`第2章` 排在 `第10章` 前面）。
- **两级播放界面**
  - 点击文件夹 → 进入 **直属文件列表界面**（底部附紧凑迷你控制条）。
  - 点击曲目 → 进入专注的 **单曲播放界面**，支持无缝播放、进度拖动、**真随机播放（Fisher-Yates）**、**列表循环 / 单曲循环 / 不循环**、**定时停止**，以及与进度条明显区分的 **12 格竖条式音量控制面板**（与手机实体音量键实时同步）。
- **按文件夹记住播放位置**
  - 独立记录每个文件夹上次播放的曲目、时间位置、随机序列与循环模式；如果上次播放的文件已不存在，记忆自动清除。
- **多格式音频 + 视频仅播音轨**
  - 内置 `org.jellyfin.media3:media3-ffmpeg-decoder`（FFmpeg 音频解码扩展），确保所有机型稳定解码 **ALAC、FLAC、MP3、M4A、AAC、OGG、Opus、WAV、AIFF、WMA、APE、WV、AC3、EAC3、DTS** 等格式。
  - 遇到视频文件（`MP4、MKV、WebM、MOV、M4V、AVI、TS、FLV、WMV`）时仅解码播放音轨，不启用视频渲染。
- **三大来源**
  - **文件浏览器（SAF）**：通过系统文件浏览器选择本机或已接入的云盘文件夹（含 Google Drive）。
  - **SMB 共享文件夹（SMB1 / SMB2 / SMB3）**：自动扫描局域网可用服务器（`NsdManager` mDNS + 局域网 TCP 445/139 并发探测 + NetBIOS / 反向 DNS 主机名解析），自动枚举共享并浏览子目录；使用 Android Keystore AES-256-GCM 加密保存主机密码与上次选择，并内置 `jcifs-ng` 自动回退支持老路由器 / 老 NAS 的 **SMB1/CIFS** 共享。
  - **网络电台**：接入公共 [Radio Browser](https://www.radio-browser.info/) 电台目录（无需 API 密钥），支持中英文智能分词回退搜索（例如搜索 `KQED`，或搜索 `上海戏曲` 自动置顶 `上海戏剧曲艺广播`），支持 `.m3u8` HLS 直播流、ICY 实时曲目信息与手动添加流地址。
- **后台播放与划掉即停**
  - **最小化 / 切到后台 / 熄屏**：通过前台 `MediaSessionService` 继续稳定播放，带通知栏与锁屏控制。
  - **从最近任务划掉应用**：立即保存当前播放位置、停止播放并清除通知。
- **中英双语 & 深浅主题**
  - **主页、文件列表、播放界面** 均提供一键 **EN / 中文** 语言切换与 **深色 / 浅色** 主题切换。

## 下载与安装分发版 APK

前往 [**GitHub Releases**](https://github.com/dongyingwu/SeeTone/releases) 下载最新签名分发版 APK，支持 Android 7.0+（`minSdk 24`）直接安装：

- `SeeTone-1.0.0.apk` — 签名分发版 APK（约 25.5 MB，内置 `arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64` 四架构 FFmpeg 音频解码库）
- `SHA256SUMS.txt` — SHA-256 校验值

- **版本号：** `1.0.0`
- **包名：** `com.seetone.app`

## 从源码构建

### 环境要求
- JDK 17–21
- Android SDK（`compileSdk 37`，`targetSdk 36`，`minSdk 24`）

### 常用命令

```bash
# 运行单元测试并构建调试版 APK
./gradlew testDebugUnitTest assembleDebug

# 构建签名分发版 APK（需在项目根目录配置 keystore.properties）
./gradlew assembleRelease
```

`keystore.properties` 示例（已加入 `.gitignore`，不会提交到 Git）：

```properties
storeFile=keystore/seetone-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=seetone
keyPassword=YOUR_KEY_PASSWORD
```

## 技术栈

- **界面**：Kotlin、Jetpack Compose、Material 3
- **音频播放**：AndroidX Media3（`ExoPlayer`、`MediaSessionService`、`HLS`）、`org.jellyfin.media3:media3-ffmpeg-decoder`
- **SMB 协议**：`com.hierynomus:smbj` + `com.rapid7.client:dcerpc`（SMB2/3 与共享列表）、`eu.agno3.jcifs:jcifs-ng`（SMB1/CIFS 回退）
- **凭据安全**：Android Keystore AES-256-GCM 加密存储

## 开源许可

- **许可证：** [GNU General Public License v3.0 (GPLv3)](LICENSE) — 详见 [NOTICE](NOTICE)。
- **名称与品牌政策：** 依据 **GPLv3 第 7(e) 条**，本许可**不**授予商标或品牌使用权。任何修改版本、分支或再分发构建必须使用不同的应用名称、图标/Logo 以及 Android `applicationId`（详见 [TRADEMARK.md](TRADEMARK.md) 与 [NOTICE](NOTICE)）。
- **第三方组件：** SeeTone 集成了 `org.jellyfin.media3:media3-ffmpeg-decoder`（基于 FFmpeg 的音频解码器）、`com.hierynomus:smbj`、`com.rapid7.client:dcerpc` 与 `eu.agno3.jcifs:jcifs-ng`。
