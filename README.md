# ▶ Smooth Player

**A VLC-style Android video player with the MPV engine — rebuilt in Jetpack Compose (v2.0.0) for smooth playback-speed changes.**

Smooth Player recreates a clean, modern video player experience on top of [libmpv](https://mpv.io) instead of libVLC. Why? In VLC, changing playback speed often freezes the video, lets the audio run ahead, and only re-syncs a few seconds later. MPV changes speed cleanly, so 1.25x / 1.5x / 2x actually feels smooth — while keeping almost all of VLC's codec support.

> Personal open-source project. Not affiliated with VLC / VideoLAN or with the MPV project.

## ✨ What's New in v2.2.0

- **Google Drive library** — sign in via your own folio-auth site (Client ID + sealed client, connection-code fallback), pick folders with the multi-select picker, recursive scan/index with dedupe.
- **TMDB matching** — your own TMDB read token (write-only, stored encrypted), auto-match shows/movies, manual re-match sheet, explicit no-match, season-offset for absolute-numbered anime. Only titles in your selected folders are ever looked up.
- **Drive home** — hero + Continue Watching + poster grid with search/sort/branch filter; series/movie detail pages with episode stills, missing-episode greying, Extras, split parts.
- **Streaming + downloads** — play Drive files directly (Authorization header, 401 refresh/reload at position, sibling queue, subtitle sidecars), or download original quality with Wi-Fi-only toggle, range-resume, free-space + checksum checks. Unified `drive:fileId` history with local playback.

## ✨ What's New in v2.0.0

- **Jetpack Compose Redesign** matching all three concepts with custom vector icons, centralized `#0D131B / #15171A / #1A2029 / #FF6A13` design tokens, and zero stock system dialogs or popups.
- **Redesigned Home** — single-row header over a full-width scrolling hero with high-res frame extraction, left/bottom gradients, thin progress bar + time left, Watch Later `+` button, glass Up Next card on tablets, 16:9 edge-to-edge library cards with working `⋯` / long-press bottom sheet, synced top pill tabs + floating bottom nav, expandable search, new-files bell badge, and in-app Settings.
- **Redesigned Player Overlay** — two-line clean title + original filename, custom bracketed double-triangle transport controls, full-width 4dp seek bar with orange-ring thumb, times below, chapter marks, buffering spinner, playback error banner, and permanent speed pill.
- **Responsive Drawer / Bottom Sheet** — right-side drawer in landscape (swipe right to close) and bottom sheet in portrait (swipe down to close), sliding in over 250ms with fading scrim, scrollable body, fixed seekable `NOW PLAYING` footer, grouped headings (**Playback**, **Audio and subtitles**, **Screen**), and live in-drawer sub-pages with back navigation:
  - **Speed** — chips (`0.75x`, `1x`, `1.25x`, `1.5x`, `2x`), fine slider (`0.25x–4.00x`), hold-to-boost selector, Reset button, remember per video/folder.
  - **Audio** — human-readable language labels with tick, audio delay slider + Reset, volume boost up to 200%, remember per video/folder.
  - **Subtitles** — human-readable tracks + Off, external file picker (`.srt/.ass/.ssa/.vtt`), subtitle delay + Reset, subtitle style page (size, vertical position, color, ASS styling toggle) + Reset, remember per video/folder.
  - **Up next** — switch between other files in the folder without leaving the player.
  - **File info** — resolution, FPS, HDR, video/audio codecs, hardware/software decoder, container, size, bitrate, cache, and dropped frames.
  - **Sleep timer**, **Aspect ratio** (updates live), **Chapters**, **A-B repeat**, **Frame step**, **Screenshot**, **PiP**.
- **Horizontal Swipe-to-Seek** — drag left→right forward / right→left back, adjustable full-width sensitivity (default `90s`), live centre preview (`42:18 (+0:35)`), throttled preview seek while dragging + exact seek on release, axis-locked, edge-guarded for Android back gesture, disabled when locked / boosting / two fingers / drawer open.
- **Direct Open** — CC opens Subtitles, Speaker opens Audio, tapping the speed value opens Speed.
- **Reliability & Security** — timestamped JSON history store with one-time v1 migration, fixed surface detach/attach resume bug, rounded speed stepping, AudioFocus, MediaSessionCompat, background audio foreground service, MediaStore `ContentObserver`, bundled `cacert.pem` with `tls-verify=yes`, bundled `NotoSans-Regular.ttf` in `assets/fonts/`, and CI builds `assembleRelease`.

## 📱 Install

1. Download `SmoothPlayer.apk` from the [latest release](../../releases/latest).
2. Open it on your Android phone or tablet (allow "install unknown apps" if asked).
3. Requires **Android 8.0+ (API 26)**, `arm64-v8a` or `armeabi-v7a`.

Signed with the same key as v1.3.1 so updates install cleanly over v1.3.1.

> **Security note (S2):** The repo currently keeps the personal update-continuity keystore (`keystore.b64`) so CI continues building compatible updates automatically. For a hardened release pipeline, generate a private keystore, add it as GitHub Actions secrets (`KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), remove `keystore.b64`, and do one uninstall/reinstall.

To stream from Google Drive: open **File Manager+ → Cloud → Google Drive**, tap a video, choose **Open with → Smooth Player**.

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

- **Smooth Player** is licensed under the **GNU GPL v3.0** — see [LICENSE](LICENSE).
- Engine: [MPV](https://mpv.io) via [libmpv-android](https://github.com/jarnedemeulemeester/libmpv-android), FFmpeg, libplacebo.
- Not affiliated with VLC / VideoLAN or MPV.
