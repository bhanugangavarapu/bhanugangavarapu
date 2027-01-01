# HourFlow

A glassmorphic **hourly productivity check-in reminder** app with spoken voice announcements, gentle chimes, inline Quick Reply notifications, voice-to-text check-ins, 6 live themes, visual timeline & weekly analytics, CSV/JSON/Markdown export, and a live Android home screen widget.

## Deliverables

- **`HourFlow.apk`** — Signed, zipaligned, installable Android APK (Android 8.0+ / API 26–35, ~827 KB).
- **`android-app/`** — Zero-dependency pure Android SDK project (rebuilds offline with `./build_apk.sh`).
- **`flutter-app/`** — Cross-platform Flutter reference project (Android & iOS ready) mirroring HourFlow's 6 glassmorphism themes, models, charts, and check-in flow.

## Features

- **Hourly Focus Check-Ins**
  - Short note + category tags (`Deep Work`, `Meeting`, `Break`, `Admin`, `Personal`)
  - **Quick Reply** directly from the Android notification shade (`RemoteInput`)
  - **Voice-to-Text** note capture inside the check-in sheet (`SpeechRecognizer`)
  - One-tap **Done** & configurable **Snooze** (`5`, `10`, `15`, `20` min)
- **Alerts & Sound**
  - 4 bundled gentle chimes (`Crystal Bell`, `Soft Marimba`, `Singing Bowl`, `Gentle Ping`) with live preview
  - Background **Text-to-Speech (TTS)** announcement with customizable `{time}` template
  - Configurable **Silent / Do Not Disturb** behavior (`Adaptive Work Hours`, `Respect Silent / DND`, `Always Announce`)
  - Vibration toggle
- **Smart Scheduling**
  - Custom intervals (`15m`, `30m`, `45m`, `60m`, `90m`, `120m`) + optional top-of-hour alignment
  - Active hours & day-of-week selector (quiet hours skipped automatically)
  - Quick Pause (`1h`, `2h`, rest of today, or off)
  - Exact alarms (`setExactAndAllowWhileIdle`) + automatic restore on reboot
- **6 Glassmorphism Themes** (switch live inside **Studio**)
  - *Aurora Glass*, *Frosted Pearl*, *Obsidian Midnight*, *Sunset Amber*, *Emerald Zen*, *Sakura Mist*
- **Home Screen Widget**
  - Live countdown `Chronometer`, active/paused status pill, today's check-in count, working **Pause 1h / Resume** toggle, and **+ Check In** shortcut
- **Timeline, Insights & Export**
  - Hour-by-hour visual daily timeline with date switcher, category filter, tap-to-backfill, edit, and delete
  - 7-day stacked category bar chart, category donut chart, streak counter, and peak focus hour
  - Shareable **CSV** & **JSON** exports plus copyable **Markdown summary**

## Installing `HourFlow.apk`

1. Transfer `HourFlow.apk` to your Android phone (Android 8.0 or newer).
2. Tap the file and allow **"Install unknown apps"** when prompted.
3. Open **HourFlow**, grant **Notifications** (and **Exact Alarms** / **Microphone** if prompted).
4. Long-press your home screen → **Widgets** → **HourFlow Focus Timer** (or tap **Pin Home Widget** inside **Studio**).

## Rebuilding Locally

### Native Android APK (offline, no Gradle/Maven downloads)
```bash
cd android-app
./build_apk.sh
```

### Cross-platform Flutter Reference App (requires internet for `pub get`)
```bash
cd flutter-app
flutter pub get
flutter run
# or: flutter build apk --release
```
