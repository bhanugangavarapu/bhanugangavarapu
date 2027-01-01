# HourFlow v4.1.0 — Liquid Glass & Personal Voice Studio

A modern **2026/2027 Liquid Glass** spoken time reminder, personal human voice studio, voice note (`.m4a`), and actionable task app for Android. Record or import your own real voice clips for warm, natural, 100% offline hourly reminders alongside 6 bespoke refractive wallpaper themes, 22 uniform vector icons, smooth spring animations, zero keyboard overlap, and custom folder mirroring.

## Direct Download
- **Latest APK (`v4.1.0`, 1.2 MB):** [HourFlow-v4.1.0.apk](https://raw.githubusercontent.com/bhanugangavarapu/bhanugangavarapu/hourflow-v1/releases/HourFlow-v4.1.0.apk)
- **Release page:** [HourFlow v4.1.0 Release](https://github.com/bhanugangavarapu/bhanugangavarapu/releases/tag/v4.1.0)

## Features
- **Personal Voice Studio (New in `v4.1.0`)**
  - Record your own real voice (`.m4a`, AAC-LC 48 kbps mono, up to 30 sec per clip) or import custom audio files (`.mp3`, `.m4a`, `.wav`, `.ogg`, `.aac`, max 12 MB) — **100% offline, any language or accent**
  - 3 selectable voice modes in **Settings → Personal Voice Studio**: **System Voice (TTS)**, **My Clip + Time** (default clip followed by natural spoken time), and **My Hourly Clips** (guided clip for every active hour `startHour..endHour`, with graceful fallback)
  - Live progress tracker, guided phrase suggestions, `Play` / `Re-record` / `Import` / `Delete` controls, and automatic wake-lock playback
- **Spoken Time Reminders**
  - Custom spoken text with live preview + `{time}`, `{hour}`, `{day}`, `{task_count}`, `{top_task}` tokens (auto-prepends `"It is <time>."` if omitted)
  - Voice **Speed** & **Pitch**, 4 bundled gentle chimes, vibration, Silent/DND policy
  - Frequency presets (`15m–120m`) + **Custom** (`5–720` min), active hours, weekdays, quick pause, exact alarms + reboot restore
- **Notes, Real Voice Recordings & Actionable Tasks**
  - Text notes + interactive **Checklists / Subtasks**
  - Real **`.m4a` AAC voice recording** (32 kbps mono, **5 min cap**, Pause/Resume, live amplitude meter, incoming call auto-save) + inline player with **SeekBar scrubbing**, **`1× / 1.5× / 2×` speed**, and share `.m4a`
  - Separate **Dictate Transcript** button (Speech-to-Text cleanly separated from `MediaRecorder` to avoid Android mic contention)
  - Promote any note to an **Actionable Task** (`To Do` / `In Progress` / `Done`, `High` / `Medium` / `Low`, Due Date, standalone **Follow-up Alarm** with **Mark Done** & **Snooze 1h** notification actions, **Owner / Delegate**, **Project**, **Tag**, **Pin**, **Archive**, **Trash + Undo**)
  - Instant search + filter chips (`All`, `Open Tasks`, `Overdue`, `High`, `Audio`, `Today`, `Done`, `Archived`) + sort (`Recent`, `Due Soon`, `Priority`)
  - Export individual items as **Jira/Markdown** or raw **`.m4a`**, and export all notes as **Markdown** or **CSV**
- **6 Live Glassmorphism Themes** (*Aurora Glass*, *Frosted Pearl*, *Obsidian*, *Sunset Amber*, *Emerald Zen*, *Sakura Mist*)
- **Home Screen Widget** with live countdown, `Pause 1h / Resume`, **`+ Note`**, **`● Rec`**, and **`▶ Speak`**

## Deliverables
- **`android-app/`** — Zero-dependency pure Android SDK project (Android 7.0–16 / API 24–35), rebuilds offline with `./build_apk.sh`.
- **`flutter-app/`** — Cross-platform Flutter reference project (Android & iOS ready).
- **`docs/PRD_NOTES_AND_TASKS.md`** — Approved PO-ready PRD & technical feasibility specification.
