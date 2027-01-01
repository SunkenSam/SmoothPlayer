# ▶ Glide

**A modern Android video & Google Drive media player powered by MPV — built in Jetpack Compose with rimless frosted glassmorphism and buttery-smooth playback.**

Glide *(formerly Smooth Player)* pairs [libmpv](https://mpv.io) with a translucent, rimless frosted-glass interface. Unlike libVLC-based players where speed changes stutter or desync audio, MPV handles 0.25×–4.0× speed changes, 4K HDR local playback, and Google Drive streaming smoothly with full codec support.

> Personal open-source project. Not affiliated with VLC / VideoLAN or with the MPV project.

## ✨ What's New in v3.6.0 — Glide Rebrand & Frosted Glass

- **Rebranded to Glide** — new **Liquid Glass Prism** adaptive vector launcher icon and matching in-app mark, while keeping the same Android package ID and signing key so existing Smooth Player installs update cleanly in place.
- **Rimless Frosted Glassmorphism** — real hardware-accelerated backdrop blur (`RenderEffect` on Android 12+ via Haze, with clean translucent fallback on Android 8–11) across cards, rails, floating pills, overlays, and Drive screens, with zero harsh white border rims.
- **Controllable Blur & Tint** — live **Blur (`0–40 dp`)** and **Tint (`4–78%`)** sliders in **Settings → Appearance**, plus **Clear**, **Frosted**, and **Solid** presets and the new **Prism** default ambient theme.
- **Drive Glass Background Fix** — Google Drive screens now sit transparently over the live ambient glow canvas with full frosted blur.

## ✨ Core Features

- **4K / HDR Hardware Playback** — fast MediaCodec hardware pipeline (`mediacodec,mediacodec-copy`), instant local continue-watching resume, smooth speed changes (`0.25×–4.0×`), and low-overhead overlay polling.
- **Google Drive Library & TMDB Matching** — sign in with your own Drive OAuth setup, pick folders recursively, auto-match movies & series via TMDB, stream directly with 401 refresh, or download for offline playback with a dynamic downloaded-episode flyout.
- **Smart Multi-Select** — batch queue, remove from recents/continue watching, or delete across Home, Videos, Recent, and library views.
- **Full-Featured Player Drawer & Gestures** — horizontal swipe-to-seek, vertical brightness/volume, hold-to-boost speed, pinch zoom, audio/subtitle delay & styling, external subtitles, chapters, A-B repeat, sleep timer, frame step, screenshots, and Picture-in-Picture.
- **Dual Interface Styles** — switch anytime between **Glass** (19 ambient themes + independent accent + live Blur/Tint sliders) and **Material You** (dynamic wallpaper, curated, or custom seed palettes).

## 📱 Install

1. Download `Glide.apk` from the [latest release](../../releases/latest).
2. Open it on your Android phone or tablet (allow "install unknown apps" if asked).
3. Requires **Android 8.0+ (API 26)**, `arm64-v8a` or `armeabi-v7a`.

Signed with the same key and package ID (`com.sunkensam.smoothplayer`) as previous Smooth Player releases, so updates install cleanly in place without uninstalling.

## 🕹 Controls & Gestures

| Action | How |
|---|---|
| Show / hide controls | Single tap |
| Play / pause, skip | Centre buttons, or double-tap left/right half (cumulative ripple) |
| Horizontal seek | Swipe left↔right anywhere (outside screen edges); configurable sensitivity |
| Brightness / volume | Vertical swipe on left / right half |
| Boost speed | Touch-and-hold on the video; release to restore |
| Zoom | Pinch |
| Quick drawer pages | CC → Subtitles, Speaker → Audio, Speed value → Speed, `⋮` → Full menu |
| Close drawer / sheet | Back (one page at a time), swipe right (landscape) or swipe down (portrait), tap scrim, or `✕` |

## 🛠 Build from source

Requirements: JDK 17, Android SDK (**platform 35, build-tools 35.0.0**).

```bash
git clone https://github.com/SunkenSam/SmoothPlayer.git
cd SmoothPlayer
./gradlew assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

The MPV engine comes from `dev.jdtech.mpv:libmpv:0.5.1` on Maven Central. No NDK build is needed.

## ⚖️ Licence & Credits

- **Glide** is licensed under the **GNU GPL v3.0** — see [LICENSE](LICENSE).
- Engine: [MPV](https://mpv.io) via [libmpv-android](https://github.com/jarnedemeulemeester/libmpv-android), FFmpeg, libplacebo.
- Not affiliated with VLC / VideoLAN or MPV.
