# HourFlow v5.1.0 — Auto-Save & Flexible Diary Export PRD

> [!NOTE]
> Short spec for your review before coding. Tap **Proceed** (or reply with any tweaks) to build `HourFlow v5.1.0`.

---

## 1. Zero-Data-Loss Auto-Save (Notes, Tasks, Diary & Settings)

### 1.1 Triple-Trigger Persistence Model
| Trigger | Behavior | Target Scope |
|---|---|---|
| **Debounced Typing** | Writes **`700 ms`** after last keystroke | Note Title/Body/Transcript/Project/Owner, Diary English/Telugu text, Settings text fields |
| **Instant Event** | Writes immediately (0 ms delay) | Checklists, Task toggle, Priority/Status/Due/Alarm, Category, Mood, Duration, Dictation/AI result, `.m4a` recording stop/delete, Note link |
| **Lifecycle Flush** | Synchronous flush before close/suspend | Back press, tap outside, `×` button, `Done` button, `onDismiss`, `Activity.onPause()` (calls, app switch, screen lock) |

### 1.2 UI & Safeguards
- **Header Status Pill:** Subtle live indicator in both [NoteEditorDialog.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/NoteEditorDialog.java) and [DiaryEditorDialog.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/DiaryEditorDialog.java): `Editing…` → `Saving…` → **`Saved ✓`**.
- **Primary Button Change:** Replace **`Save`** with **`Done`** (closes cleanly after flushing any pending keystrokes).
- **Empty-Item Guard:** Opening a blank new Note or Diary block and closing without entering content creates **zero** empty records.
- **Snapshot Undo / Revert (Existing Items):** Deep-copy JSON snapshot captured on dialog open. **`Revert`** button restores the original text/fields if you accidentally erased content (with confirmation).
- **Discard Draft (New Items):** Subtle **`Discard`** action in the editor header/footer for brand-new drafts you change your mind about (removes the auto-saved draft + deletes any temp `.m4a` attached to it).
- **Diary Overlap Safety:** When auto-save fires after a duration change (`15m → 1h`), HourFlow **never silently overwrites** another block. It preserves the safe non-overlapping span and shows an inline amber banner: **`Overlaps 10:30 AM — Replace | Shrink`**.
- **Audio & Alarm Safety:**
  - `.m4a` recordings commit to `notes_v1.json` immediately on stop (no orphaned clips).
  - `TaskAlarmReceiver` reschedules only on due/alarm change or dialog close (no alarm churn while typing).
  - `StorageMirror` folder sync coalesces writes (`4 s` debounce) so typing stays silky smooth.
- **Settings & Voice Studio:** All Settings text fields already save live; add a matching subtle `Saved ✓` confirmation toast/pill where missing.

---

## 2. Flexible Diary Export (`Weekly | Monthly | Quarterly | Annual | Custom`)

Replaces the flat 5-item `AlertDialog` in [DiaryTabHelper.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/DiaryTabHelper.java) with a dedicated **Liquid Glass `DiaryExportDialog`**:

### 2.1 Period Selection & Indian FY Calendar Logic
| Period | Range Rule | Example Label | Multi-Year Safe? |
|---|---|---|---|
| **Weekly** | **Monday – Sunday** | `Dec 28, 2026 – Jan 3, 2027` | Yes (loads both `diary_2026.json` + `diary_2027.json`) |
| **Monthly** | 1st – last day of month | `Jan 2027` | Yes |
| **Quarterly (FY)** | **Indian Financial Year (`Apr–Mar`)**<br>• `Q1`: Apr–Jun<br>• `Q2`: Jul–Sep<br>• `Q3`: Oct–Dec<br>• `Q4`: Jan–Mar | `FY 2026–27 • Q4 (Jan–Mar)` | Yes (names file `HourFlow_Diary_FY26-27_Q4.*`) |
| **Annual** | Full Calendar Year (`Jan–Dec`) | `2027` *(with `FY 2026–27` toggle? see Q1 below)* | Yes |
| **Custom** | Any Start → End date via `DatePickerDialog` | `Jan 1, 2027 – Jan 15, 2027` | Yes (loads all years spanned) |

- **`◀ ▶` Navigation Arrows** step cleanly through previous/next week, month, FY quarter, or year.
- **Live Preview Badge:** Shows **`"24 entries • 8.5 hrs logged"`** before exporting; warns/disables export when `0` entries match the filter.

### 2.2 Formats (Supported for ALL 5 Periods)
1. **Printable HTML / PDF (`.html`)** — Open in Chrome → Print → Save as PDF (works 100% offline).
2. **Markdown (`.md`)** — Clean headings for Notion, Obsidian, or GitHub.
3. **CSV Spreadsheet (`.csv`)** — Ready for Excel / Google Sheets.

### 2.3 Content Filters & Options
- **Category Filter Chips:** `All` or multi-select chips (`Work`, `Meeting`, `Personal`, `Health`, `Break`, `Idea`, `Family`, `Study`) — e.g., export *only* `Work` + `Meeting` for an office timesheet.
- **Include Original Telugu Transcripts (`On`/`Off`):** Default `On`; turn `Off` for clean English-only sharing with teammates/managers.
- **Include Summary Stats Header (`On`/`Off`):** Default `On` for HTML & Markdown — renders **total entries**, **total hours**, **hours per category**, and **mood breakdown** at the top of the report.

### 2.4 Export Destinations
- **Share Sheet** (default) — Sends via Android `ACTION_SEND` through [ExportProvider.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/ExportProvider.java).
- **Save to Custom Folder (`Exports/`)** — Enabled when a custom folder is set in **Settings → Storage Location**; writes straight into `<ChosenFolder>/Exports/<filename>` via [StorageMirror.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/StorageMirror.java) (both SAF tree URI & direct path supported).

---

## 3. Technical Scope (Files Touched)
- **New:** `DiaryExportDialog.java` (Liquid Glass export sheet).
- **Updated:**
  - [DiaryStore.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/DiaryStore.java) — `ExportOptions` + multi-year date-range filtering (`startKey..endKey`), FY quarter helpers, Mon–Sun week helpers, category filter, Telugu toggle, summary stats renderer.
  - [NoteEditorDialog.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/NoteEditorDialog.java) — triple-trigger auto-save, `Saved ✓` badge, `Done` button, empty guard, `Revert` / `Discard`.
  - [DiaryEditorDialog.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/DiaryEditorDialog.java) — triple-trigger auto-save, `Saved ✓` badge, `Done` button, empty guard, `Revert` / `Discard`, inline overlap warning.
  - [DiaryTabHelper.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/DiaryTabHelper.java) — launch `DiaryExportDialog`.
  - [StorageMirror.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/StorageMirror.java) — `4 s` debounced mirror + `writeDiaryExportFile(...)` into `Exports/`.
  - [MainActivity.java](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/src/com/hourflow/app/MainActivity.java) — track active editor reference so `onPause()` always flushes pending auto-saves + `v5.1.0` footer.
  - [AndroidManifest.xml](file:///home/antigravity/bhanugangavarapu/bhanugangavarapu/android-app/AndroidManifest.xml) — `versionCode="10"`, `versionName="5.1.0"`.

---

## 4. Quick Decisions to Confirm
1. **Annual Period:** Should **Annual** export default to **Calendar Year (`Jan–Dec`)**, **Financial Year (`Apr–Mar`)**, or offer a quick toggle between both?
2. **Locked-Screen Fix Status:** Did `v5.0.1`'s 10-second Lock-Screen Test announce properly on your phone? *(If anything still needs tuning, I'll fold it into `v5.1.0` too.)*
