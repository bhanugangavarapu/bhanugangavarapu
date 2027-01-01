# PRD & Technical Feasibility Spec: HourFlow Notes, Voice Recordings & Actionable Tasks

| Field | Value |
| :--- | :--- |
| **Product** | HourFlow (`com.hourflow.app`) — Android APK & Flutter Reference |
| **Document Version** | `1.0` (Draft for PO Sign-Off) |
| **Target Release** | `v3.0.0` (P0 MVP) → `v3.1.0` (P1) → `v4.0.0` (P2) |
| **Baseline** | Builds directly on `HourFlow v2.0.0` (`versionCode 3`, `minSdk 24`, `targetSdk 35`, 851 KB signed APK) |
| **Date** | January 1, 2027 |
| **Status** | Awaiting PO review & sign-off on Open Decision **OD-1** |

---

## 1. Executive Summary

HourFlow `v2.0.0` excels at calm, glassmorphic spoken time reminders. As a Product Owner, however, the moment a reminder chimes — or between back-to-back stakeholder meetings — ideas, decisions, bugs, and follow-ups disappear unless they can be captured in **< 3 seconds** and turned into **trackable, actionable tasks**.

This specification extends HourFlow with **offline-first Text Notes, Real Audio Voice Recordings (`.m4a`), Speech-to-Text Transcripts, and Actionable Tasks** without diluting the calm Home timer experience or breaking backward compatibility with `v2.0.0`.

### Product Goals
1. **Zero-friction capture:** Go from locked/home screen or notification to saving a text note or voice clip in ≤ 2 taps.
2. **Real voice + editable text:** Record real `.m4a` audio (up to **5 min/clip**) and optionally attach an editable transcript.
3. **Notes become actions:** Any note can be promoted to a task with status, priority, due date, follow-up alarm, and owner/delegate.
4. **PO-ready organization:** Filter by category tag, project/meeting name, status, priority, audio presence, or full-text search.
5. **Dual-platform feasibility:** Implementable inside the zero-dependency **pure Android SDK APK** (`android-app/`) **and** mirrored cleanly in the **Flutter cross-platform app** (`flutter-app/`).

### Non-Goals (Out of Scope for v3.0 / v3.1)
- Cloud sync, user accounts, or multi-user real-time collaboration.
- Two-way Jira / Linear / Slack API integrations (export-as-ticket-text is **in scope**; live OAuth sync is **P2 / future**).
- Server-side AI summarization or paid cloud transcription (all storage stays local/offline-first).
- Audio editing (trimming/slicing waveforms) or recordings > 5 minutes.

### Success Metrics (KPIs)
| Metric | Target | Measurement |
| :--- | :--- | :--- |
| Capture latency (tap → recording / typing) | ≤ 400 ms | Cold/warm in-app stopwatch |
| Taps to start voice memo from Home / Widget | ≤ 2 taps | UX flow count |
| Audio clip storage footprint (avg 60s memo) | ≤ 260 KB | AAC 32 kbps mono `.m4a` |
| Reminder-to-task conversion rate | ≥ 30% of notes | Local opt-in counters |
| Overdue follow-up resolution within 24h | ≥ 60% | Done timestamp vs due date |
| APK size growth over `v2.0.0` (851 KB) | ≤ +180 KB (~1.03 MB total) | Release build check |

---

## 2. Personas & Jobs-to-be-Done (JTBD)

**Primary Persona — Busy Product Owner (On-the-Move)**
- Runs 5–8 meetings/day across Engineering, Design, Leadership, and Customers.
- Uses HourFlow's spoken hourly reminders as pacing anchors throughout the workday.
- **JTBD 1 (Hallway Capture):** *"When a stakeholder drops a requirement mid-walk, I want to record a 30-second voice memo in 2 taps so I don't lose the exact nuance."*
- **JTBD 2 (Meeting → Action):** *"When a note contains commitments, I want to mark it as a High-priority task with a due date and follow-up alarm (or assign a delegate name) so nothing slips."*
- **JTBD 3 (Sprint Triage):** *"At the end of the day, I want to filter all Open/Overdue tasks by Project, play back key audio snippets, and share Jira/Linear-ready Markdown bullets in seconds."*

---

## 3. Confirmed Product Decisions & Open Items

### Confirmed Decisions (Locked from PO Discovery)
| ID | Decision | Agreed Specification |
| :--- | :--- | :--- |
| **D-1** | Voice cap & quality | **5 minutes max per clip**, AAC-LC mono @ **32 kbps** (`.m4a`, ~240 KB/min, ~1.2 MB max/clip). Show clear warning when offline transcription isn't available. |
| **D-2** | Privacy & retention | **Local app-private storage** (`getFilesDir()`), no login, manual **ZIP backup/restore**, keep audio files until manually deleted by user. *(Biometric lock moved to P1 optional toggle.)* |
| **D-3** | Capture & task scope | Support **real `.m4a` audio + playback/scrub**, **editable STT transcript**, **checklists/subtasks**, **task statuses/priority/due date/delegate**, **tags + project grouping + search**, **widget/notification quick capture**, **follow-up alarms**, **export/share**, **archive & undo delete**, and **End-of-Day/Weekly digest**. |
| **D-4** | Phased split | **P0 (v3.0.0)** = core capture + audio + tasks + alarms + search + widget capture; **P1 (v3.1.0)** = STT transcript + project grouping + delegate field + Jira/Markdown export + EOD digest + ZIP backup/restore + multi-task extraction + optional biometric lock. |
| **D-5** | Dual deliverable | Spec covers **both** Native Android SDK APK (`android-app/`) and Flutter cross-platform (`flutter-app/`). |

### Open Decision (Needs PO Sign-Off Before Building P0)
> [!IMPORTANT]
> **OD-1 — How should pending tasks weave into the spoken hourly reminder?** *(Skipped during discovery — please pick one option before implementation starts.)*
> - **Option A (Recommended Default):** **Opt-in tokens `{task_count}` and `{top_task}`** inside Settings' existing spoken message template (e.g., `"It is {time}. You have {task_count} open tasks."`). Zero extra noise unless you explicitly insert the token.
> - **Option B:** Dedicated toggle: *"Append overdue / High-priority task summary to hourly voice reminder"*.
> - **Option C:** Never mention tasks every hour; only announce pending tasks during the End-of-Day digest notification.

---

## 4. Functional Requirements, User Stories & Acceptance Criteria

### FR-1: Note & Voice Capture Modes
| ID | Requirement | Priority |
| :--- | :--- | :--- |
| **FR-1.1** | Create a **text note** with optional title, multi-line body, and timestamp. | **P0** |
| **FR-1.2** | Add interactive **checklist / subtasks** inside any note (add, toggle, reorder/remove, completion ratio `2/4`). | **P0** |
| **FR-1.3** | Record **real audio voice note** as `.m4a` (MPEG-4 / AAC-LC mono, 32 kbps, 22.05–44.1 kHz), capped at **5:00**, with live timer, visual amplitude bars, **Pause/Resume** recording (API 24+), and **Stop/Save** or **Discard**. | **P0** |
| **FR-1.4** | Play back saved `.m4a` audio inline inside the note card & detail sheet with **Play/Pause**, **SeekBar scrubbing**, elapsed/total duration (`0:18 / 1:42`), and playback speed (`1×`, `1.5×`, `2×`). | **P0** |
| **FR-1.5** | Attach an **editable Speech-to-Text transcript** to a note (either stand-alone voice dictation or triggered after stopping an audio clip — see §7.2 mic contention mitigation). Warn clearly if device lacks offline speech pack/connectivity. | **P1** |
| **FR-1.6** | **Multiple audio clips** or replacing/deleting an audio clip on an existing note without losing its text content. | **P2** |

**Acceptance Criteria (FR-1.3 / FR-1.4 — Voice Recording):**
```gherkin
Given the user grants RECORD_AUDIO permission and taps "Record Voice"
When they speak for 45 seconds and tap "Save"
Then a playable .m4a file (< 300 KB) is saved inside app-private storage
And the note appears immediately in the Notes tab with duration "0:45"
And tapping Play plays the clip with working pause and seek scrubbing
And if recording reaches 05:00, it auto-stops cleanly, saves the clip, and displays "5 min limit reached — saved"
```

---

### FR-2: Actionable Task Lifecycle
| ID | Requirement | Priority |
| :--- | :--- | :--- |
| **FR-2.1** | Toggle any note between **Note only** and **Actionable Task** (1-tap switch). | **P0** |
| **FR-2.2** | Task status lifecycle: `To Do` → `In Progress` → `Done` (plus `Archived`). 1-tap checkbox toggles `Done` with an **Undo** snackbar/toast (5 sec). | **P0** |
| **FR-2.3** | Priority levels: `High` (coral), `Medium` (amber), `Low` (teal/slate) with visual color badge. | **P0** |
| **FR-2.4** | **Due Date & Time** + optional **standalone follow-up reminder alarm** (fires exact notification + optional chime/TTS **independent** of the hourly timer; includes **Mark Done** & **Snooze 1h / Tomorrow** actions!). | **P0** |
| **FR-2.5** | **Pin** critical notes/tasks to the top of the list. | **P0** |
| **FR-2.6** | **Owner / Delegated To** text field (e.g., `"Alex (Design)"`, `"Me"`) with quick autocomplete from prior names. | **P1** |
| **FR-2.7** | **Multi-task extraction:** Select checklist lines or bullet lines inside a single meeting note and tap **"Split into Tasks"** to spawn individual linked task records preserving the parent project/meeting link. | **P1** |

**Acceptance Criteria (FR-2.4 — Follow-Up Alarm):**
```gherkin
Given a task "Confirm API contract" has a follow-up alarm set for 4:30 PM
When 4:30 PM arrives (even with app closed or screen locked)
Then a task notification appears showing title, priority, and due time
And the notification provides "Mark Done", "Snooze 1h", and "Open" actions
And tapping "Mark Done" updates the task status in local storage without opening the app
And rebooting the phone before 4:30 PM restores the pending follow-up alarm automatically
```

---

### FR-3: Organization, Search & Retrieval
| ID | Requirement | Priority |
| :--- | :--- | :--- |
| **FR-3.1** | Pre-seeded PO **category tags** (`Idea`, `Decision`, `Stakeholder`, `Backlog`, `Bug`, `Follow-up`) with ability to filter by tag and add custom tags in P1. | **P0** |
| **FR-3.2** | **Search bar** matching note title, body, transcript, checklist items, tags, project, and delegate name (debounced, instant client-side filtering). | **P0** |
| **FR-3.3** | **Quick Filter Chips:** `All`, `Open Tasks`, `Overdue`, `High Priority`, `Has Audio`, `Today`, `Done`, `Archived`. | **P0** |
| **FR-3.4** | **Project / Product Area / Meeting grouping** (e.g., `"Payments v2"`, `"Q1 Planning"`), plus collapsible group view. | **P1** |
| **FR-3.5** | Sort options: *Pinned + Updated*, *Due Date (soonest)*, *Priority (High → Low)*, *Created (newest)*. | **P0** |

---

### FR-4: Integration with HourFlow Spoken Hourly Reminders *(Pending OD-1)*
| ID | Requirement | Priority |
| :--- | :--- | :--- |
| **FR-4.1** | Add new opt-in tokens to **Settings → What Should I Say?**: **`{task_count}`** (count of open non-archived tasks) and **`{top_task}`** (title of highest-priority overdue/upcoming task, truncated cleanly to ≤ 60 chars). | **P0** |
| **FR-4.2** | If `open_task_count == 0` and `{task_count}`/`{top_task}` are used, gracefully degrade phrasing (e.g., `"No open tasks right now"` instead of awkward `"0 task"` or blank text). | **P0** |
| **FR-4.3** | Show live preview in Settings & Home quote card using real current task data. | **P0** |

---

### FR-5: Quick Capture Entry Points
| ID | Requirement | Priority |
| :--- | :--- | :--- |
| **FR-5.1** | **Home tab floating/quick action pills:** **`+ Note`** and **`● Record`** right below the countdown hero (keeping the countdown ring calm and unobstructed). | **P0** |
| **FR-5.2** | **Home Screen Widget** upgraded with compact **`+ Note`** and **`🎤 Rec`** deep-link shortcuts (launches straight into capture sheet, auto-starts mic if `Rec` tapped!). | **P0** |
| **FR-5.3** | **Reminder Notification action:** Add **`+ Note`** action button (alongside `Repeat` and `Snooze`) to capture a thought the moment the hourly reminder plays. | **P0** |
| **FR-5.4** | Android **App Shortcut** (long-press HourFlow launcher icon → *New Text Note* / *Record Voice Note*). | **P1** |

---

### FR-6: Review, Sharing, Backup & Lifecycle
| ID | Requirement | Priority |
| :--- | :--- | :--- |
| **FR-6.1** | **Soft-delete (Trash)** with 5-second Undo toast + Trash view in Settings (`Restore` / `Delete Permanently` / `Empty Trash`). Auto-cleans orphaned `.m4a` files on permanent delete. | **P0** |
| **FR-6.2** | **Smart Archive** for `Done` tasks (searchable via `Archived` filter, keeps active list spotless). | **P0** |
| **FR-6.3** | **One-tap Share / Export:** Share single note text, share raw `.m4a` audio file, export all/filtered items as **Markdown**, **CSV**, or **Jira / Linear Ticket Format** (summary, description, priority, checklist, labels, due date). | **P1** |
| **FR-6.4** | **Local ZIP Backup & Restore:** Bundle `notes.json` + `audio/*.m4a` + `config` into a single `.zip` via Android Storage Access Framework / Share sheet (zero cloud needed). Validate schema version on restore. | **P1** |
| **FR-6.5** | **End-of-Day / Weekly Digest Notification:** Configurable time (default 6:00 PM weekdays / Friday 5:00 PM) summarizing Open, Overdue, High Priority, and Completed counts — optional spoken summary. | **P1** |
| **FR-6.6** | **Optional Biometric / Screen-Lock Gate** (`BiometricPrompt`) protecting the `Notes` tab for confidential stakeholder notes. | **P1** |

---

## 5. UX Architecture & Navigation Flow

To preserve HourFlow's serene aesthetic and all **6 live glassmorphism themes**, the floating navigation bar expands cleanly from 2 tabs to **3 balanced tabs**: **`Home`** • **`Notes`** • **`Settings`**.

```mermaid
flowchart TD
    A["Launch HourFlow / Widget / Reminder Notification"] --> B{"Entry Action"}
    B -->|"Normal launch"| H["Home Tab (Countdown Ring + Speak + Quick +Note / Record)"]
    B -->|"+ Note deep link"| C["Quick Text & Task Sheet"]
    B -->|"Rec deep link"| R["Voice Recorder Sheet (.m4a + live timer)"]
    B -->|"Task Alarm tap"| D["Note/Task Detail Sheet"]

    H --> N["Notes & Tasks Tab"]
    N --> N1["Search Bar + Filter Chips (Open, Overdue, High, Audio, Done)"]
    N --> N2["Pinned Cards + Task/Note Feed"]
    N2 --> D
    N --> FAB["Floating Capture (+ Note / Record)"]
    FAB --> C
    FAB --> R

    D --> D1["Edit Text, Checklist, Tag, Project, Owner"]
    D --> D2["Inline Audio Player (Play/Pause/Seek/Speed)"]
    D --> D3["Promote to Task (Status, Priority, Due Date, Alarm)"]
    D --> D4["Share (Text / Audio / Markdown / Jira) & Archive/Trash"]

    H --> S["Settings Tab"]
    S --> S1["Spoken Message ({time}, {task_count}, {top_task})"]
    S --> S2["Frequency, Sound, 6 Themes, Digest, Backup & Trash"]
```

### UX Principles
- **Progressive disclosure:** A new note opens in **ultra-minimal mode** (text box + `Save` + `Record` icon + `Make Task` toggle). Task fields (Priority, Due Date, Alarm, Delegate, Project) expand only when `Make Task` is toggled ON.
- **Zero lost drafts:** Auto-save draft text/checklist state to `SharedPreferences` on `onPause()` so switching apps or locking the phone mid-meeting never loses a word.
- **Glassmorphism consistency:** Sheets, recorder bars, filter chips, and player controls reuse `GlassViews.glassCard()` and `ThemePalette` across all 6 themes (both dark and light themes: *Frosted Pearl* & *Sakura Mist*).

---

## 6. Data Model & Local Storage Architecture

### Entity-Relationship Diagram
```mermaid
erDiagram
    NOTE_ITEM {
        string id PK "UUID v4"
        int schemaVersion "1"
        string title "Optional short heading"
        string body "Markdown/plain text"
        string transcript "Editable STT text (optional)"
        string audioPath "Relative path audio/{id}.m4a"
        int audioDurationMs "0 if no audio"
        long audioSizeBytes "Size in bytes"
        bool isTask "false = pure note"
        string status "todo | in_progress | done"
        string priority "low | medium | high"
        long dueAtMs "0 if unset"
        long reminderAtMs "0 if unset"
        int reminderAlarmId "Unique PendingIntent reqCode"
        string category "Idea | Decision | Stakeholder | Backlog | Bug | Follow-up"
        string project "Optional product/meeting name"
        string delegateTo "Optional owner name"
        string parentNoteId "FK for extracted child tasks"
        bool isPinned "true = float to top"
        bool isArchived "true = hidden from active"
        bool isDeleted "true = in Trash"
        long deletedAtMs "0 unless in Trash"
        long createdAtMs "Epoch ms"
        long updatedAtMs "Epoch ms"
    }
    CHECKLIST_ITEM {
        string id PK "UUID v4"
        string noteId FK "Parent NOTE_ITEM.id"
        string text "Subtask text"
        bool done "Checkbox state"
        int orderIndex "Display order"
    }
    NOTE_ITEM ||--o{ CHECKLIST_ITEM : contains
```

### On-Device File Layout (App-Private Internal Storage)
```text
/data/user/0/com.hourflow.app/files/
├── notes_v1.json              # Atomic-write JSON store (temp file + rename!)
├── audio/
│   ├── <uuid>.m4a             # AAC-LC mono 32 kbps (max ~1.2 MB each)
│   └── <uuid>.m4a
└── backups/ (temp cache dir)
    └── hourflow_backup_YYYY-MM-DD.zip
```
> [!TIP]
> **Atomic writes prevent corruption:** Always write `notes_v1.json.tmp`, call `fd.sync()`, then atomically `renameTo(notes_v1.json)`. Even a sudden battery death mid-save leaves the previous file intact.

### Storage Scale Estimate (Native JSON Store)
| Usage Volume | `notes_v1.json` Size | Audio Folder (avg 60s/clip, 50% have audio) | Load/Filter Time |
| :--- | :--- | :--- | :--- |
| 100 notes/tasks | ~45 KB | ~12 MB | < 5 ms |
| 500 notes/tasks | ~220 KB | ~60 MB | < 15 ms |
| 2,000 notes/tasks | ~900 KB | ~240 MB | < 45 ms |
*(If scale exceeds ~5,000 records, migrate cleanly behind the `NoteStore` interface to SQLite `android.database.sqlite` / Flutter `drift` — zero UI rewrite required.)*

---

## 7. Technical Feasibility & Platform Comparison

### 7.1 Dual-Platform Architecture Matrix
| Capability | Native Android SDK (`android-app/`, zero deps) | Flutter Cross-Platform (`flutter-app/`) | Feasibility |
| :--- | :--- | :--- | :--- |
| **Audio Recording (`.m4a`)** | `android.media.MediaRecorder` (`MPEG_4` + `AAC`, 32 kbps, mono) — `pause()`/`resume()` API 24+ | `record` package (`AudioEncoder.aacLc`, `.m4a`) | ✅ High |
| **Audio Playback + Scrub** | `android.media.MediaPlayer` + `SeekBar` + `PlaybackParams.setSpeed()` (API 23+) | `just_audio` / `audioplayers` | ✅ High |
| **Speech-to-Text Transcript** | `android.speech.SpeechRecognizer` (graceful fallback if unavailable/offline) | `speech_to_text` | ⚠️ Medium (OEM/offline varies) |
| **Checklists & Notes Store** | Atomic JSON file (`org.json`) + `synchronized` lock | `path_provider` + JSON / `sqflite` | ✅ High |
| **Task Follow-Up Alarms** | `AlarmManager.setExactAndAllowWhileIdle()` + `BootReceiver` + `NotificationActionReceiver` (`Mark Done`, `Snooze 1h`) | `flutter_local_notifications` + native Android alarm bridge | ✅ High |
| **Export (MD/CSV/Jira/Audio)** | Built-in `ContentProvider` (`ExportProvider` pattern) + `Intent.ACTION_SEND` | `share_plus` + `path_provider` | ✅ High |
| **ZIP Backup / Restore** | `java.util.zip.ZipOutputStream` / `ZipInputStream` + SAF (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`) | `archive` + `file_picker` | ✅ High |
| **Biometric Gate (P1)** | `android.hardware.biometrics.BiometricPrompt` (API 28+; `KeyguardManager` fallback API 24–27) | `local_auth` | ✅ High |
| **Offline Build in Sandbox** | **Yes** (`aapt2` + `javac` + `d8` + `zipalign` + `apksigner` — builds instantly) | Requires internet for `pub get` / Maven | ⚠️ Android APK builds here; Flutter builds on dev machine |

### 7.2 Critical Engineering Feasibility Risks & Mitigations

> [!WARNING]
> **Mic Contention (`MediaRecorder` vs `SpeechRecognizer`)**
> On most Android devices, **you cannot run `MediaRecorder` and `SpeechRecognizer` simultaneously** on the same microphone stream — one immediately fails or produces silent audio.
> **Mitigation (Two Clean Modes):**
> 1. **Record Audio (`.m4a`)** captures crystal-clear real audio via `MediaRecorder` reliably offline.
> 2. **Dictate Transcript** captures live speech-to-text via `SpeechRecognizer` when *not* recording audio (separate toggle/button so the mic is cleanly released first!).
> 3. *P2 enhancement:* On-device Whisper/Vosk offline transcription of saved `.m4a` files (not bundled in v3.0 to keep APK ~1 MB).

> [!NOTE]
> **Background Recording & Android 14–16 Privacy Rules**
> Android 14+ restricts starting a microphone `ForegroundService` from the background without user initiation. Therefore:
> - Widget **`🎤 Rec`** button MUST launch `MainActivity` (foreground UI) with `ACTION_START_VOICE_RECORD` rather than recording invisibly in a `BroadcastReceiver`.
> - While recording inside the app, keep the screen awake (`FLAG_KEEP_SCREEN_ON`) and pause/save cleanly on `onPause()` or incoming phone call (`AudioManager.OnAudioFocusChangeListener`).

### 7.3 Permissions Delta vs `v2.0.0`
- **Re-add `android.permission.RECORD_AUDIO`** — requested **just-in-time** only when the user taps **Record** or **Dictate** (NOT on first app launch!), with `<uses-feature android:name="android.hardware.microphone" android:required="false" />`.
- **Add `<queries>`** entry for `android.speech.RecognitionService` (Android 11+ package visibility).
- **Zero storage permissions needed!** App-private storage + Android Storage Access Framework (`SAF`) works cleanly on Android 7.0–16 without `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` / `MANAGE_EXTERNAL_STORAGE`.

---

## 8. Edge Cases & Failure Modes

| Scenario | Expected Behavior / Recovery |
| :--- | :--- |
| **User denies mic permission** | Keep text/checklist capture fully usable; show friendly inline explanation + *"Open Settings"* button when mic is tapped again. |
| **Incoming phone call during recording** | Listen for `AUDIOFOCUS_LOSS`; automatically pause or finalize & save the `.m4a` clip so zero spoken content is lost. |
| **Recording hits 5:00 cap** | Gently chime/vibrate, auto-stop `MediaRecorder`, persist clip, display `"Saved (5 min limit)"`. |
| **Low disk space (< 20 MB free)** | Check `getFilesDir().getUsableSpace()` before starting recording; warn user instead of crashing mid-write. |
| **Offline / missing STT engine** | Disable auto-transcribe with clear tooltip `"Speech-to-text requires Google Speech Services or internet — audio recording works offline."` |
| **User sets follow-up alarm in the past** | Reject gracefully with inline hint `"Choose a future time"`. |
| **Device reboot / timezone change** | `BootReceiver` reloads `notes_v1.json`, cancels stale alarms, and reschedules all active `reminderAtMs > now` + End-of-Day digest + hourly timer. |
| **App killed while composing note** | Auto-persisted draft restored on next open with subtle `"Draft restored"` banner. |
| **Missing/corrupted `.m4a` file** | Note remains readable; player shows `"Audio file unavailable"` with option to remove attachment or re-record (never crashes). |
| **Upgrading from `v2.0.0` → `v3.0.0`** | Same package (`com.hourflow.app`) & same 2024–2051 keystore; `AppConfig` preserves all existing message/frequency/theme settings cleanly. |

---

## 9. Non-Functional Requirements (NFRs)

- **Compatibility:** Android 7.0 (API 24) through Android 16 (API 35/36), v1 + v2 + v3 APK signatures, 4-byte aligned uncompressed `classes.dex`.
- **Performance:** Cold app launch < 600 ms; tab switch < 100 ms; search filter across 500 notes < 30 ms; recording start latency < 400 ms.
- **Privacy & Security:** 100% offline-first; zero analytics SDKs; zero third-party network calls; app-private file permissions (`MODE_PRIVATE`); optional biometric lock in P1.
- **Accessibility:** Minimum 48×48 dp touch targets, high-contrast labels on all 6 themes (both light & dark), screen-reader `contentDescription` on play/pause/record/delete controls.
- **Battery:** Zero background polling; all follow-up alarms and digests use exact/windowed `AlarmManager` only.
- **Reliability:** Atomic JSON writes, defensive `try/catch` around `MediaRecorder`/`MediaPlayer`/`SpeechRecognizer`, orphaned audio cleanup on permanent delete.

---

## 10. Phased Roadmap & Risk Register

```mermaid
flowchart LR
    P0["v3.0.0 — P0 MVP\nText + Checklists + .m4a Audio\nPlay/Scrub + Task Fields + Alarms\nSearch/Filters + Widget Rec\n{task_count}/{top_task} Tokens"] --> P1["v3.1.0 — P1 PO Suite\nSTT Transcript + Project Grouping\nDelegate Owner + Multi-Task Split\nJira/MD/CSV Export + EOD Digest\nZIP Backup/Restore + Biometric Lock"]
    P1 --> P2["v4.0.0 — P2 Horizon\nMulti-clip per Note\nOptional Encrypted Cloud Sync\nOn-device Whisper Transcript"]
```

### Key Risks
| Risk | Likelihood | Impact | Mitigation |
| :--- | :--- | :--- | :--- |
| OEM kills background `AlarmManager` follow-up alarms | Medium | High | Reuse proven `setExactAndAllowWhileIdle` + `BootReceiver` + battery-optimization guidance link in Settings. |
| `MediaRecorder` fails on rare OEM codec configs | Low | High | Standard `OutputFormat.MPEG_4` + `AudioEncoder.AAC` @ 44.1 kHz / 32 kbps mono (universally supported since API 16). |
| `SpeechRecognizer` unavailable offline | High | Medium | Position `.m4a` real audio as guaranteed offline primary; STT as best-effort companion with clear inline messaging. |
| Scope bloat slows `v3.0.0` ship | Medium | Medium | Strictly gate `v3.0.0` to **P0** items above; ship working APK fast, then iterate `v3.1.0`! |

### Acceptance Checklist to Unlock Build (`v3.0.0`)
- [ ] PO confirms **OD-1** (Option A `{task_count}`/`{top_task}` opt-in tokens, Option B toggle, or Option C digest-only).
- [ ] PO approves **P0 scope** vs **P1 scope** split.
- [ ] Click **Proceed** (or reply with tweaks) to begin implementing **HourFlow v3.0.0** APK + matching **Flutter** updates!
