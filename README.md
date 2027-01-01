# HourFlow v2.0.0

A glassmorphic **spoken time & custom-message reminder** app for Android. No check-ins, no clutter — pick your frequency, type what you want HourFlow to say (with `{time}`, `{hour}`, and `{day}` tokens), and it speaks the time & your message right on schedule with a gentle chime.

## Direct Download
- **Latest APK (`v2.0.0`, 851 KB):** [HourFlow-v2.0.0.apk](https://raw.githubusercontent.com/bhanugangavarapu/bhanugangavarapu/hourflow-v1/releases/HourFlow-v2.0.0.apk)
- **Release page:** [HourFlow v2.0.0 Release](https://github.com/bhanugangavarapu/bhanugangavarapu/releases/tag/v2.0.0)

## Features
- **Custom Spoken Message** (right at the top of **Settings**)
  - Type any reminder text — insert `{time}`, `{hour}`, or `{day}` tokens, or leave tokens out and HourFlow automatically announces `"It is <time>. <your text>"`
  - Quick presets (*Time only*, *Drink water*, *Quick stretch*, *Stay focused*)
  - Live preview of the exact spoken sentence + **▶ Hear Preview** button
  - Voice **Speed** (`0.8×`, `Normal`, `1.1×`, `1.3×`) and **Pitch** (`Deep`, `Natural`, `Bright`)
- **Flexible Frequency & Active Hours**
  - Presets (`15m`, `30m`, `45m`, `60m`, `90m`, `120m`) + **Custom** interval (`5–720` minutes)
  - Optional top-of-hour alignment, Start Time & Quiet Hours Start, Active Days (`M–S`), Snooze (`5–20m`), and Quick Pause (`1h`, `2h`, rest of today, or off)
  - Exact alarms (`setExactAndAllowWhileIdle`) + automatic restore on reboot
- **Sound, Chimes & Silent Mode**
  - 4 bundled gentle chimes (*Crystal Bell*, *Soft Marimba*, *Singing Bowl*, *Gentle Ping*) with tap-to-preview
  - Spoken Voice (TTS) toggle + Vibration toggle
  - Silent / DND policy (*Adaptive Work Hours*, *Respect Silent / DND*, *Always Announce*)
- **Clean Notifications** (`Repeat`, `Snooze`, `Dismiss`) & **Home Screen Widget** (live countdown, `Pause 1h / Resume`, and **`▶ Speak`**)
- **6 Live Glassmorphism Themes** (*Aurora Glass*, *Frosted Pearl*, *Obsidian*, *Sunset Amber*, *Emerald Zen*, *Sakura Mist*)

## Deliverables
- **`android-app/`** — Zero-dependency pure Android SDK project (Android 7.0–16 / API 24–35), rebuilds offline with `./build_apk.sh`.
- **`flutter-app/`** — Cross-platform Flutter reference project (Android & iOS ready) matching HourFlow's 6 themes and spoken reminder flow.

## Rebuilding Locally
```bash
# Native Android APK (offline)
cd android-app && ./build_apk.sh

# Flutter reference app (requires internet for pub get)
cd flutter-app && flutter pub get && flutter run
```
