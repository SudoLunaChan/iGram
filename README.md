# iGram — Telegram iOS chat experience, ported to native Android

A native Android (Kotlin, platform Views + Canvas) implementation of the Telegram iOS
**chat screen**, built from constants and algorithms extracted from the upstream
`TelegramMessage/Telegram-iOS` source (commit `4334a025cfdfcbf10ed5d98d5f07914797e7c19f`).
See [SPEC.md](SPEC.md) for the full constant/behavior spec with per-value provenance.

## Build

**GitHub Actions (automatic):** every push builds `app-debug.apk` and uploads it as a
workflow artifact (`igram-debug-apk`). Open the repo's **Actions** tab → latest run →
download the artifact.

**Locally / Android Studio:**
1. Open this folder in Android Studio (JDK 17, AGP 8.7.3, Gradle 8.9, SDK 35).
2. Run `app` on a device/emulator (minSdk 26).

Zero library dependencies — the chat screen is a custom `View` drawn on Canvas.

## What's ported (from iOS source)

- **Bubble geometry** (`BubbleImages.kt`): literal port of `messageBubbleImage` — offscreen form/outline bitmaps with the same PorterDuff (.copy/SrcIn) operations, nine-slice drawn —
  body path, tail lens minus notch ellipse, 0.583pt outline, 16/8 merge radii (single/first/middle/last).
- **Scroll physics** (`Physics.kt`): 1:1 port of `CoreListDemo/ScrollPhysics` —
  RubberBand (c=0.55), exponential Deceleration (0.998/ms) with 0.99/ms edge spring,
  ReleaseDecision with streak multiplier. Time-based, refresh-rate independent.
- **Layout** (`Theme.kt`, `ChatListView`): insets, 600s merge rule, trailing timestamp
  (inline on last line or dropped line), reactions footer, quote block, media/voice bubbles.
- **Gestures:** drag/fling/rubber-band, double-tap ❤️ with burst animation, long-press
  context menu (reaction strip + Reply/Copy/Pin/Delete), swipe-to-reply.
- **Curves** (`Curves.kt`): bezier(0.23,1,0.32,1) system spring etc.

## Known stubs / differences (honest list)

- Voice messages animate playback progress but play **no audio**.
- Attach / Emoji / Search / Back / More buttons show a Toast (not implemented).
- Wallpaper: exact 4-color gradient; the doodle pattern is a hand-built stand-in
  (the real asset is server-side, not in the iOS repo).
- Font: SF Pro is unavailable → platform sans (medium weight). Line-break edge cases may differ.
- Popup/nav glass uses translucency + elevation, not true backdrop blur.
- Reaction glyphs use Android's Noto Color Emoji, not Apple's.

## License warning

The upstream `Telegram-iOS` repository has **no LICENSE file**, and some bundled assets
(icon PNGs in `res/drawable-nodpi`) come from it. Do not publish this app publicly until
rights are clarified or those assets are replaced with originals. This project is not
affiliated with Telegram; use your own `api_id` for any real API work.
