# ▶ Smooth Player

**A VLC-style Android video player with the MPV engine — built for smooth playback-speed changes.**

Smooth Player recreates the familiar VLC for Android player experience (layout, controls and
gestures) on top of [libmpv](https://mpv.io) instead of libVLC. Why? In VLC, changing playback
speed often freezes the video, lets the audio run ahead, and only re-syncs a few seconds later.
MPV changes speed cleanly, so 1.25x / 1.5x / 2x actually feels smooth — while keeping almost all
of VLC's codec support.

> Personal open-source project. Not affiliated with VLC / VideoLAN or with the MPV project.

## ✨ Features

- **VLC-like player UI** — top bar (back, title, lock, menu), centre skip/play/pause,
  bottom seek bar with elapsed/total time, rotate, aspect ratio, subtitle & audio-track pickers.
- **Smooth speed change** — MPV engine, no freeze-then-catch-up when you change speed.
- **Permanent speed controller** — the `−  1.00x  +` control is always visible whenever the
  player controls are shown (in VLC it only appears after you've changed speed). Tap the speed
  label for presets from 0.25x to 3x.
- **Touch-and-hold to boost** — press and hold on the video to jump to your chosen custom
  speed (default 2.00x, configurable in the speed menu); release to return to your previous speed.
- **Gestures** — single tap show/hide controls, double-tap left/right to seek ∓10s,
  swipe left side for brightness, right side for volume, pinch to zoom.
- **Lock controls** — lock button hides everything except a small unlock button.
- **Aspect ratio** — Fit / Fill (crop) / Stretch / 16:9 / 4:3.
- **Audio & subtitle track picker** — embedded tracks with language/codec labels, subtitles can be turned off.
  Subtitle rendering bundles Noto Sans (extracted at runtime with a fontconfig config,
  `blend-subtitles`, forced ASS style override, boolean `sub-visibility`, verified `sid`),
  so text subtitles actually draw (v1.3.0 deep fix; v1.2.0 system-font attempt was insufficient).
- **Resume playback** — remembers where you stopped, per file/stream.
- **Open with / streaming from other apps** — Smooth Player registers for `video/*`, `audio/*`
  and http/https/content/file streams, so it appears in other apps' "Open with" list.
  In **File Manager+**, open a Google Drive video with *Open with → Smooth Player* and it
  streams without downloading first. Stream headers passed by the sending app are honoured.
- **VLC-like library** — home screen scans your phone's media (MediaStore) into
  **Videos / Audio / Folders** tabs with thumbnails, search, sort by name / date / size /
  duration, rescan button, folder grouping, and long-press Play / Details. Recent items,
  Open file and Open stream URL stay in the menu / Recent tab.
- **Concept-faithful tablet UI (v1.3.0)** — Home concept 4: glassy Continue Watching hero
  with thumbnail backdrop, Resume pill and progress, Up Next card, pill tabs/search, bottom
  nav, tight library cards (thumbnail, duration badge, title, size/folder) in a 4-column
  Tab S9 FE+ grid. Player concept 1: gradient bars, white circular centre play, orange seek
  with buffered bar, permanent speed pill, refined (slightly enlarged) flat icons.
  Menu concept 2: side drawer with header, now-playing card, grouped rows with values,
  lock switch and progress footer.

## 🎞 Codec & format support

Powered by MPV + FFmpeg, so nearly everything VLC plays, Smooth Player plays:

| | Supported |
|---|---|
| Containers | MKV, WebM, MP4, MOV, AVI, TS/M2TS, MPG, OGG/OGV, FLV, ASF/WMV |
| Video | H.264, HEVC/H.265, VP8, VP9, AV1, MPEG-2/4, Xvid/DivX, VC-1, Theora, ProRes |
| Audio | AAC, MP3, FLAC, Opus, Vorbis, AC-3, E-AC-3, **DTS, DTS-HD MA, DTS:X (base)**, **TrueHD / Atmos (base)**, PCM, ALAC, AMR |
| Subtitles | SRT, ASS/SSA, VTT, PGS, VobSub (embedded; external sidecars auto-loaded next to local files) |

Known gaps vs VLC: RealMedia (RM/RMVB), Indeo/Cinepak and other museum-piece codecs,
Blu-ray/DVD menus, and WMA depends on the FFmpeg build inside the libmpv AAR.
DTS-HD MA / TrueHD are software-decoded and downmixed on mobile (no receiver bitstream
passthrough) — same as VLC on Android.

## 📱 Install

1. Download `SmoothPlayer.apk` from the [latest release](../../releases/latest).
2. Open it on your Android phone (allow "install unknown apps" for your browser/file manager if asked).
3. Requires **Android 8.0+ (API 26)**, arm64-v8a or armeabi-v7a.

> **Updating from v1.3.0 or earlier:** uninstall the old app once, then install
> v1.3.1. Earlier builds were signed with a per-build CI debug key, so Android
> blocks installing over them ("App not installed"). From v1.3.1 onward every
> build uses the same dedicated signing key (`keystore.b64` in the repo root,
> decoded by Gradle; password `smoothplayer`, intentionally public for this
> personal open-source app), so future updates install over the previous
> version normally.

To stream from Google Drive: open **File Manager+ → Cloud → Google Drive**, tap a video,
choose **Open with → Smooth Player**.

## 🕹 Controls & gestures

| Action | How |
|---|---|
| Show/hide controls | Single tap |
| Play/pause, skip ±10s | Centre buttons, or double-tap left/right half |
| Seek | Drag the seek bar |
| Change speed | `−` / `+` next to the speed label (always visible with controls), or tap the label for presets |
| Boost speed | Touch-and-hold on the video; release to restore |
| Brightness / volume | Vertical swipe on left / right half |
| Zoom | Pinch |
| Aspect, tracks, rotate, lock | Bottom bar icons / top-right menu |

## 📸 Screenshots

_Screenshots coming soon — see `docs/screenshots/`._

<!-- Add screenshots here, e.g. ![Player](docs/screenshots/player.png) -->

## 🛠 Build from source

Requirements: JDK 17, Android SDK (platform 34, build-tools 34).

```bash
git clone https://github.com/SunkenSam/SmoothPlayer.git
cd SmoothPlayer
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

The MPV engine comes from the prebuilt libmpv AAR on Maven Central
(`dev.jdtech.mpv:libmpv:0.5.1`, upstream
[jarnedemeulemeester/libmpv-android](https://github.com/jarnedemeulemeester/libmpv-android)) —
mpv + FFmpeg + libplacebo. No NDK/native build is needed. CI (`.github/workflows/build.yml`)
builds the APK on every push and publishes it to GitHub Releases on version tags.

Note: the AAR ships no CA bundle, so the app sets MPV's `tls-verify=no` to let https streams
play. Streams from file managers are usually local http proxies, unaffected either way.

## ⚖️ Licence & credits

- **Smooth Player** is licensed under the **GNU GPL v3.0** — see [LICENSE](LICENSE).
- Engine: [MPV](https://mpv.io) (LGPLv2.1+, some builds GPL) via
  [libmpv-android](https://github.com/jarnedemeulemeester/libmpv-android) (AAR effectively GPL-3.0-or-later
  because it links FFmpeg and other GPL components; corresponding source is published with each
  libmpv release). This repository's public source satisfies the copyleft terms for this app.
- [FFmpeg](https://ffmpeg.org) (LGPL/GPL depending on build options), libplacebo.
- Player UI inspired by VLC for Android; no VLC code or artwork is used, and "VLC" is a
  trademark of VideoLAN.

## 🗺 Roadmap / known limitations

- No built-in Google Drive browsing yet — stream via File Manager+ "Open with" for now.
- No playlist/queue, PiP button, Chromecast, or equalizer yet.
- Library view is minimal (open file / URL / recents) in v1.
