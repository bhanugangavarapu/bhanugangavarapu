# HourFlow v3.1.0

A glassmorphic **spoken time reminder, voice note (`.m4a`), and actionable task** app for Android. Pick your frequency, customize what HourFlow says (with `{time}`, `{hour}`, `{day}`, `{task_count}`, and `{top_task}` tokens), capture meeting notes, real voice recordings, checklists, and follow-up tasks in 2 taps, and mirror everything to any folder you choose on your phone.

## Direct Download
- **Latest APK (`v3.1.0`, 935 KB):** [HourFlow-v3.1.0.apk](https://raw.githubusercontent.com/bhanugangavarapu/bhanugangavarapu/hourflow-v1/releases/HourFlow-v3.1.0.apk)
- **Release page:** [HourFlow v3.1.0 Release](https://github.com/bhanugangavarapu/bhanugangavarapu/releases/tag/v3.1.0)

## Features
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
