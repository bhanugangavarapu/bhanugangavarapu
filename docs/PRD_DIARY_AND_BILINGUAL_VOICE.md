# HourFlow v5.0.0 — Yearly 15-Min Daily Diary & Bilingual (EN/TE → EN) Voice PRD

> [!IMPORTANT]
> **Pending confirmation before build:** Please confirm what **Option 5** was from our earlier 5 voice proposals list (that earlier turn is no longer in context after compaction), and review/approve this PRD to kick off implementation.

---

## 1. Product Vision & Goals
Transform **HourFlow** into an effortless personal operating system that combines:
1. **Yearly 15-Minute Daily Diary** — A dedicated **Diary** tab (`Home | Diary | Notes | Settings`) that makes logging every 15 minutes of a year feel fast, visual, private, and connected to your hourly reminders and tasks.
2. **App-Wide Bilingual Speech → English** — Speak in **English**, **Telugu**, or mixed **"Tenglish"** anywhere in HourFlow (Diary blocks, Notes, Voice Recordings, Tasks) and automatically receive **clean English text** with the **original Telugu transcript preserved below** in smaller muted text.
3. **Option 5 (Voice Enhancement)** — To be added to this release once you confirm its exact definition.

---

## 2. Yearly 15-Minute Daily Diary Specification

### 2.1 Navigation & Yearly View
- **Bottom Navigation (4 balanced tabs):** `Home` · `Diary` · `Notes` · `Settings` (with existing gliding Liquid Glass pill indicator; responsive compact label sizing so zero overlap on narrow phones).
- **Yearly Overview Screen (top switch inside Diary: `Day | Year`):**
  - Compact scrollable **12-month calendar grid** (or month jump strip + year selector `< 2027 >`).
  - **Glass Heatmap Dots / Intensity:** Empty day (subtle ring), `1–4` blocks (soft glow), `5–12` blocks (medium accent), `13+` blocks (bright accent).
  - **Quick Jump Chips:** `Today`, `Yesterday`, `Jump to Date`, and **`On This Day`** (compare with same date in prior years).
  - **Yearly Progress Stats:** Filled days count, total logged hours, top category breakdown.

### 2.2 Day Timeline (15-Minute Blocks)
- **Default Window:** **6:00 AM – 10:00 PM** (`64 × 15-min` slots).
- **Expand Toggle:** One-tap pill (`6 AM–10 PM` ↔ `Full 24h · 96 slots`) so late-night/early-morning hours stay accessible without cluttering normal days.
- **Smart Auto-Scroll:** Opening Today smoothly scrolls to the **current 15-minute block**, highlighted with a live glowing accent bar.
- **Hour Grouping:** Hours remain visually scannable (`09:00 AM` header with `:00`, `:15`, `:30`, `:45` rows). Toggle **`Filled Only`** view to review a busy day in one glance.
- **Block Merging (Duration Span):**
  - Inside the block editor, pick duration (`15 min`, `30 min`, `45 min`, `1 hr`, `1.5 hr`, `2 hr`, or custom end time).
  - Merged slots render as **one taller glass card** showing `"10:00 – 11:00 AM (4 blocks)"` with a single note/audio/category instead of repeating text 4 times.
  - Overlap check prevents silently overwriting an existing entry (prompts: *Merge*, *Shift*, or *Replace*).

### 2.3 Quick Capture & Block Editor (Liquid Glass Sheet)
Tapping any 15-minute block opens a fast editor sheet offering:
- **Type or Voice-to-English** (with **`EN / TE / Auto`** mic toggle; see Section 3).
- **Pick Existing Note / Voice Note:** Search & attach any saved Note or `.m4a` Voice Note (auto-populates its English text & audio link without duplicating the audio file).
- **Category Chips (1-tap):** `Work`, `Meeting`, `Personal`, `Health`, `Break`, `Idea`, `Family`, `Study` (with soft color-coded left edge on the timeline).
- **Mood Icon (optional 1-tap):** `Great`, `Good`, `Okay`, `Tired`, `Stressed`.
- **Promote to Task:** One tap creates an actionable Task in the `Notes` tab linked back to this date/time block (status, priority, due date, follow-up alarm).
- **Original Telugu Sub-line:** Automatically stored & displayed in smaller muted text beneath the clean English text whenever Telugu was spoken.

### 2.4 Hourly Reminder Bridge
- Adds a **`Log Last Hour`** notification action button on HourFlow hourly reminders (where OS action slots permit).
- Tapping it opens **Diary** directly at the previous hour's 4 × 15-minute blocks so capturing your day takes under 10 seconds right after each chime.

### 2.5 Privacy Lock (Opt-In)
- **Settings → Diary Lock:** Optional lock protecting the `Diary` tab (and diary exports).
- **Unlock Methods:** Device **Fingerprint / Face (`BiometricManager` / `BiometricPrompt` or `KeyguardManager` credential fallback)** + **4-digit HourFlow PIN** stored hashed (`SHA-256` + random salt in `SharedPreferences`).
- **Auto-Lock Timer:** `Immediately when leaving app`, `After 1 min`, `After 5 min`, or `On app close`.
- *Note:* Hourly reminders and Home/Notes tabs remain usable even while Diary is locked.

### 2.6 Storage, Mirroring & Exports
- **Sparse JSON Storage (0 bytes for empty slots):**
  - `filesDir/diary/diary_2027.json` (one file per year; fast read/write even across `35,040` slots/year).
  - Automatic mirror to the user's chosen **Settings → Storage Location** (`HourFlow_Diary_2027.md` + `diary_2027.json`).
- **Export Formats (Monthly or Full Year):**
  - **Markdown (`.md`)** — Clean dated headings with time ranges, categories, mood, English text, and original Telugu italic quote.
  - **CSV (`.csv`)** — Spreadsheet-ready (`Date, Start, End, Duration, Category, Mood, EnglishNote, OriginalTelugu, LinkedNoteId`).
  - **Printable HTML Summary (`.html`)** — Styled report you can open in Chrome and tap **Print → Save as PDF** (works 100% offline with zero external PDF libraries!).

---

## 3. App-Wide English & Telugu → English Voice Conversion

### 3.1 Architecture Comparison & Honest Feasibility

```mermaid
flowchart LR
    A[User Speaks: EN / TE / Tenglish] --> B{Configured Engine}
    B -->|Option A: Cloud Key Set| C[Record .m4a → Gemini / OpenAI Audio API]
    C --> D[Direct Clean English + Original Telugu Transcript]
    B -->|Option B: No API Key / Free| E[Android SpeechRecognizer: EN-IN or TE-IN]
    E -->|If Telugu Detected| F[Online Free Translation API Fallback]
    F --> D
    D --> G[Save English Primary + Telugu Subtitle]
```

> [!WARNING]
> **Why native Android alone isn't enough:** Built-in `SpeechRecognizer` only *transcribes* Telugu speech into **Telugu script** — it does **not** translate Telugu into English, and it struggles with mixed **"Tenglish"** (*"Repu morning 10 ki client call undi"*). Because `android-app/` uses zero external Gradle dependencies (offline build environment), the cleanest high-accuracy path without bloat is **HTTPS REST integration directly inside the app**.

### 3.2 Hybrid Modes (Configured in Settings → Language & Voice-to-English)
| Mode | Requires Internet? | Cost | Mixed "Tenglish" Accuracy | How It Works |
|---|---|---|---|---|
| **Cloud AI Direct (Recommended when online)** | Yes | User's own **Gemini API key** *(free tier available)* or **OpenAI API key** | **Excellent** | Records short `.m4a` clip → sends directly to Gemini/OpenAI with instruction to return JSON: `{ "english": "...", "original": "...", "language": "en|te|mixed" }`. Also works on **existing saved `.m4a` voice notes** ("Convert Audio to English" button!). |
| **Free Hybrid (No API Key)** | Yes *(for translation)* | ₹0 | Moderate | Uses Android `SpeechRecognizer` with quick **`EN` / `TE`** toggle. If Telugu (`te-IN` or Telugu Unicode range `U+0C00–U+0C7F`) is detected, calls a lightweight public HTTPS translation fallback to convert Telugu → English. |
| **Offline Recording Fallback** | No | ₹0 | N/A *(deferred)* | When offline, saves the `.m4a` audio clip with badge `"Pending English transcript"` and lets you tap **"Transcribe → English"** once back online. |

### 3.3 Where This Works App-Wide
Every voice input across HourFlow uses a single reusable helper (`BilingualVoiceHelper.java`):
1. **Diary 15-min block editor** (dictate directly into block or convert picked voice note).
2. **Notes & Tasks editor** (`Dictate Transcript` **and** new **`Convert .m4a → English`** button on recorded voice notes).
3. **Home quick capture / Reminder custom message** (optional mic icon to dictate your spoken reminder text in Telugu or English → English).

### 3.4 Data Model Upgrade (Keeping Both Languages Cleanly)
- **Diary Block (`DiaryBlock.java`):**
  - `id`, `dateKey` (`YYYY-MM-DD`), `startSlot` (`0..95`), `spanSlots` (`1..32`)
  - `englishText` *(primary display, search, export)*
  - `originalTeluguText` *(shown right below in smaller muted text if non-empty)*
  - `sourceLang` (`"en"`, `"te"`, `"mixed"`)
  - `category`, `mood`, `linkedNoteId`, `linkedTaskId`, `updatedAtMs`
- **Notes (`NoteItem.java`):**
  - Add optional `originalTeluguText` and `transcriptLang` fields (100% backward-compatible with existing `notes_v1.json`).
- **Config (`AppConfig.java`):**
  - `diaryDefaultFullDay` (`false` = 6 AM–10 PM)
  - `diaryLockEnabled`, `diaryPinHash`, `diaryPinSalt`, `diaryAutoLockSec`
  - `voiceToEnProvider` (`"auto"`, `"gemini"`, `"openai"`, `"free_stt"`)
  - `geminiApiKey` / `openaiApiKey` *(stored locally on device only, never committed/exported)*
  - `dictationLangDefault` (`"te-IN"`, `"en-IN"`, `"auto"`)

---

## 4. Technical Feasibility & Pure Android SDK Notes
- **No external Gradle deps needed:** `HttpsURLConnection` + `org.json` + Base64 handle Gemini/OpenAI audio APIs and free translation fallback cleanly on API 24–35.
- **Security:** API keys live strictly in app-private `SharedPreferences` (never written into exported Markdown/CSV/JSON backups or `StorageMirror`).
- **Manifest permission:** Add `<uses-permission android:name="android.permission.INTERNET" />` *(needed only for online STT/translation/cloud AI; all reminders, diary storage, and Voice Studio remain 100% offline-capable)*. Optionally `USE_BIOMETRIC` for fingerprint unlock with automatic PIN fallback on older devices.
- **Performance:** Sparse year JSON (`diary_2027.json`) keeps file sizes tiny; `Day` view renders `64` lightweight glass rows with hour headers smoothly.
- **Keyboard & Liquid Glass:** All new sheets/dialogs reuse `WindowInsets.Type.ime()` handling, crisp 24dp vector icons, and spring press animations matching `v4.1.0`.

---

## 5. Questions to Confirm Before Building `v5.0.0`
1. **Option 5:** Which exact voice feature was **Option 5** in our earlier 5-proposal list?
2. **Cloud AI Provider:** Should we support **Gemini API** (default, free tier available, best native Telugu/Tenglish audio), **OpenAI**, or **both selectable** in Settings?
3. **Existing Voice Notes:** Do you want a **`Convert to English`** button added on already-recorded `.m4a` notes in the Notes tab (in addition to live mic dictation)? *(Included in this PRD by default!)*
4. **Release Strategy:** Should we ship **Daily Diary + Bilingual EN/TE→EN + Option 5** together as **`HourFlow v5.0.0`**, or build in two quick checkpoints (`v4.2.0` Bilingual + Option 5 → `v5.0.0` Yearly Diary)?
