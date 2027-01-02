# HourFlow v5.1.0 — Auto-Save, Flexible Diary Export & Lock-Screen Fix

A modern **2026/2027 Liquid Glass** spoken time reminder, **auto-saving notes & tasks**, **yearly 15-minute daily diary** (with **Weekly / Monthly / Indian FY Quarterly / Annual / Custom** exports), **English + Telugu → English voice conversion**, personal human voice studio, and voice note (`.m4a`) app for Android.

## Direct Download
- **Latest APK (`v5.1.0`, 1.3 MB):** [HourFlow-v5.1.0.apk](https://raw.githubusercontent.com/bhanugangavarapu/bhanugangavarapu/hourflow-v1/releases/HourFlow-v5.1.0.apk)
- **Release page:** [HourFlow v5.1.0 Release](https://github.com/bhanugangavarapu/bhanugangavarapu/releases/tag/v5.1.0)

## Features
- **Zero-Data-Loss Auto-Save (New in `v5.1.0`)**
  - Triple-trigger silent auto-save across Notes, Tasks, and Diary blocks: **`700 ms` debounced typing**, **instant save** on toggles/chips/voice/recordings, and **synchronous flush** on exit, Back, dismiss, and `onPause()`
  - Live header status pill (**`Editing…`** → **`Saving…`** → **`Saved ✓`**) and **`Done`** button instead of manual Save
  - **Empty-item guard**, JSON snapshot **`Revert`** (existing items), **`Discard Draft`** (new items), **recording save on interruption**, inline **Diary overlap warning** (`Replace` / `Shrink`), and **4s coalesced** folder mirroring
- **Flexible Diary Export (New in `v5.1.0`)**
  - Liquid Glass **`DiaryExportDialog`** supporting **Weekly (`Mon–Sun`, year-boundary safe)**, **Monthly**, **Indian Financial Year Quarters (`FY Q1 Apr–Jun` .. `Q4 Jan–Mar`)**, **Annual (`Calendar Jan–Dec` | `FY Apr–Mar` toggle)**, and **Custom Date Range**
  - All 3 formats (**Printable HTML / PDF**, **Markdown `.md`**, **CSV `.csv`**) for every period, live entry & hours preview badge, **Category Filter chips**, **Include Original Telugu** toggle, **Summary Stats header**, and direct **Save to Custom Folder (`Exports/`)**
- **Yearly 15-Minute Daily Diary (`v5.0.0` — 4th Tab)**
  - **Day Timeline**: `6 AM–10 PM` (`64` blocks) by default with 1-tap expand to **Full 24h (`96` blocks)**, `Filled Only` filter, glowing `NOW` slot indicator, and smooth auto-scroll
  - **Block Merging**: Span one entry across `15m`, `30m`, `45m`, `1h`, `1.5h`, or `2h` with overlap protection
  - **Year Heatmap**: 12-month compact calendar grid showing color intensity per day, yearly stats (`Days Logged`, `Time Logged`, `Top Focus`), `Today`, `Yesterday`, and **`On This Day`**
  - **Quick Bridges**: Category chips, Mood tags, **Pick Existing Note / Voice Note**, **Promote to Task**, and **`Log Hour`** notification action right inside hourly reminders
  - **Privacy Lock**: Opt-in **4-digit PIN** (salted SHA-256) + Android Fingerprint/Device Lock fallback with auto-lock timer
- **App-Wide English & Telugu ("Tenglish") → English Voice (`v5.0.0`)**
  - Speak **English**, **Telugu**, or mixed **Tenglish** in Diary blocks, Notes, Voice Recordings, and Reminder messages — saved in **clean English** with the **original Telugu transcript preserved below**
  - Hybrid engine in **Settings → Language & Voice → English**: **Auto**, **Gemini AI**, **OpenAI Whisper/GPT** (private local-only API keys), and **Free Device STT + MyMemory `te→en` fallback**
  - New **`Convert Audio → English`** button on already-recorded `.m4a` voice notes
- **Personal Voice Studio (`v4.1.0`)**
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
