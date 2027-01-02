import {
  auth, db, collection, deleteDoc, doc, getStandaloneUrl, handleFirestoreError,
  isEmbeddedPreview, normalizeLocalhostForAuth, onAuthStateChanged, onSnapshot,
  OperationType, query, setDoc, signInWithGoogle, signOutUser, where,
} from './firebase.js';
import {
  CHIMES, DEFAULT_CONFIG, DIARY_CATEGORIES, MOODS, NOTE_CATEGORIES, THEMES,
  addDaysKey, annualRange, buildSpeechText, categoryColor, computeNextAlarmMs,
  currentSlotNow, dateFromKey, formatDurationSlots, formatRange, formatReadableDate,
  formatSlot, fyQuarterForDate, fyQuarterRange, fyStartYearForDate, hashPin,
  keyFromDate, monthRange, moodColor, randomSalt, themeById, todayKey, weekRangeMonSun,
} from './themes.js';
import {
  blobToBase64, createVoiceRecorder, ensureNotificationPermission, loadLocalApiKeys,
  playAnnouncement, playChime, playDataUrl, saveLocalApiKeys, showWebNotification,
  startBrowserDictation, transcribeAudioToEnglish, translateToEnglishIfNeeded,
} from './voice.js';
import {
  exportDiaryCsv, exportDiaryHtml, exportDiaryMarkdown, filterDiaryForExport,
  summarizeDiary, triggerDownload,
} from './exportUtils.js';
import { svgIcon } from './icons.js';

const esc = (s) => String(s ?? '')
  .replace(/&/g, '&amp;')
  .replace(/</g, '&lt;')
  .replace(/>/g, '&gt;')
  .replace(/"/g, '&quot;')
  .replace(/'/g, '&#39;');

const NAV = [
  { id: 'home', label: 'Home', ic: 'home' },
  { id: 'diary', label: 'Diary', ic: 'calendar' },
  { id: 'notes', label: 'Notes', ic: 'note' },
  { id: 'settings', label: 'Settings', ic: 'settings' },
];

const NOTE_FILTERS = ['All', 'Open Tasks', 'Overdue', 'High', 'Today', 'Done', 'Archived', 'Trash'];
const DAYS = ['M', 'T', 'W', 'T', 'F', 'S', 'S'];
const RING_C = 2 * Math.PI * 86;

const state = {
  user: null,
  authPopupError: false,
  tab: 'home',
  cfg: { ...DEFAULT_CONFIG },
  diaryBlocks: [],
  notes: [],
  voiceClips: {},
  nowMs: Date.now(),
  toastMsg: '',
  toastTimer: null,

  // Diary
  selectedDate: todayKey(),
  selectedYear: new Date().getFullYear(),
  fullDay: false,
  filledOnly: false,
  selectedSlot: currentSlotNow(),
  diaryUnlocked: false,
  diaryDraft: null,
  diarySnapshot: null,
  diaryActiveId: null,
  diarySaveState: 'idle',
  diaryDictLang: 'auto',
  diaryDictStatus: '',
  diaryAiRec: false,
  showPickNote: false,
  dragStart: null,
  dragEnd: null,

  // Notes
  noteFilter: 'All',
  noteQuery: '',
  kanban: false,
  noteDraft: null,
  noteSnapshot: null,
  noteActiveId: null,
  noteSaveState: 'idle',
  noteDictLang: 'auto',
  noteDictStatus: '',
  noteAiRec: false,
  newCheckText: '',

  // Settings
  localKeys: loadLocalApiKeys(),
  recSlot: null,
  recSec: 0,
  pinSetupOpen: false,

  // Overlays
  paletteOpen: false,
  paletteQuery: '',
  exportOpen: false,
  shortcutsOpen: false,
  miniOpen: false,
  quickText: '',

  // Export options
  expPreset: 'weekly',
  expFormat: 'html',
  expFyMode: true,
  expQuarter: fyQuarterForDate(todayKey()),
  expStart: weekRangeMonSun(todayKey())[0],
  expEnd: weekRangeMonSun(todayKey())[1],
  expCats: new Set(),
  expIncludeTelugu: true,
  expIncludeStats: true,

  // PIN gate state
  pinError: '',
};

let unsubs = [];
let diaryDebounce = null;
let noteDebounce = null;
let diaryRec = null;
let diarySr = null;
let noteRec = null;
let noteSr = null;
let studioRec = null;
let lastFiredMin = '';
let uploadSlot = 'phrase_default';
const root = document.getElementById('root');

// ===== Theme & Toast =====
function applyTheme() {
  const theme = themeById(state.cfg.themeId);
  const r = document.documentElement.style;
  r.setProperty('--bg-img', `url('${theme.bg}')`);
  r.setProperty('--scrim', theme.scrim);
  r.setProperty('--glass', theme.glass);
  r.setProperty('--glass-strong', theme.glassStrong);
  r.setProperty('--glass-border', theme.border);
  r.setProperty('--text', theme.text);
  r.setProperty('--text-sec', theme.textSec);
  r.setProperty('--text-muted', theme.textMuted);
  r.setProperty('--accent', theme.accent);
  r.setProperty('--accent-2', theme.accent2);
  r.setProperty('--on-accent', theme.onAccent);
  r.setProperty('--success', theme.success);
  r.setProperty('--warning', theme.warning);
  r.setProperty('--danger', theme.danger);
  r.setProperty('--input-bg', theme.isLight ? 'rgba(15, 23, 42, 0.06)' : 'rgba(255, 255, 255, 0.08)');
  r.setProperty('--input-bg-hover', theme.isLight ? 'rgba(15, 23, 42, 0.11)' : 'rgba(255, 255, 255, 0.14)');
}

function showToast(msg) {
  state.toastMsg = msg;
  clearTimeout(state.toastTimer);
  let el = document.getElementById('hf-toast');
  if (!el) {
    el = document.createElement('div');
    el.id = 'hf-toast';
    el.className = 'toast glass-strong';
    document.body.appendChild(el);
  }
  el.textContent = msg;
  el.style.display = 'block';
  state.toastTimer = setTimeout(() => {
    state.toastMsg = '';
    if (el) el.style.display = 'none';
  }, 2800);
}

// ===== Auth & Sync =====
async function doSignIn() {
  try {
    state.authPopupError = false;
    const u = await signInWithGoogle();
    if (u) showToast(`Signed in as ${u.displayName || u.email}`);
    return u;
  } catch (err) {
    const code = err?.code || '';
    if (['auth/popup-blocked', 'auth/popup-closed-by-user', 'auth/cancelled-popup-request', 'auth/unauthorized-domain'].includes(code)) {
      state.authPopupError = true;
    }
    showToast('Sign in cancelled or blocked by browser');
    render();
    return null;
  }
}

async function ensureSignedIn() {
  if (auth.currentUser) return auth.currentUser;
  return doSignIn();
}

function clearListeners() {
  unsubs.forEach((u) => { try { u(); } catch (_) {} });
  unsubs = [];
}

normalizeLocalhostForAuth();
applyTheme();

onAuthStateChanged(auth, (u) => {
  clearListeners();
  state.user = u;
  if (!u) {
    state.diaryBlocks = [];
    state.notes = [];
    state.voiceClips = {};
    state.cfg = { ...DEFAULT_CONFIG };
    state.diaryUnlocked = false;
    applyTheme();
    render();
    return;
  }

  unsubs.push(onSnapshot(doc(db, 'configs', u.uid), (snap) => {
    if (snap.exists()) {
      const data = snap.data();
      state.cfg = { ...DEFAULT_CONFIG, ...data };
      if (typeof data.diaryDefaultFullDay === 'boolean') state.fullDay = data.diaryDefaultFullDay;
      applyTheme();
      if (!isTypingInEditor()) render();
    }
  }, (err) => handleFirestoreError(err, OperationType.GET, `configs/${u.uid}`)));

  unsubs.push(onSnapshot(query(collection(db, 'diaryBlocks'), where('ownerId', '==', u.uid)), (snap) => {
    state.diaryBlocks = snap.docs.map((d) => ({ ...d.data(), id: d.id }));
    if (!isTypingInEditor()) render();
  }, (err) => handleFirestoreError(err, OperationType.LIST, 'diaryBlocks')));

  unsubs.push(onSnapshot(query(collection(db, 'notes'), where('ownerId', '==', u.uid)), (snap) => {
    state.notes = snap.docs.map((d) => ({ ...d.data(), id: d.id }));
    if (!isTypingInEditor()) render();
  }, (err) => handleFirestoreError(err, OperationType.LIST, 'notes')));

  unsubs.push(onSnapshot(query(collection(db, 'voiceClips'), where('ownerId', '==', u.uid)), (snap) => {
    const m = {};
    snap.docs.forEach((d) => {
      const data = d.data();
      if (data.slot) m[data.slot] = { ...data, id: d.id };
    });
    state.voiceClips = m;
    if (!isTypingInEditor()) render();
  }, (err) => handleFirestoreError(err, OperationType.LIST, 'voiceClips')));

  render();
});

function isTypingInEditor() {
  const el = document.activeElement;
  if (!el) return false;
  return (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') && el.dataset?.preserveFocus === '1';
}

// ===== Firestore Writes =====
async function updateCfg(patch) {
  const u = await ensureSignedIn();
  if (!u) return false;
  const next = { ...state.cfg, ...patch, ownerId: u.uid, updatedAtMs: Date.now() };
  // Enforce rules bounds cleanly
  next.intervalMinutes = Math.max(5, Math.min(1440, Number(next.intervalMinutes) || 60));
  next.startHour = Math.max(0, Math.min(23, Math.floor(Number(next.startHour) || 0)));
  next.endHour = Math.max(0, Math.min(23, Math.floor(Number(next.endHour) || 0)));
  next.activeDaysMask = Math.max(1, Math.min(127, Number(next.activeDaysMask) || 0x7f));
  next.ttsRate = Math.max(0.5, Math.min(2.0, Number(next.ttsRate) || 0.96));
  next.ttsPitch = Math.max(0.5, Math.min(2.0, Number(next.ttsPitch) || 1.0));
  state.cfg = next;
  applyTheme();
  try {
    await setDoc(doc(db, 'configs', u.uid), next);
    return true;
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, `configs/${u.uid}`);
    showToast('Could not save settings');
    return false;
  }
}

async function saveDiaryBlock(block, deleteIds = []) {
  const u = await ensureSignedIn();
  if (!u) return false;
  const startSlot = Math.max(0, Math.min(95, Math.floor(Number(block.startSlot) || 0)));
  const maxSpan = Math.max(1, 96 - startSlot);
  const payload = {
    ownerId: u.uid,
    dateKey: block.dateKey,
    startSlot,
    spanSlots: Math.max(1, Math.min(maxSpan, Math.floor(Number(block.spanSlots) || 1))),
    englishText: (block.englishText || '').slice(0, 10000),
    originalTeluguText: (block.originalTeluguText || '').slice(0, 10000),
    sourceLang: (block.sourceLang || 'en').slice(0, 16),
    category: (block.category || 'Work').slice(0, 32),
    mood: (block.mood || '').slice(0, 24),
    linkedNoteId: (block.linkedNoteId || '').slice(0, 128),
    linkedTaskId: (block.linkedTaskId || '').slice(0, 128),
    updatedAtMs: Date.now(),
  };
  try {
    for (const delId of deleteIds) {
      await deleteDoc(doc(db, 'diaryBlocks', delId));
    }
    await setDoc(doc(db, 'diaryBlocks', block.id), payload);
    return true;
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, `diaryBlocks/${block.id}`);
    showToast('Could not save diary entry');
    return false;
  }
}

async function deleteDiaryBlock(blockId) {
  const u = await ensureSignedIn();
  if (!u) return;
  try {
    await deleteDoc(doc(db, 'diaryBlocks', blockId));
    showToast('Diary entry deleted');
    if (state.diaryDraft?.id === blockId) {
      state.diaryDraft = null;
      state.diaryActiveId = null;
    }
    render();
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, `diaryBlocks/${blockId}`);
  }
}

async function saveNote(note) {
  const u = await ensureSignedIn();
  if (!u) return false;
  const payload = {
    ownerId: u.uid,
    title: (note.title || '').slice(0, 300),
    body: (note.body || '').slice(0, 20000),
    transcript: (note.transcript || '').slice(0, 20000),
    originalTeluguText: (note.originalTeluguText || '').slice(0, 20000),
    transcriptLang: (note.transcriptLang || 'en').slice(0, 16),
    hasAudio: Boolean(note.hasAudio),
    audioDurationMs: Math.max(0, Math.floor(Number(note.audioDurationMs || 0))),
    isTask: Boolean(note.isTask),
    status: ['todo', 'in_progress', 'done'].includes(note.status) ? note.status : 'todo',
    priority: ['low', 'medium', 'high'].includes(note.priority) ? note.priority : 'medium',
    dueAtMs: Math.max(0, Math.floor(Number(note.dueAtMs || 0))),
    reminderAtMs: Math.max(0, Math.floor(Number(note.reminderAtMs || 0))),
    category: (note.category || 'Idea').slice(0, 32),
    project: (note.project || '').slice(0, 120),
    delegateTo: (note.delegateTo || '').slice(0, 120),
    isPinned: Boolean(note.isPinned),
    isArchived: Boolean(note.isArchived),
    isDeleted: Boolean(note.isDeleted),
    checklistJson: (note.checklistJson || '[]').slice(0, 20000),
    createdAtMs: Math.max(0, Math.floor(Number(note.createdAtMs || Date.now()))),
    updatedAtMs: Date.now(),
  };
  try {
    await setDoc(doc(db, 'notes', note.id), payload);
    return true;
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, `notes/${note.id}`);
    showToast('Could not save note');
    return false;
  }
}

async function saveVoiceClip(clip) {
  const u = await ensureSignedIn();
  if (!u) return;
  const id = `${u.uid}_${clip.slot}`;
  try {
    await setDoc(doc(db, 'voiceClips', id), {
      ownerId: u.uid,
      slot: clip.slot,
      mimeType: (clip.mimeType || 'audio/webm').slice(0, 64),
      durationSec: Math.max(0, Math.min(60, Number(clip.durationSec || 0))),
      sizeBytes: Math.max(0, Math.min(524288, Math.floor(Number(clip.sizeBytes || 0)))),
      audioBase64: clip.audioBase64,
      updatedAtMs: Date.now(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, `voiceClips/${id}`);
    showToast('Could not save voice clip');
  }
}

async function deleteVoiceClip(slot) {
  const u = await ensureSignedIn();
  if (!u) return;
  try {
    await deleteDoc(doc(db, 'voiceClips', `${u.uid}_${slot}`));
    showToast('Voice clip deleted');
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, `voiceClips/${u.uid}_${slot}`);
  }
}

// ===== Helpers & Derived State =====
function openTasksList() {
  return state.notes.filter((n) => n.isTask && n.status !== 'done' && !n.isDeleted && !n.isArchived);
}
function isPaused() {
  return !state.cfg.remindersEnabled || (state.cfg.pausedUntilMs || 0) > state.nowMs;
}
function countdownInfo() {
  const paused = isPaused();
  const nextMs = computeNextAlarmMs(state.cfg, state.nowMs);
  const rem = paused ? 0 : Math.max(0, nextMs - state.nowMs);
  const totalSec = Math.floor(rem / 1000);
  const h = Math.floor(totalSec / 3600);
  const m = Math.floor((totalSec % 3600) / 60);
  const s = totalSec % 60;
  const str = h > 0
    ? `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
    : `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  const frac = paused ? 0 : Math.max(0, Math.min(1, 1 - rem / ((state.cfg.intervalMinutes || 60) * 60000)));
  return { paused, nextMs, str, offset: RING_C * (1 - frac) };
}
function parseChecklist(n) {
  try { return JSON.parse(n?.checklistJson || '[]'); } catch (_) { return []; }
}
function dayBlocksFor(dateKey) {
  return state.diaryBlocks.filter((b) => b.dateKey === dateKey).sort((a, b) => a.startSlot - b.startSlot);
}
function openDiarySlot(slot, span = 1, existing = null) {
  clearTimeout(diaryDebounce);
  state.selectedSlot = slot;
  if (existing) {
    state.diaryActiveId = existing.id;
    state.diaryDraft = { ...existing };
    state.diarySnapshot = { ...existing };
    state.diarySaveState = 'saved';
  } else {
    state.diaryActiveId = null;
    state.diaryDraft = {
      id: `d_${state.selectedDate}_${slot}_${Date.now()}`,
      dateKey: state.selectedDate,
      startSlot: slot,
      spanSlots: Math.max(1, Math.min(96 - slot, span)),
      englishText: '',
      originalTeluguText: '',
      sourceLang: 'en',
      category: 'Work',
      mood: '',
      linkedNoteId: '',
      linkedTaskId: '',
    };
    state.diarySnapshot = null;
    state.diarySaveState = 'idle';
  }
}
function diaryOverlaps(draft) {
  if (!draft) return [];
  const e1 = Math.min(96, draft.startSlot + Math.max(1, draft.spanSlots));
  return dayBlocksFor(draft.dateKey).filter((b) => {
    if (b.id === draft.id) return false;
    const e2 = Math.min(96, b.startSlot + Math.max(1, b.spanSlots));
    return draft.startSlot < e2 && b.startSlot < e1;
  });
}
function setSavePillText(elId, stateName) {
  const el = document.getElementById(elId);
  if (!el) return;
  if (stateName === 'saving') {
    el.textContent = 'Saving…';
    el.style.background = 'var(--input-bg)';
    el.style.color = 'var(--warning)';
  } else if (stateName === 'saved') {
    el.textContent = 'Saved ✓';
    el.style.background = 'color-mix(in srgb, var(--success) 20%, transparent)';
    el.style.color = 'var(--success)';
  } else if (stateName === 'overlap') {
    el.textContent = 'Saved (trimmed)';
    el.style.background = 'color-mix(in srgb, var(--warning) 20%, transparent)';
    el.style.color = 'var(--warning)';
  } else {
    el.textContent = 'Auto-save';
    el.style.background = 'var(--input-bg)';
    el.style.color = 'var(--text-sec)';
  }
}

async function commitDiarySave(replaceOverlaps = false) {
  const d = state.diaryDraft;
  if (!d) return;
  const empty = !d.englishText?.trim() && !d.originalTeluguText?.trim() && !d.linkedNoteId;
  if (!state.diaryActiveId && empty) { state.diarySaveState = 'idle'; setSavePillText('diary-save-pill', 'idle'); return; }
  const hits = diaryOverlaps(d);
  let toSave = { ...d };
  if (!replaceOverlaps && hits.length) {
    const earliest = Math.min(...hits.filter((h) => h.startSlot > d.startSlot).map((h) => h.startSlot), 96);
    toSave.spanSlots = Math.max(1, Math.min(d.spanSlots, earliest - d.startSlot));
    state.diaryDraft.spanSlots = toSave.spanSlots;
  }
  state.diarySaveState = 'saving';
  setSavePillText('diary-save-pill', 'saving');
  const ok = await saveDiaryBlock(toSave, replaceOverlaps ? hits.map((h) => h.id) : []);
  if (ok) {
    state.diaryActiveId = toSave.id;
    state.diarySaveState = (!replaceOverlaps && hits.length) ? 'overlap' : 'saved';
  } else {
    state.diarySaveState = 'idle';
  }
  setSavePillText('diary-save-pill', state.diarySaveState);
  if (replaceOverlaps) render();
}

function scheduleDiarySave(immediate = false) {
  clearTimeout(diaryDebounce);
  if (immediate) { commitDiarySave(false); return; }
  state.diarySaveState = 'saving';
  setSavePillText('diary-save-pill', 'saving');
  diaryDebounce = setTimeout(() => commitDiarySave(false), 700);
}

async function commitNoteSave() {
  const n = state.noteDraft;
  if (!n) return;
  const empty = !n.title?.trim() && !n.body?.trim() && !n.transcript?.trim() && parseChecklist(n).length === 0;
  if (!state.noteActiveId && empty) { state.noteSaveState = 'idle'; setSavePillText('note-save-pill', 'idle'); return; }
  state.noteSaveState = 'saving';
  setSavePillText('note-save-pill', 'saving');
  const ok = await saveNote(n);
  if (ok) { state.noteActiveId = n.id; state.noteSaveState = 'saved'; }
  else state.noteSaveState = 'idle';
  setSavePillText('note-save-pill', state.noteSaveState);
}

function scheduleNoteSave(immediate = false) {
  clearTimeout(noteDebounce);
  if (immediate) { commitNoteSave(); return; }
  state.noteSaveState = 'saving';
  setSavePillText('note-save-pill', 'saving');
  noteDebounce = setTimeout(() => commitNoteSave(), 700);
}

function speakNow() {
  const openTasks = openTasksList();
  const text = buildSpeechText(state.cfg, Date.now(), openTasks);
  playAnnouncement(state.cfg, text, Date.now(), state.voiceClips, true);
  showToast('Playing announcement…');
}

function togglePause1h() {
  if (isPaused()) { updateCfg({ remindersEnabled: true, pausedUntilMs: 0 }); showToast('Reminders resumed'); }
  else { updateCfg({ remindersEnabled: true, pausedUntilMs: Date.now() + 3600000 }); showToast('Paused for 1 hour'); }
}

function handleAction(id) {
  if (['home', 'diary', 'notes', 'settings'].includes(id)) state.tab = id;
  else if (id === 'today') {
    const tk = todayKey();
    state.selectedDate = tk;
    state.selectedYear = dateFromKey(tk).getFullYear();
    openDiarySlot(currentSlotNow(), 1, null);
    state.tab = 'diary';
  } else if (id === 'new_note') {
    state.tab = 'notes';
    createNewNote(false);
  } else if (id === 'speak') speakNow();
  else if (id === 'pause1h') togglePause1h();
  else if (id === 'export') { state.tab = 'diary'; state.exportOpen = true; }
  else if (id === 'mini') state.miniOpen = !state.miniOpen;
  else if (id === 'toggle24') state.fullDay = !state.fullDay;
  else if (id === 'shortcuts') state.shortcutsOpen = true;
  state.paletteOpen = false;
  render();
}

function createNewNote(isTask = false) {
  clearTimeout(noteDebounce);
  state.noteActiveId = null;
  state.noteDraft = {
    id: `n_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
    title: '', body: '', transcript: '', originalTeluguText: '', transcriptLang: 'en',
    hasAudio: false, audioDurationMs: 0, isTask, status: 'todo', priority: 'medium',
    dueAtMs: 0, reminderAtMs: 0, category: isTask ? 'Follow-up' : 'Idea',
    project: '', delegateTo: '', isPinned: false, isArchived: false, isDeleted: false,
    checklistJson: '[]', createdAtMs: Date.now(), updatedAtMs: Date.now(),
  };
  state.noteSnapshot = null;
  state.noteSaveState = 'idle';
}

// ===== 1-Second Ticker (Updates ring/clock without wiping focus) =====
setInterval(() => {
  state.nowMs = Date.now();
  const cd = countdownInfo();
  const cdEl = document.getElementById('hf-cd-text');
  const cdSub = document.getElementById('hf-cd-sub');
  const ringEl = document.getElementById('hf-cd-ring');
  const miniEl = document.getElementById('hf-mini-cd');
  if (cdEl) cdEl.textContent = cd.paused ? 'PAUSED' : cd.str;
  if (cdSub) cdSub.textContent = cd.paused ? 'Tap Active to resume' : `at ${new Date(cd.nextMs).toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })}`;
  if (ringEl) ringEl.style.strokeDashoffset = String(cd.offset);
  if (miniEl) miniEl.textContent = cd.paused ? 'PAUSED' : cd.str;

  // Browser scheduled announcement runner
  if (!cd.paused && state.cfg.announceTarget !== 'phone') {
    const d = new Date(state.nowMs);
    const minStamp = `${todayKey()}_${d.getHours()}:${d.getMinutes()}`;
    if (lastFiredMin !== minStamp) {
      const interval = Math.max(5, state.cfg.intervalMinutes || 60);
      const curMin = d.getHours() * 60 + d.getMinutes();
      const startMin = (state.cfg.startHour ?? 9) * 60 + (state.cfg.startMinute ?? 0);
      const endMin = (state.cfg.endHour ?? 21) * 60 + (state.cfg.endMinute ?? 0);
      const dow = d.getDay();
      const bit = dow === 0 ? 6 : dow - 1;
      const dayOk = Boolean((state.cfg.activeDaysMask ?? 0x7f) & (1 << bit));
      const inWin = curMin >= startMin && curMin <= endMin;
      const onInt = state.cfg.alignToHour
        ? (d.getMinutes() % Math.min(60, interval) === 0 && (interval < 60 || (((d.getHours() - (state.cfg.startHour ?? 9)) % (interval / 60)) === 0)))
        : false;
      if (dayOk && inWin && onInt && d.getSeconds() < 5) {
        lastFiredMin = minStamp;
        const text = buildSpeechText(state.cfg, state.nowMs, openTasksList());
        showWebNotification('HourFlow Reminder', text);
        playAnnouncement(state.cfg, text, state.nowMs, state.voiceClips, false);
      }
    }
  }
}, 1000);

// ===== Global Shortcuts =====
window.addEventListener('keydown', (e) => {
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
    e.preventDefault();
    state.paletteOpen = !state.paletteOpen;
    state.paletteQuery = '';
    render();
    setTimeout(() => document.getElementById('hf-pal-input')?.focus(), 20);
    return;
  }
  if (e.key === 'Escape') {
    state.paletteOpen = false;
    state.exportOpen = false;
    state.shortcutsOpen = false;
    state.pinSetupOpen = false;
    state.showPickNote = false;
    render();
    return;
  }
  const tag = document.activeElement?.tagName;
  if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return;
  const k = e.key.toLowerCase();
  if (k === 'h') handleAction('home');
  else if (k === 'd') handleAction('diary');
  else if (k === 'n') handleAction('notes');
  else if (k === 's') handleAction('settings');
  else if (k === 't') handleAction('today');
  else if (k === 'c') handleAction('new_note');
  else if (k === 'p') handleAction('pause1h');
  else if (k === '?') { state.shortcutsOpen = true; render(); }
  else if (k === '/') {
    e.preventDefault();
    state.tab = 'notes';
    render();
    setTimeout(() => document.getElementById('hf-note-search')?.focus(), 40);
  }
});

// ===== View Renderers =====
function renderHome() {
  const cd = countdownInfo();
  const openTasks = openTasksList();
  const quickSlot = currentSlotNow();
  const modeLabel = state.cfg.voiceMode === 'clock_pack' ? 'MY HOURLY CLIPS' : state.cfg.voiceMode === 'phrase_plus_time' ? 'MY CLIP + TIME' : 'SPOKEN ANNOUNCEMENT';
  const speechPreview = buildSpeechText(state.cfg, cd.nextMs || state.nowMs, openTasks);

  return `
  <div class="home-grid">
    <div class="glass-strong card-pad col" style="align-items:center;text-align:center;gap:12px;">
      <div class="row" style="width:100%;justify-content:space-between;">
        <span class="eyebrow">Next Reminder</span>
        <button class="pill ${cd.paused ? 'btn-warn' : 'btn-success'}" data-act="toggle-pause">${cd.paused ? 'PAUSED' : 'ACTIVE'}</button>
      </div>
      <div class="ring-wrap">
        <svg class="ring-svg" width="210" height="210" viewBox="0 0 210 210">
          <circle cx="105" cy="105" r="86" fill="none" stroke="rgba(255,255,255,0.12)" stroke-width="10"/>
          <circle id="hf-cd-ring" cx="105" cy="105" r="86" fill="none" stroke="var(--accent)" stroke-width="10" stroke-linecap="round"
            stroke-dasharray="${RING_C}" stroke-dashoffset="${cd.offset}" transform="rotate(-90 105 105)" style="transition:stroke-dashoffset 0.6s ease"/>
        </svg>
        <div class="ring-center">
          <div id="hf-cd-text" class="tabular" style="font-size:34px;font-weight:800;letter-spacing:-0.03em;">${cd.paused ? 'PAUSED' : cd.str}</div>
          <div id="hf-cd-sub" class="muted" style="font-size:12px;">${cd.paused ? 'Tap Active to resume' : `at ${new Date(cd.nextMs).toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })}`}</div>
        </div>
      </div>
      <div class="glass" style="width:100%;padding:10px 14px;border-radius:16px;">
        <div class="eyebrow" style="display:flex;align-items:center;justify-content:center;gap:5px;margin-bottom:4px;color:var(--accent);">
          ${svgIcon('volume', 12)} ${modeLabel}
        </div>
        <div style="font-size:13.5px;">"${esc(speechPreview)}"</div>
      </div>
      <div class="row" style="width:100%;">
        <button class="btn btn-accent grow" data-act="speak-now">${svgIcon('play', 15)} Speak Now</button>
        <button class="btn grow" data-act="toggle-pause">${svgIcon(cd.paused ? 'play' : 'pause', 15)} ${cd.paused ? 'Resume' : 'Pause 1h'}</button>
      </div>
      <div class="row" style="width:100%;gap:6px;">
        ${[['phone', 'Phone', 'smartphone'], ['laptop', 'Laptop', 'laptop'], ['both', 'Both', 'layers']].map(([id, lbl, ic]) =>
          `<button class="chip grow ${state.cfg.announceTarget === id ? 'active' : ''}" style="justify-content:center;" data-target="${id}">${svgIcon(ic, 12)} ${lbl}</button>`
        ).join('')}
      </div>
    </div>

    <div class="col" style="gap:14px;">
      <div class="glass card-pad col" style="gap:10px;">
        <div class="row" style="justify-content:space-between;">
          <div>
            <div class="eyebrow">Current 15-Min Slot</div>
            <div style="font-weight:800;font-size:16px;">${formatRange(quickSlot, 1)}</div>
          </div>
          <button class="btn btn-sm" data-act="open-diary-now">${svgIcon('calendar', 13)} Open Diary</button>
        </div>
        <div class="row">
          <input id="hf-quick-input" data-preserve-focus="1" class="input" placeholder="Quick log what you're working on right now…" value="${esc(state.quickText)}" />
          <button class="btn btn-accent" data-act="quick-log">${svgIcon('plus', 15)} Log</button>
        </div>
      </div>

      <div class="glass card-pad col" style="gap:10px;">
        <div class="row" style="justify-content:space-between;">
          <div style="font-weight:800;font-size:15px;display:flex;align-items:center;gap:6px;">
            <span style="color:var(--accent);display:flex;">${svgIcon('checkCircle', 16)}</span> Open Tasks (${openTasks.length})
          </div>
          <button class="btn btn-sm" data-tab="notes">View All</button>
        </div>
        ${openTasks.slice(0, 5).map((t) => `
          <div class="row" style="padding:8px 10px;border-radius:12px;background:var(--input-bg);">
            <button style="border:none;background:transparent;cursor:pointer;color:var(--text-muted);padding:0;display:flex;" data-task-done="${esc(t.id)}">${svgIcon('checkCircle', 16)}</button>
            <span class="grow" style="font-size:13px;">${esc(t.title || (t.body || '').slice(0, 48))}</span>
            <span class="pill pill-static" style="font-size:10px;background:rgba(255,255,255,0.08);color:${t.priority === 'high' ? 'var(--danger)' : 'var(--text-sec)'};">${esc(t.priority)}</span>
          </div>
        `).join('')}
        ${openTasks.length ? '' : `<div class="muted" style="font-size:13px;padding:8px 2px;">${state.user ? 'All caught up! Add a task in Notes or promote a Diary block.' : 'Sign in with Google above to sync your schedule, Diary, Notes, and Voice Studio across devices.'}</div>`}
      </div>

      <div class="glass card-pad row" style="justify-content:space-between;flex-wrap:wrap;gap:10px;">
        <div class="row" style="gap:6px;font-size:12.5px;">
          <span style="color:var(--accent);display:flex;">${svgIcon('clock', 15)}</span>
          <span>Active window: <strong>${state.cfg.startHour}:00 – ${state.cfg.endHour}:00</strong> • Every <strong>${state.cfg.intervalMinutes} min</strong></span>
        </div>
        <button class="btn btn-sm" data-act="open-export">Export Diary</button>
      </div>
    </div>
  </div>`;
}

function renderPinGate(title, subtitle, mode = 'unlock') {
  return `
  <div class="glass-strong card-pad col" style="max-width:340px;margin:32px auto;align-items:center;text-align:center;gap:12px;">
    <span style="color:var(--accent);display:flex;">${svgIcon('lock', 28)}</span>
    <div style="font-weight:800;font-size:18px;">${esc(title)}</div>
    <div class="muted" style="font-size:12.5px;">${esc(subtitle)}</div>
    <input id="hf-pin-input" type="password" inputmode="numeric" maxlength="6" class="input" style="text-align:center;font-size:22px;letter-spacing:0.35em;" placeholder="••••" />
    ${state.pinError ? `<div style="color:var(--danger);font-size:12px;">${esc(state.pinError)}</div>` : ''}
    <div class="row" style="width:100%;">
      ${mode === 'setup' ? `<button class="btn grow" data-act="pin-cancel">Cancel</button>` : ''}
      <button class="btn btn-accent grow" data-act="${mode === 'setup' ? 'pin-save' : 'pin-unlock'}">${mode === 'setup' ? 'Save PIN' : 'Unlock'}</button>
    </div>
  </div>`;
}

function renderDiary() {
  if (state.cfg.diaryLockEnabled && !state.diaryUnlocked) {
    return renderPinGate('Diary is Locked', 'Enter your 4-digit PIN to view your timeline', 'unlock');
  }
  const todayStr = todayKey();
  const nowSlot = currentSlotNow();
  const dayBlocks = dayBlocksFor(state.selectedDate);
  if (!state.diaryDraft) openDiarySlot(state.selectedSlot, 1, dayBlocks.find((b) => state.selectedSlot >= b.startSlot && state.selectedSlot < b.startSlot + Math.max(1, b.spanSlots)) || null);

  const yearCounts = {};
  const cats = {};
  const daysSet = new Set();
  let yrSlots = 0;
  for (const b of state.diaryBlocks) {
    if (!b.dateKey.startsWith(`${state.selectedYear}-`)) continue;
    const sp = Math.max(1, b.spanSlots || 1);
    yearCounts[b.dateKey] = (yearCounts[b.dateKey] || 0) + sp;
    daysSet.add(b.dateKey);
    yrSlots += sp;
    cats[b.category || 'Work'] = (cats[b.category || 'Work'] || 0) + sp;
  }
  const topCat = Object.entries(cats).sort((a, b) => b[1] - a[1])[0]?.[0] || '—';

  const heatmapHtml = Array.from({ length: 12 }, (_, m) => {
    const first = new Date(state.selectedYear, m, 1, 12);
    const dim = new Date(state.selectedYear, m + 1, 0).getDate();
    const lead = first.getDay();
    const mName = first.toLocaleString(undefined, { month: 'short' });
    const cells = [
      ...Array.from({ length: lead }, () => `<div></div>`),
      ...Array.from({ length: dim }, (_, i) => {
        const d = i + 1;
        const dk = keyFromDate(new Date(state.selectedYear, m, d, 12));
        const cnt = yearCounts[dk] || 0;
        const pct = cnt === 0 ? 0 : cnt <= 4 ? 35 : cnt <= 12 ? 65 : 92;
        const style = cnt > 0 ? `background:color-mix(in srgb,var(--accent) ${pct}%,transparent);color:${cnt >= 5 ? '#fff' : 'var(--text)'};` : '';
        return `<button class="hm-cell ${dk === todayStr ? 'today' : ''} ${dk === state.selectedDate ? 'selected' : ''}" style="${style}" title="${dk}: ${(cnt * 0.25).toFixed(2)}h" data-date="${dk}">${d}</button>`;
      }),
    ].join('');
    return `<div class="hm-month"><div class="eyebrow" style="margin-bottom:4px;">${mName}</div><div class="hm-grid">${cells}</div></div>`;
  }).join('');

  const startS = state.fullDay ? 0 : 24;
  const endS = state.fullDay ? 96 : 88;
  const covered = new Array(96).fill(false);
  const byStart = {};
  for (const b of dayBlocks) {
    byStart[b.startSlot] = b;
    for (let s = b.startSlot; s < Math.min(96, b.startSlot + Math.max(1, b.spanSlots)); s++) covered[s] = true;
  }
  const dayTotalSlots = dayBlocks.reduce((a, b) => a + Math.max(1, b.spanSlots || 1), 0);
  const loDrag = state.dragStart !== null && state.dragEnd !== null ? Math.min(state.dragStart, state.dragEnd) : -1;
  const hiDrag = state.dragStart !== null && state.dragEnd !== null ? Math.max(state.dragStart, state.dragEnd) : -1;

  let lastHr = -1;
  let timelineHtml = '';
  for (let s = startS; s < endS; s++) {
    const b = byStart[s];
    if (state.filledOnly && !b) continue;
    const hr = Math.floor(s / 4);
    if (hr !== lastHr) {
      lastHr = hr;
      const h12 = hr % 12 || 12;
      timelineHtml += `<div class="hour-divider">${h12}:00 ${hr < 12 ? 'AM' : 'PM'}</div>`;
    }
    if (b) {
      const cHex = categoryColor(b.category);
      const isAct = state.diaryDraft?.id === b.id;
      timelineHtml += `
        <div class="slot-card ${isAct ? 'active' : ''}" data-open-block="${esc(b.id)}">
          <div class="slot-stripe" style="background:${cHex};"></div>
          <div style="padding:9px 11px;min-width:0;flex:1;">
            <div class="row" style="justify-content:space-between;font-size:11px;margin-bottom:3px;">
              <strong style="color:${cHex};">${formatRange(b.startSlot, b.spanSlots)} • ${formatDurationSlots(b.spanSlots)}</strong>
              <span class="muted">${esc(b.category)}${b.mood ? ` • ${esc(b.mood)}` : ''}</span>
            </div>
            <div style="font-size:13px;line-height:1.4;white-space:pre-wrap;">${esc((b.englishText || '').slice(0, 260))}</div>
            ${b.originalTeluguText ? `<div class="muted" style="font-size:11px;font-style:italic;margin-top:3px;">TE: ${esc(b.originalTeluguText.slice(0, 140))}</div>` : ''}
          </div>
        </div>`;
    } else if (!covered[s]) {
      const isNow = state.selectedDate === todayStr && s === nowSlot;
      const inDrag = loDrag >= 0 && s >= loDrag && s <= hiDrag;
      timelineHtml += `
        <div class="slot-row ${isNow ? 'now' : ''} ${inDrag ? 'drag-sel' : ''}" data-slot="${s}">
          <span class="tabular muted" style="font-size:11.5px;width:68px;">${formatSlot(s)}</span>
          <span class="muted" style="font-size:11.5px;">${isNow ? '• NOW — click or drag to log' : '+ Write or drag to merge'}</span>
        </div>`;
    }
  }
  if (!timelineHtml && state.filledOnly) {
    timelineHtml = `<div class="muted" style="padding:28px;text-align:center;font-size:13px;">No entries logged for this day yet.</div>`;
  }

  const d = state.diaryDraft;
  const ov = diaryOverlaps(d);
  const hasCloudKey = Boolean(state.localKeys.gemini || state.localKeys.openai);

  const editorHtml = d ? `
    <div class="glass-strong card-pad sticky-panel col" style="gap:9px;">
      <div class="row" style="justify-content:space-between;">
        <div>
          <div class="eyebrow">${esc(d.dateKey)}</div>
          <div style="font-weight:800;font-size:15px;">${formatRange(d.startSlot, d.spanSlots)} (${formatDurationSlots(d.spanSlots)})</div>
        </div>
        <span id="diary-save-pill" class="pill pill-static" style="background:${state.diarySaveState === 'saved' ? 'color-mix(in srgb,var(--success) 20%,transparent)' : 'var(--input-bg)'};color:${state.diarySaveState === 'saved' ? 'var(--success)' : state.diarySaveState === 'saving' ? 'var(--warning)' : 'var(--text-sec)'};">
          ${state.diarySaveState === 'saving' ? 'Saving…' : state.diarySaveState === 'saved' ? 'Saved ✓' : state.diarySaveState === 'overlap' ? 'Saved (trimmed)' : 'Auto-save'}
        </span>
      </div>

      ${ov.length ? `
        <div class="glass row" style="padding:8px 10px;border-color:var(--warning);font-size:12px;justify-content:space-between;flex-wrap:wrap;">
          <span style="color:var(--warning);">Overlaps ${ov.length} existing block(s).</span>
          <button class="btn btn-sm btn-warn" data-act="diary-replace-overlaps">Replace</button>
        </div>` : ''}

      <div class="row" style="gap:6px;">
        <span class="eyebrow" style="margin-right:4px;">Span:</span>
        ${[[1, '15m'], [2, '30m'], [4, '1h'], [8, '2h']].map(([sp, lbl]) =>
          `<button class="chip ${d.spanSlots === sp ? 'active' : ''}" data-diary-span="${sp}">${lbl}</button>`
        ).join('')}
      </div>

      <textarea id="hf-diary-en" data-preserve-focus="1" class="textarea" rows="4" placeholder="What happened in this slot? Auto-saves as you type…">${esc(d.englishText)}</textarea>
      ${(d.originalTeluguText || state.diaryDictLang === 'te-IN') ? `
        <div class="eyebrow">Original Telugu</div>
        <textarea id="hf-diary-te" data-preserve-focus="1" class="textarea" style="min-height:52px;font-size:12px;color:var(--text-sec);" placeholder="Original Telugu transcript preserved here…">${esc(d.originalTeluguText)}</textarea>` : ''}

      <div class="row-wrap">
        ${[['auto', 'Auto'], ['te-IN', 'TE'], ['en-IN', 'EN']].map(([code, lbl]) =>
          `<button class="chip ${state.diaryDictLang === code ? 'active' : ''}" data-diary-lang="${code}">${lbl}</button>`
        ).join('')}
        <button class="btn btn-sm grow ${state.diaryDictStatus ? 'btn-danger' : 'btn-accent'}" data-act="diary-dictate">${svgIcon('mic', 13)} ${esc(state.diaryDictStatus || 'Dictate → EN')}</button>
      </div>
      ${hasCloudKey ? `<button class="btn btn-sm ${state.diaryAiRec ? 'btn-danger' : ''}" data-act="diary-ai-audio">${svgIcon('lang', 13)} ${state.diaryAiRec ? 'Stop & Convert → English' : 'Record Audio → AI English (Tenglish)'}</button>` : ''}

      <div class="eyebrow" style="margin-top:2px;">Category</div>
      <div class="row-wrap">${DIARY_CATEGORIES.map((c) =>
        `<button class="chip ${d.category === c.name ? 'active' : ''}" style="${d.category === c.name ? `background:${c.color};color:#061224;` : ''}" data-diary-cat="${c.name}">${c.name}</button>`
      ).join('')}</div>

      <div class="eyebrow" style="margin-top:2px;">Mood</div>
      <div class="row-wrap">${MOODS.map((m) =>
        `<button class="chip ${d.mood === m.name ? 'active' : ''}" style="${d.mood === m.name ? `background:${m.color};color:#061224;` : ''}" data-diary-mood="${m.name}">${m.name}</button>`
      ).join('')}</div>

      <div class="row-wrap" style="margin-top:4px;">
        <button class="btn btn-sm grow" data-act="diary-pick-note">${svgIcon('note', 13)} Pick Note</button>
        <button class="btn btn-sm grow" data-act="diary-promote">${svgIcon('checkCircle', 13)} → Task</button>
      </div>
      ${state.showPickNote ? `
        <div class="glass col" style="padding:8px;max-height:150px;overflow-y:auto;gap:4px;">
          ${state.notes.filter((n) => !n.isDeleted).slice(0, 12).map((n) =>
            `<button class="palette-item" style="font-size:12px;padding:6px 8px;" data-pick-note-id="${esc(n.id)}">${esc(n.title || (n.body || '').slice(0, 40) || 'Untitled')}</button>`
          ).join('') || `<div class="muted" style="font-size:12px;padding:6px;">No notes yet</div>`}
        </div>` : ''}

      <div class="row" style="margin-top:4px;">
        ${state.diarySnapshot ? `<button class="btn btn-sm" data-act="diary-revert">${svgIcon('undo', 13)} Revert</button>` : ''}
        <div class="grow"></div>
        ${state.diaryActiveId ? `<button class="btn btn-sm btn-danger" data-act="diary-delete">${svgIcon('trash', 13)} Delete</button>` : ''}
      </div>
    </div>` : '';

  return `
  <div class="diary-grid">
    <div class="glass card-pad-sm sticky-panel col">
      <div class="row" style="justify-content:space-between;">
        <button class="btn btn-sm" data-year-delta="-1">${svgIcon('chevLeft', 14)}</button>
        <span style="font-weight:800;font-size:16px;">${state.selectedYear}</span>
        <button class="btn btn-sm" data-year-delta="1">${svgIcon('chevRight', 14)}</button>
      </div>
      <div class="row" style="gap:6px;">
        <div class="glass grow" style="padding:8px;text-align:center;border-radius:12px;"><div style="font-weight:800;color:var(--accent);font-size:15px;">${daysSet.size}</div><div class="muted" style="font-size:10px;">Days</div></div>
        <div class="glass grow" style="padding:8px;text-align:center;border-radius:12px;"><div style="font-weight:800;color:var(--accent);font-size:15px;">${(yrSlots * 0.25).toFixed(1)}h</div><div class="muted" style="font-size:10px;">Logged</div></div>
        <div class="glass grow" style="padding:8px;text-align:center;border-radius:12px;"><div style="font-weight:800;color:var(--accent-2);font-size:13px;">${esc(topCat)}</div><div class="muted" style="font-size:10px;">Focus</div></div>
      </div>
      <div class="row-wrap">
        <button class="btn btn-sm btn-accent grow" data-act="diary-today">Today</button>
        <button class="btn btn-sm grow" data-act="diary-yest">Yesterday</button>
        <button class="btn btn-sm grow" data-act="open-export">${svgIcon('download', 13)} Export</button>
        ${state.cfg.diaryLockEnabled ? `<button class="btn btn-sm btn-icon" data-act="diary-lock" title="Lock Diary">${svgIcon('lock', 13)}</button>` : ''}
      </div>
      <div style="max-height:460px;overflow-y:auto;padding-right:2px;">${heatmapHtml}</div>
    </div>

    <div class="glass card-pad-sm col">
      <div class="row" style="justify-content:space-between;flex-wrap:wrap;">
        <div class="row" style="gap:6px;">
          <button class="btn btn-sm btn-icon" data-day-delta="-1">${svgIcon('chevLeft', 15)}</button>
          <div>
            <div style="font-weight:800;font-size:15px;">${state.selectedDate === todayStr ? 'Today • ' : ''}${formatReadableDate(state.selectedDate)}</div>
            <div class="muted" style="font-size:11px;">${dayBlocks.length} entries • ${(dayTotalSlots * 0.25).toFixed(2)} hrs • Drag slots to merge</div>
          </div>
          <button class="btn btn-sm btn-icon" data-day-delta="1">${svgIcon('chevRight', 15)}</button>
        </div>
        <div class="row">
          <button class="chip ${state.fullDay ? 'active' : ''}" data-act="toggle-24h">${state.fullDay ? '24h (96)' : '6a–10p'}</button>
          <button class="chip ${state.filledOnly ? 'active' : ''}" data-act="toggle-filled">${state.filledOnly ? 'Filled' : 'All'}</button>
        </div>
      </div>
      <div class="timeline-scroll" id="hf-timeline">${timelineHtml}</div>
    </div>

    ${editorHtml}
  </div>`;
}

function renderNotes() {
  const q = state.noteQuery.trim().toLowerCase();
  const todayStr = new Date().toDateString();
  const now = Date.now();
  const filtered = state.notes
    .filter((n) => {
      if (state.noteFilter === 'Trash') return Boolean(n.isDeleted);
      if (n.isDeleted) return false;
      if (state.noteFilter === 'Archived') return Boolean(n.isArchived);
      if (n.isArchived) return false;
      if (state.noteFilter === 'Open Tasks') return n.isTask && n.status !== 'done';
      if (state.noteFilter === 'Overdue') return n.isTask && n.status !== 'done' && n.dueAtMs > 0 && n.dueAtMs < now;
      if (state.noteFilter === 'High') return n.isTask && n.priority === 'high' && n.status !== 'done';
      if (state.noteFilter === 'Today') return new Date(n.createdAtMs || n.updatedAtMs).toDateString() === todayStr;
      if (state.noteFilter === 'Done') return n.isTask && n.status === 'done';
      return true;
    })
    .filter((n) => !q || `${n.title} ${n.body} ${n.transcript} ${n.originalTeluguText} ${n.category} ${n.project} ${n.delegateTo}`.toLowerCase().includes(q))
    .sort((a, b) => (b.isPinned ? 1 : 0) - (a.isPinned ? 1 : 0) || (b.updatedAtMs || 0) - (a.updatedAtMs || 0));

  const renderCard = (n) => `
    <div class="note-card ${state.noteDraft?.id === n.id ? 'active' : ''}" ${state.kanban ? 'draggable="true"' : ''} data-note-card="${esc(n.id)}">
      <div class="row" style="gap:6px;margin-bottom:4px;">
        ${n.isTask ? `<button style="border:none;background:transparent;padding:0;cursor:pointer;color:${n.status === 'done' ? 'var(--success)' : 'var(--text-muted)'};display:flex;" data-note-check="${esc(n.id)}">${svgIcon(n.status === 'done' ? 'checkCircle' : 'circle', 17)}</button>` : ''}
        ${n.isPinned ? `<span style="color:var(--warning);display:flex;">${svgIcon('pin', 12)}</span>` : ''}
        <span class="grow" style="font-weight:700;font-size:13.5px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;${n.isTask && n.status === 'done' ? 'text-decoration:line-through;' : ''}">
          ${esc(n.title || (n.body || '').split('\n')[0]?.slice(0, 46) || (n.transcript || '').slice(0, 46) || 'Untitled')}
        </span>
        ${n.isTask ? `<span class="pill pill-static" style="font-size:9.5px;background:${n.priority === 'high' ? 'rgba(251,113,133,0.2)' : 'rgba(255,255,255,0.08)'};color:${n.priority === 'high' ? 'var(--danger)' : 'var(--text-sec)'};">${esc(n.priority)}</span>` : ''}
      </div>
      ${(n.body || n.transcript) ? `<div class="sec" style="font-size:12px;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;">${esc(n.body || n.transcript)}</div>` : ''}
      ${n.originalTeluguText ? `<div class="muted" style="font-size:10.5px;font-style:italic;margin-top:3px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">TE: ${esc(n.originalTeluguText)}</div>` : ''}
      <div class="row" style="margin-top:6px;font-size:10.5px;color:var(--text-muted);">
        <span style="color:var(--accent);font-weight:700;">${esc(n.category)}</span>
        ${n.project ? `<span>• ${esc(n.project)}</span>` : ''}
        ${n.isDeleted ? `<button class="btn btn-sm" style="margin-left:auto;" data-note-restore="${esc(n.id)}">Restore</button>` : ''}
      </div>
    </div>`;

  const d = state.noteDraft;
  const checklist = d ? parseChecklist(d) : [];
  const hasCloudKey = Boolean(state.localKeys.gemini || state.localKeys.openai);

  const listOrKanban = state.kanban
    ? `<div class="kanban">${[['todo', 'To Do'], ['in_progress', 'In Progress'], ['done', 'Done']].map(([st, lbl]) => {
        const items = filtered.filter((n) => (n.isTask ? n.status === st : st === 'todo'));
        return `<div class="glass kanban-col" data-kanban-col="${st}">
          <div class="row" style="justify-content:space-between;margin-bottom:8px;">
            <span style="font-weight:800;font-size:13px;">${lbl}</span>
            <span class="pill pill-static" style="background:var(--input-bg);color:var(--accent);">${items.length}</span>
          </div>
          ${items.map(renderCard).join('')}
        </div>`;
      }).join('')}</div>`
    : `<div style="max-height:calc(100dvh - 190px);overflow-y:auto;">${filtered.map(renderCard).join('') || `<div class="muted" style="padding:28px;text-align:center;font-size:13px;">No matching items — click + Note or + Task.</div>`}</div>`;

  const editorHtml = (!state.kanban && d) ? `
    <div class="glass-strong card-pad sticky-panel col" style="gap:9px;">
      <div class="row" style="justify-content:space-between;">
        <span style="font-weight:800;font-size:16px;">${state.noteActiveId ? 'Edit Item' : 'New Item'}</span>
        <div class="row" style="gap:6px;">
          <span id="note-save-pill" class="pill pill-static" style="background:${state.noteSaveState === 'saved' ? 'color-mix(in srgb,var(--success) 20%,transparent)' : 'var(--input-bg)'};color:${state.noteSaveState === 'saved' ? 'var(--success)' : state.noteSaveState === 'saving' ? 'var(--warning)' : 'var(--text-sec)'};">
            ${state.noteSaveState === 'saving' ? 'Saving…' : state.noteSaveState === 'saved' ? 'Saved ✓' : 'Auto-save'}
          </span>
          <button class="btn btn-icon btn-sm ${d.isPinned ? 'btn-warn' : ''}" data-act="note-pin" title="Pin">${svgIcon('pin', 13)}</button>
        </div>
      </div>

      <input id="hf-note-title" data-preserve-focus="1" class="input" style="font-weight:700;" placeholder="Title (optional)" value="${esc(d.title)}" />
      <textarea id="hf-note-body" data-preserve-focus="1" class="textarea" rows="3" placeholder="Notes, meeting points, or action items…">${esc(d.body)}</textarea>

      <div class="eyebrow">Transcript (English • Auto-translates Telugu)</div>
      <textarea id="hf-note-tr" data-preserve-focus="1" class="textarea" rows="2" placeholder="Dictate in English or Telugu…">${esc(d.transcript)}</textarea>
      ${(d.originalTeluguText || state.noteDictLang === 'te-IN') ? `<textarea id="hf-note-te" data-preserve-focus="1" class="textarea" style="min-height:46px;font-size:12px;color:var(--text-sec);" placeholder="Original Telugu transcript…">${esc(d.originalTeluguText)}</textarea>` : ''}

      <div class="row-wrap">
        ${[['auto', 'Auto'], ['te-IN', 'TE'], ['en-IN', 'EN']].map(([code, lbl]) =>
          `<button class="chip ${state.noteDictLang === code ? 'active' : ''}" data-note-lang="${code}">${lbl}</button>`
        ).join('')}
        <button class="btn btn-sm grow ${state.noteDictStatus ? 'btn-danger' : 'btn-accent'}" data-act="note-dictate">${svgIcon('mic', 13)} ${esc(state.noteDictStatus || 'Dictate → EN')}</button>
      </div>
      ${hasCloudKey ? `<button class="btn btn-sm ${state.noteAiRec ? 'btn-danger' : ''}" data-act="note-ai-audio">${svgIcon('lang', 13)} ${state.noteAiRec ? 'Stop & Convert → English' : 'Record Audio → AI English (Tenglish)'}</button>` : ''}

      <div class="row" style="gap:6px;">
        <button class="chip grow ${d.isTask ? 'active' : ''}" style="justify-content:center;" data-act="note-toggle-task">${d.isTask ? 'Actionable Task ✓' : 'Convert to Task'}</button>
        ${d.isTask ? `
          <select id="hf-note-status" class="select" style="width:auto;padding:6px 10px;font-size:12px;">
            <option value="todo" ${d.status === 'todo' ? 'selected' : ''}>To Do</option>
            <option value="in_progress" ${d.status === 'in_progress' ? 'selected' : ''}>In Progress</option>
            <option value="done" ${d.status === 'done' ? 'selected' : ''}>Done</option>
          </select>
          <select id="hf-note-prio" class="select" style="width:auto;padding:6px 10px;font-size:12px;">
            <option value="low" ${d.priority === 'low' ? 'selected' : ''}>Low</option>
            <option value="medium" ${d.priority === 'medium' ? 'selected' : ''}>Medium</option>
            <option value="high" ${d.priority === 'high' ? 'selected' : ''}>High</option>
          </select>` : ''}
      </div>

      <div class="row-wrap">${NOTE_CATEGORIES.map((c) =>
        `<button class="chip ${d.category === c ? 'active' : ''}" data-note-cat="${c}">${c}</button>`
      ).join('')}</div>

      <div class="row" style="gap:6px;">
        <input id="hf-note-proj" data-preserve-focus="1" class="input" style="font-size:12px;padding:7px 10px;" placeholder="Project / Tag" value="${esc(d.project)}" />
        <input id="hf-note-del" data-preserve-focus="1" class="input" style="font-size:12px;padding:7px 10px;" placeholder="Delegate to" value="${esc(d.delegateTo)}" />
      </div>

      <div class="eyebrow">Checklist</div>
      ${checklist.map((item, idx) => `
        <div class="row" style="gap:6px;">
          <input type="checkbox" ${item.done ? 'checked' : ''} data-chk-toggle="${idx}" />
          <span class="grow" style="font-size:12.5px;${item.done ? 'text-decoration:line-through;color:var(--text-muted);' : ''}">${esc(item.text)}</span>
          <button style="border:none;background:transparent;color:var(--danger);cursor:pointer;display:flex;" data-chk-del="${idx}">${svgIcon('x', 13)}</button>
        </div>`).join('')}
      <div class="row" style="gap:6px;">
        <input id="hf-chk-new" data-preserve-focus="1" class="input" style="font-size:12px;padding:7px 10px;" placeholder="Add checklist item…" value="${esc(state.newCheckText)}" />
        <button class="btn btn-sm" data-act="chk-add">${svgIcon('plus', 13)}</button>
      </div>

      <div class="row-wrap" style="margin-top:4px;">
        <button class="btn btn-sm" data-act="note-share">${svgIcon('share', 13)} Copy Summary</button>
        <button class="btn btn-sm" data-act="note-archive">${svgIcon('archive', 13)} ${d.isArchived ? 'Unarchive' : 'Archive'}</button>
        ${state.noteActiveId ? `<button class="btn btn-sm btn-danger" style="margin-left:auto;" data-act="note-delete">${svgIcon('trash', 13)} Trash</button>` : ''}
      </div>
    </div>` : '';

  return `
  <div class="notes-grid ${state.kanban ? 'kanban-mode' : ''}">
    <div class="glass card-pad-sm sticky-panel col" style="gap:6px;">
      <div class="row" style="gap:6px;">
        <button class="btn btn-accent grow" data-act="new-note">${svgIcon('plus', 14)} Note</button>
        <button class="btn grow" data-act="new-task">${svgIcon('checkCircle', 14)} Task</button>
      </div>
      <div class="eyebrow" style="margin-top:6px;">Filters</div>
      <div class="row-wrap" style="flex-direction:column;align-items:stretch;">
        ${NOTE_FILTERS.map((f) => `<button class="chip ${state.noteFilter === f ? 'active' : ''}" style="justify-content:flex-start;" data-note-filter="${f}">${f}</button>`).join('')}
      </div>
    </div>
    <div class="glass card-pad-sm col">
      <div class="row">
        <div class="row grow" style="background:var(--input-bg);border-radius:12px;padding:0 10px;border:1px solid var(--glass-border);">
          <span class="muted" style="display:flex;">${svgIcon('search', 14)}</span>
          <input id="hf-note-search" data-preserve-focus="1" class="input" style="border:none;background:transparent;padding:9px 6px;" placeholder="Search notes, tasks, Telugu… (/)" value="${esc(state.noteQuery)}" />
        </div>
        <button class="btn btn-icon ${!state.kanban ? 'btn-accent' : ''}" data-act="view-list" title="List view">${svgIcon('list', 15)}</button>
        <button class="btn btn-icon ${state.kanban ? 'btn-accent' : ''}" data-act="view-kanban" title="Kanban board">${svgIcon('grid', 15)}</button>
      </div>
      ${listOrKanban}
    </div>
    ${editorHtml}
  </div>`;
}

function renderSettings() {
  const startHr = Math.max(0, Math.min(23, state.cfg.startHour ?? 9));
  const endHr = Math.max(startHr, Math.min(23, state.cfg.endHour ?? 21));
  const hourRows = [];
  for (let h = startHr; h <= endHr; h++) {
    const slot = `hour_${String(h).padStart(2, '0')}`;
    const clip = state.voiceClips[slot];
    const isRec = state.recSlot === slot;
    const lbl = `${h % 12 || 12}:00 ${h < 12 ? 'AM' : 'PM'}`;
    hourRows.push(`
      <div class="row" style="padding:7px 10px;border-radius:12px;background:var(--input-bg);">
        <span style="font-weight:700;font-size:12.5px;width:72px;">${lbl}</span>
        <span class="muted grow" style="font-size:11px;">${clip ? `${(clip.sizeBytes / 1024).toFixed(0)} KB` : 'Empty'}</span>
        ${clip ? `<button class="btn btn-sm btn-icon" style="width:28px;height:28px;" data-clip-play="${slot}">${svgIcon('play', 12)}</button>` : ''}
        <button class="btn btn-sm ${isRec ? 'btn-danger' : ''}" data-clip-rec="${slot}">${svgIcon('mic', 12)} ${isRec ? `${state.recSec.toFixed(0)}s` : 'Rec'}</button>
        <button class="btn btn-sm btn-icon" style="width:28px;height:28px;" data-clip-up="${slot}">${svgIcon('upload', 12)}</button>
        ${clip ? `<button class="btn btn-sm btn-icon btn-danger" style="width:28px;height:28px;" data-clip-del="${slot}">${svgIcon('trash', 12)}</button>` : ''}
      </div>`);
  }
  const defClip = state.voiceClips.phrase_default;
  const defRec = state.recSlot === 'phrase_default';

  return `
  <div class="settings-grid">
    <input id="hf-clip-file" type="file" accept="audio/*" style="display:none;" />

    <div class="glass card-pad col" style="gap:10px;">
      <div style="font-weight:800;font-size:16px;">Liquid Glass Theme</div>
      <div class="theme-grid">
        ${THEMES.map((t) => `
          <button class="theme-swatch" style="border-color:${state.cfg.themeId === t.id ? t.accent : 'var(--glass-border)'};" data-theme-id="${t.id}">
            <img src="${t.bg}" alt="${t.name}" />
            <div class="theme-swatch-label">${t.name}</div>
          </button>`).join('')}
      </div>
    </div>

    <div class="glass card-pad col" style="gap:10px;">
      <div style="font-weight:800;font-size:16px;">Announce Time On</div>
      <div class="muted" style="font-size:12px;">Choose which device speaks your hourly reminders so both don't talk over each other.</div>
      <div class="row">
        ${[['phone', 'Phone Only', 'smartphone'], ['laptop', 'Laptop Only', 'laptop'], ['both', 'Both', 'layers']].map(([id, lbl, ic]) =>
          `<button class="btn grow ${state.cfg.announceTarget === id ? 'btn-accent' : ''}" data-target="${id}">${svgIcon(ic, 15)} ${lbl}</button>`
        ).join('')}
      </div>
      <div class="eyebrow" style="margin-top:4px;">Custom Spoken Message</div>
      <textarea id="hf-cfg-tpl" data-preserve-focus="1" class="textarea" rows="2">${esc(state.cfg.ttsTemplate)}</textarea>
      <div class="row-wrap">${['{time}', '{hour}', '{day}', '{task_count}', '{top_task}'].map((tok) =>
        `<button class="chip" data-add-tok="${tok}">+ ${tok}</button>`
      ).join('')}</div>
      <div class="muted" style="font-size:12px;">Preview: <strong style="color:var(--accent);">"${esc(buildSpeechText(state.cfg, Date.now(), openTasksList()))}"</strong></div>
      <button class="btn btn-accent" data-act="speak-now">${svgIcon('play', 14)} Hear Preview</button>
    </div>

    <div class="glass card-pad col" style="gap:10px;">
      <div style="font-weight:800;font-size:16px;">Schedule &amp; Sound</div>
      <div class="eyebrow">Frequency</div>
      <div class="row-wrap">${[15, 30, 45, 60, 90, 120].map((m) =>
        `<button class="chip ${state.cfg.intervalMinutes === m ? 'active' : ''}" data-interval="${m}">${m >= 60 && m % 60 === 0 ? `${m / 60}h` : `${m}m`}</button>`
      ).join('')}</div>
      <div class="row">
        <div class="grow"><div class="eyebrow">Start Hour</div><input id="hf-cfg-sh" type="number" min="0" max="23" class="input" value="${state.cfg.startHour}" /></div>
        <div class="grow"><div class="eyebrow">End Hour</div><input id="hf-cfg-eh" type="number" min="0" max="23" class="input" value="${state.cfg.endHour}" /></div>
      </div>
      <div class="row" style="gap:5px;">${DAYS.map((d, bit) => {
        const on = Boolean((state.cfg.activeDaysMask ?? 0x7f) & (1 << bit));
        return `<button class="chip grow ${on ? 'active' : ''}" style="justify-content:center;padding:7px 0;" data-day-bit="${bit}">${d}</button>`;
      }).join('')}</div>
      <div class="eyebrow">Chime</div>
      <div class="row-wrap">${CHIMES.map((ch) =>
        `<button class="chip ${state.cfg.chimeSound === ch.id ? 'active' : ''}" data-chime="${ch.id}">${svgIcon('volume', 12)} ${ch.label}</button>`
      ).join('')}</div>
      <div class="row">
        <label class="grow" style="font-size:12px;">Speed: ${Number(state.cfg.ttsRate || 0.96).toFixed(2)}×<input id="hf-cfg-rate" type="range" min="0.7" max="1.4" step="0.05" value="${state.cfg.ttsRate || 0.96}" style="width:100%;" /></label>
        <label class="grow" style="font-size:12px;">Pitch: ${Number(state.cfg.ttsPitch || 1).toFixed(2)}×<input id="hf-cfg-pitch" type="range" min="0.75" max="1.3" step="0.05" value="${state.cfg.ttsPitch || 1}" style="width:100%;" /></label>
      </div>
    </div>

    <div class="glass card-pad col" style="gap:10px;">
      <div style="font-weight:800;font-size:16px;">Personal Voice Studio</div>
      <div class="muted" style="font-size:12px;">Record your own real voice (or upload short clips ≤ 480 KB) from laptop, iPad, or phone.</div>
      <div class="row-wrap">${[['tts', 'System Voice'], ['phrase_plus_time', 'My Clip + Time'], ['clock_pack', 'My Hourly Clips']].map(([id, lbl]) =>
        `<button class="chip ${state.cfg.voiceMode === id ? 'active' : ''}" data-voice-mode="${id}">${lbl}</button>`
      ).join('')}</div>
      <div class="glass row" style="padding:10px;border-radius:14px;">
        <div class="grow"><div style="font-weight:700;font-size:13px;">Default Personal Clip</div><div class="muted" style="font-size:11px;">${defClip ? `Ready (${(defClip.sizeBytes / 1024).toFixed(0)} KB)` : 'Played before spoken time'}</div></div>
        ${defClip ? `<button class="btn btn-sm btn-icon" data-clip-play="phrase_default">${svgIcon('play', 13)}</button>` : ''}
        <button class="btn btn-sm ${defRec ? 'btn-danger' : 'btn-accent'}" data-clip-rec="phrase_default">${svgIcon('mic', 13)} ${defRec ? `Stop ${state.recSec.toFixed(0)}s` : 'Record'}</button>
        <button class="btn btn-sm btn-icon" data-clip-up="phrase_default">${svgIcon('upload', 13)}</button>
        ${defClip ? `<button class="btn btn-sm btn-icon btn-danger" data-clip-del="phrase_default">${svgIcon('trash', 13)}</button>` : ''}
      </div>
      <div style="max-height:210px;overflow-y:auto;display:flex;flex-direction:column;gap:6px;">${hourRows.join('')}</div>
    </div>

    <div class="glass card-pad col" style="gap:10px;">
      <div style="font-weight:800;font-size:16px;">Language &amp; Voice → English</div>
      <div class="muted" style="font-size:12px;">API keys stay strictly in this browser only and are never uploaded or exported.</div>
      <div class="row-wrap">${[['auto', 'Auto'], ['gemini', 'Gemini AI'], ['openai', 'OpenAI'], ['free_stt', 'Free STT']].map(([id, lbl]) =>
        `<button class="chip ${state.cfg.voiceToEnProvider === id ? 'active' : ''}" data-prov="${id}">${lbl}</button>`
      ).join('')}</div>
      <input id="hf-key-gem" data-preserve-focus="1" class="input" type="password" placeholder="Gemini API Key (AIza…)" value="${esc(state.localKeys.gemini)}" />
      <input id="hf-key-oai" data-preserve-focus="1" class="input" type="password" placeholder="OpenAI API Key (sk-…)" value="${esc(state.localKeys.openai)}" />
    </div>

    <div class="glass card-pad col" style="gap:10px;">
      <div style="font-weight:800;font-size:16px;">Diary Lock &amp; Quick Controls</div>
      <div class="row" style="justify-content:space-between;">
        <span class="sec" style="font-size:13px;">Require 4-digit PIN for Diary</span>
        <button class="btn btn-sm ${state.cfg.diaryLockEnabled ? 'btn-accent' : ''}" data-act="pin-toggle">${svgIcon('lock', 13)} ${state.cfg.diaryLockEnabled ? 'Enabled (Turn Off)' : 'Set PIN'}</button>
      </div>
      <div class="row" style="justify-content:space-between;">
        <span class="sec" style="font-size:13px;">Show Full 24h in Diary by Default</span>
        <input id="hf-cfg-24h" type="checkbox" ${state.cfg.diaryDefaultFullDay ? 'checked' : ''} />
      </div>
      <button class="btn" data-act="open-shortcuts">${svgIcon('keyboard', 14)} View Keyboard Shortcuts (?)</button>
    </div>
  </div>
  ${state.pinSetupOpen ? `<div class="modal-backdrop" data-act="pin-cancel"><div onclick="event.stopPropagation();">${renderPinGate('Create 4-Digit Diary PIN', 'Protects your personal diary on this account', 'setup')}</div></div>` : ''}`;
}

function renderOverlays() {
  let html = '';
  if (state.paletteOpen) {
    const cmds = [
      { id: 'home', label: 'Go to Home Command Center', key: 'H' },
      { id: 'diary', label: 'Go to Daily Diary', key: 'D' },
      { id: 'today', label: "Jump to Today's Current Slot", key: 'T' },
      { id: 'notes', label: 'Go to Notes & Tasks', key: 'N' },
      { id: 'new_note', label: 'Create New Note', key: 'C' },
      { id: 'settings', label: 'Open Settings & Voice Studio', key: 'S' },
      { id: 'speak', label: 'Speak Time Announcement Now', key: '' },
      { id: 'pause1h', label: 'Pause / Resume Reminders (1h)', key: 'P' },
      { id: 'export', label: 'Export Diary (Weekly / Monthly / Quarterly / Annual)', key: '' },
      { id: 'mini', label: 'Toggle Floating Mini-View HUD', key: '' },
      { id: 'toggle24', label: 'Toggle 6a–10p / Full 24h Diary', key: '' },
      { id: 'shortcuts', label: 'View Keyboard Shortcuts', key: '?' },
    ].filter((c) => c.label.toLowerCase().includes(state.paletteQuery.toLowerCase()));
    html += `<div class="modal-backdrop" data-act="close-overlays">
      <div class="glass-strong modal-card col" onclick="event.stopPropagation();">
        <div class="row"><span class="muted" style="display:flex;">${svgIcon('search', 16)}</span>
          <input id="hf-pal-input" class="input" style="border:none;background:transparent;" placeholder="Type a command…" value="${esc(state.paletteQuery)}" />
        </div>
        <div style="border-top:1px solid var(--glass-border);padding-top:6px;">
          ${cmds.map((c) => `<button class="palette-item" data-cmd="${c.id}"><span>${esc(c.label)}</span>${c.key ? `<span class="kbd">${c.key}</span>` : ''}</button>`).join('')}
        </div>
      </div>
    </div>`;
  }
  if (state.exportOpen) {
    const opts = {
      title: `HourFlow Diary (${state.expPreset})`,
      startDateKey: state.expStart,
      endDateKey: state.expEnd,
      categories: state.expCats,
      includeTelugu: state.expIncludeTelugu,
      includeStats: state.expIncludeStats,
    };
    const matched = filterDiaryForExport(state.diaryBlocks, opts);
    const sum = summarizeDiary(matched);
    html += `<div class="modal-backdrop" data-act="close-overlays">
      <div class="glass-strong modal-card col" style="gap:10px;" onclick="event.stopPropagation();">
        <div class="row" style="justify-content:space-between;"><span style="font-weight:800;font-size:17px;">Export Diary</span><button class="btn btn-sm btn-icon" data-act="close-overlays">${svgIcon('x', 14)}</button></div>
        <div class="row-wrap">${[['weekly', 'Weekly'], ['monthly', 'Monthly'], ['quarterly', 'Quarterly (FY)'], ['annual', 'Annual'], ['custom', 'Custom']].map(([id, lbl]) =>
          `<button class="chip ${state.expPreset === id ? 'active' : ''}" data-exp-preset="${id}">${lbl}</button>`
        ).join('')}</div>
        ${state.expPreset === 'quarterly' ? `<div class="row-wrap">${[1, 2, 3, 4].map((q) => `<button class="chip ${state.expQuarter === q ? 'active' : ''}" data-exp-q="${q}">Q${q}</button>`).join('')}</div>` : ''}
        ${state.expPreset === 'annual' ? `<div class="row-wrap"><button class="chip ${state.expFyMode ? 'active' : ''}" data-exp-fy="1">Financial Year (Apr–Mar)</button><button class="chip ${!state.expFyMode ? 'active' : ''}" data-exp-fy="0">Calendar Year (Jan–Dec)</button></div>` : ''}
        <div class="row">
          <div class="grow"><div class="eyebrow">From</div><input id="hf-exp-s" type="date" class="input" value="${state.expStart}" /></div>
          <div class="grow"><div class="eyebrow">To</div><input id="hf-exp-e" type="date" class="input" value="${state.expEnd}" /></div>
        </div>
        <div class="eyebrow">Format</div>
        <div class="row">${[['html', 'HTML / PDF'], ['md', 'Markdown'], ['csv', 'CSV']].map(([id, lbl]) =>
          `<button class="chip grow ${state.expFormat === id ? 'active' : ''}" style="justify-content:center;" data-exp-fmt="${id}">${lbl}</button>`
        ).join('')}</div>
        <div class="eyebrow">Categories (empty = all)</div>
        <div class="row-wrap">${DIARY_CATEGORIES.map((c) => `<button class="chip ${state.expCats.has(c.name) ? 'active' : ''}" data-exp-cat="${c.name}">${c.name}</button>`).join('')}</div>
        <div class="row" style="gap:14px;font-size:12.5px;">
          <label class="row" style="gap:5px;cursor:pointer;"><input id="hf-exp-te" type="checkbox" ${state.expIncludeTelugu ? 'checked' : ''} /> Include Telugu</label>
          <label class="row" style="gap:5px;cursor:pointer;"><input id="hf-exp-st" type="checkbox" ${state.expIncludeStats ? 'checked' : ''} /> Include Stats</label>
        </div>
        <div class="glass row" style="padding:9px 12px;font-size:12.5px;justify-content:space-between;">
          <span>${sum.entryCount} entries • ${sum.hours.toFixed(2)} hrs</span>
          <span class="muted">${state.expStart} → ${state.expEnd}</span>
        </div>
        <button class="btn btn-accent" data-act="exp-download">${svgIcon('download', 15)} Download ${state.expFormat.toUpperCase()}</button>
      </div>
    </div>`;
  }
  if (state.shortcutsOpen) {
    const sc = [['Ctrl/Cmd + K', 'Command Palette'], ['H / D / N / S', 'Home / Diary / Notes / Settings'], ['T', "Jump to Today's slot"], ['C', 'Create new Note'], ['/', 'Focus Notes Search'], ['P', 'Pause / Resume 1 hour'], ['?', 'Show shortcuts'], ['Esc', 'Close modals']];
    html += `<div class="modal-backdrop" data-act="close-overlays">
      <div class="glass-strong modal-card col" style="max-width:420px;" onclick="event.stopPropagation();">
        <div class="row" style="justify-content:space-between;"><span style="font-weight:800;font-size:16px;">Keyboard Shortcuts</span><button class="btn btn-sm btn-icon" data-act="close-overlays">${svgIcon('x', 14)}</button></div>
        ${sc.map(([k, v]) => `<div class="row" style="justify-content:space-between;padding:6px 0;border-bottom:1px solid rgba(255,255,255,0.06);"><span class="sec" style="font-size:13px;">${v}</span><span class="kbd">${k}</span></div>`).join('')}
      </div>
    </div>`;
  }
  if (state.miniOpen) {
    const cd = countdownInfo();
    const qs = currentSlotNow();
    html += `<div class="mini-hud glass-strong col" style="gap:8px;">
      <div class="row" style="justify-content:space-between;">
        <span class="eyebrow" style="color:var(--accent);">Mini View</span>
        <button class="btn btn-sm btn-icon" style="width:24px;height:24px;" data-act="toggle-mini">${svgIcon('x', 12)}</button>
      </div>
      <div id="hf-mini-cd" class="tabular" style="font-size:26px;font-weight:800;">${cd.paused ? 'PAUSED' : cd.str}</div>
      <div class="row" style="gap:6px;">
        <button class="btn btn-sm btn-accent grow" data-act="speak-now">${svgIcon('play', 12)} Speak</button>
        <button class="btn btn-sm grow" data-act="toggle-pause">${svgIcon(cd.paused ? 'play' : 'pause', 12)} ${cd.paused ? 'Resume' : 'Pause 1h'}</button>
      </div>
      <input id="hf-mini-input" data-preserve-focus="1" class="input" style="font-size:12px;padding:7px 10px;" placeholder="Log ${formatRange(qs, 1)}…" value="${esc(state.quickText)}" />
      <button class="btn btn-sm" data-act="mini-log">Quick Save to Diary</button>
    </div>`;
  }
  return html;
}

// ===== Main Render & Event Wiring =====
function render() {
  const showEmbeddedLink = (isEmbeddedPreview() || state.authPopupError) && !state.user;
  const bodyHtml = state.tab === 'home' ? renderHome() : state.tab === 'diary' ? renderDiary() : state.tab === 'notes' ? renderNotes() : renderSettings();

  root.innerHTML = `
    <div class="app-bg"></div>
    <div class="app-scrim"></div>
    <div class="app-shell">
      <aside class="sidebar glass">
        <div class="brand-mark" style="padding:4px 8px 14px;">
          <img src="/assets/icon.jpg" alt="HourFlow" />
          <span class="brand-text">HourFlow</span>
        </div>
        ${NAV.map(({ id, label, ic }) => `<button class="nav-item ${state.tab === id ? 'active' : ''}" data-tab="${id}">${svgIcon(ic, 19)}<span class="nav-label-full">${label}</span></button>`).join('')}
        <div class="grow"></div>
        <button class="nav-item" data-act="open-palette" title="Command Palette (Ctrl+K)">${svgIcon('search', 18)}<span class="nav-label-full">Commands <span class="kbd">⌘K</span></span></button>
        <button class="nav-item" data-act="toggle-mini" title="Mini Floating View">${svgIcon('minimize', 18)}<span class="nav-label-full">Mini View</span></button>
      </aside>
      <div class="content-col">
        <header class="topbar">
          <div class="topbar-inner glass">
            <div class="brand-mark grow">
              <img src="/assets/icon.jpg" alt="HourFlow" style="width:24px;height:24px;" />
              <span>${state.tab === 'home' ? 'HourFlow' : state.tab === 'diary' ? 'Daily Diary' : state.tab === 'notes' ? 'Notes & Tasks' : 'Settings'}</span>
            </div>
            <button class="btn btn-sm" data-act="open-palette" title="Ctrl+K">${svgIcon('search', 13)} <span class="muted">⌘K</span></button>
            <button class="btn btn-sm btn-icon" data-act="toggle-mini" title="Mini View">${svgIcon('minimize', 14)}</button>
            ${state.user
              ? `<button class="btn btn-sm" data-act="sign-out" title="Signed in as ${esc(state.user.email)}">${state.user.photoURL ? `<img src="${esc(state.user.photoURL)}" alt="" style="width:18px;height:18px;border-radius:50%;" />` : ''}${svgIcon('logout', 13)}</button>`
              : `<button class="btn btn-sm btn-accent" data-act="sign-in">${svgIcon('login', 13)} Sign in with Google</button>`}
          </div>
        </header>
        ${showEmbeddedLink ? `<div style="padding:0 16px 6px;"><div class="glass row" style="padding:8px 14px;font-size:12.5px;justify-content:space-between;flex-wrap:wrap;"><span class="sec">Sign in works best in a standalone browser tab:</span><a href="${esc(getStandaloneUrl())}" target="_blank" rel="noopener noreferrer" class="btn btn-sm btn-accent" style="text-decoration:none;">${svgIcon('external', 13)} Open in Browser to Sign In</a></div></div>` : ''}
        <main class="main-area">${bodyHtml}</main>
      </div>
      <nav class="bottom-nav glass-strong">
        ${NAV.map(({ id, label, ic }) => `<button class="nav-item ${state.tab === id ? 'active' : ''}" data-tab="${id}">${svgIcon(ic, 19)}<span>${label}</span></button>`).join('')}
      </nav>
    </div>
    ${renderOverlays()}
  `;
  wireEvents();
}

function wireEvents() {
  // Tabs
  root.querySelectorAll('[data-tab]').forEach((el) => el.addEventListener('click', () => { state.tab = el.dataset.tab; render(); }));
  root.querySelectorAll('[data-cmd]').forEach((el) => el.addEventListener('click', () => handleAction(el.dataset.cmd)));
  root.querySelectorAll('[data-target]').forEach((el) => el.addEventListener('click', () => {
    const id = el.dataset.target;
    if (id !== 'phone') ensureNotificationPermission();
    updateCfg({ announceTarget: id });
    render();
  }));

  // Common actions
  root.querySelectorAll('[data-act]').forEach((el) => el.addEventListener('click', async () => {
    const a = el.dataset.act;
    if (a === 'sign-in') await doSignIn();
    else if (a === 'sign-out') { await signOutUser(); showToast('Signed out'); }
    else if (a === 'speak-now') speakNow();
    else if (a === 'toggle-pause') { togglePause1h(); render(); }
    else if (a === 'open-palette') { state.paletteOpen = true; state.paletteQuery = ''; render(); setTimeout(() => document.getElementById('hf-pal-input')?.focus(), 20); }
    else if (a === 'toggle-mini') { state.miniOpen = !state.miniOpen; render(); }
    else if (a === 'open-export') { state.exportOpen = true; render(); }
    else if (a === 'open-shortcuts') { state.shortcutsOpen = true; render(); }
    else if (a === 'close-overlays') { state.paletteOpen = false; state.exportOpen = false; state.shortcutsOpen = false; render(); }
    else if (a === 'open-diary-now') handleAction('today');
    else if (a === 'quick-log' || a === 'mini-log') {
      const txt = (state.quickText || '').trim();
      if (!txt) return;
      const qs = currentSlotNow();
      const ok = await saveDiaryBlock({ id: `d_${todayKey()}_${qs}_${Date.now()}`, dateKey: todayKey(), startSlot: qs, spanSlots: 1, englishText: txt, originalTeluguText: '', sourceLang: 'en', category: 'Work', mood: '', linkedNoteId: '', linkedTaskId: '' });
      if (ok) { state.quickText = ''; showToast(`Logged ${formatSlot(qs)}`); render(); }
    } else if (a === 'diary-today') {
      const tk = todayKey(); state.selectedDate = tk; state.selectedYear = dateFromKey(tk).getFullYear(); openDiarySlot(currentSlotNow(), 1, null); render();
    } else if (a === 'diary-yest') {
      state.selectedDate = addDaysKey(todayKey(), -1); openDiarySlot(36, 1, null); render();
    } else if (a === 'diary-lock') { state.diaryUnlocked = false; render(); }
    else if (a === 'toggle-24h') { state.fullDay = !state.fullDay; render(); }
    else if (a === 'toggle-filled') { state.filledOnly = !state.filledOnly; render(); }
    else if (a === 'diary-replace-overlaps') { await commitDiarySave(true); }
    else if (a === 'diary-pick-note') { state.showPickNote = !state.showPickNote; render(); }
    else if (a === 'diary-revert' && state.diarySnapshot) { state.diaryDraft = { ...state.diarySnapshot }; render(); scheduleDiarySave(true); }
    else if (a === 'diary-delete' && state.diaryActiveId) { await deleteDiaryBlock(state.diaryActiveId); }
    else if (a === 'diary-promote' && state.diaryDraft) {
      const d = state.diaryDraft;
      const tid = `n_${Date.now()}`;
      const ok = await saveNote({ id: tid, title: (d.englishText || '').slice(0, 60), body: `From Diary (${d.dateKey}, ${formatRange(d.startSlot, d.spanSlots)})\n${d.englishText}`, originalTeluguText: d.originalTeluguText || '', isTask: true, status: 'todo', priority: 'medium', category: 'Follow-up', checklistJson: '[]' });
      if (ok) { d.linkedTaskId = tid; await commitDiarySave(false); showToast('Created actionable task in Notes!'); }
    } else if (a === 'diary-dictate') {
      if (diarySr) { diarySr.stop(); diarySr = null; state.diaryDictStatus = ''; render(); return; }
      diarySr = startBrowserDictation(state.diaryDictLang, (s) => { state.diaryDictStatus = s; render(); }, async (spoken) => {
        diarySr = null; state.diaryDictStatus = 'Converting…'; render();
        const res = await translateToEnglishIfNeeded(spoken, state.diaryDictLang, state.cfg.voiceToEnProvider);
        state.diaryDictStatus = '';
        if (state.diaryDraft) {
          state.diaryDraft.englishText = state.diaryDraft.englishText ? `${state.diaryDraft.englishText.trim()} ${res.englishText}` : res.englishText;
          if (res.originalTeluguText) state.diaryDraft.originalTeluguText = state.diaryDraft.originalTeluguText ? `${state.diaryDraft.originalTeluguText.trim()} ${res.originalTeluguText}` : res.originalTeluguText;
          state.diaryDraft.sourceLang = res.sourceLang;
          await commitDiarySave(false);
          if (res.originalTeluguText) showToast('Translated Telugu → English');
        }
        render();
      }, (err) => { diarySr = null; state.diaryDictStatus = ''; showToast(err); render(); });
    } else if (a === 'diary-ai-audio') {
      if (state.diaryAiRec && diaryRec) {
        state.diaryAiRec = false; state.diaryDictStatus = 'Converting audio…'; render();
        const clip = await diaryRec.stop(); diaryRec = null;
        if (clip && state.diaryDraft) {
          try {
            const res = await transcribeAudioToEnglish(clip.base64, clip.mimeType, state.cfg.voiceToEnProvider);
            state.diaryDraft.englishText = state.diaryDraft.englishText ? `${state.diaryDraft.englishText.trim()} ${res.englishText}` : res.englishText;
            state.diaryDraft.originalTeluguText = res.originalTeluguText || state.diaryDraft.originalTeluguText;
            state.diaryDraft.sourceLang = res.sourceLang;
            await commitDiarySave(false);
            showToast(`Converted via ${res.engine}`);
          } catch (e) { showToast(e.message || 'Audio conversion failed'); }
        }
        state.diaryDictStatus = ''; render();
      } else {
        try { diaryRec = createVoiceRecorder(45); await diaryRec.start(); state.diaryAiRec = true; state.diaryDictStatus = 'Recording…'; render(); }
        catch (_) { showToast('Microphone access denied'); }
      }
    } else if (a === 'new-note') { createNewNote(false); render(); }
    else if (a === 'new-task') { createNewNote(true); render(); }
    else if (a === 'view-list') { state.kanban = false; render(); }
    else if (a === 'view-kanban') { state.kanban = true; render(); }
    else if (a === 'note-pin' && state.noteDraft) { state.noteDraft.isPinned = !state.noteDraft.isPinned; await commitNoteSave(); render(); }
    else if (a === 'note-toggle-task' && state.noteDraft) { state.noteDraft.isTask = !state.noteDraft.isTask; await commitNoteSave(); render(); }
    else if (a === 'note-archive' && state.noteDraft) { state.noteDraft.isArchived = !state.noteDraft.isArchived; await commitNoteSave(); showToast(state.noteDraft.isArchived ? 'Archived' : 'Unarchived'); render(); }
    else if (a === 'note-delete' && state.noteDraft) { state.noteDraft.isDeleted = true; await commitNoteSave(); showToast('Moved to Trash'); state.noteDraft = null; state.noteActiveId = null; render(); }
    else if (a === 'note-share' && state.noteDraft) {
      const d = state.noteDraft;
      const cl = parseChecklist(d).map((i) => `- [${i.done ? 'x' : ' '}] ${i.text}`).join('\n');
      const txt = [`${d.isTask ? '[TASK]' : '[NOTE]'} ${d.title || 'Untitled'}`, d.isTask ? `Status: ${d.status} | Priority: ${d.priority}` : '', `Category: ${d.category}${d.project ? ` | Project: ${d.project}` : ''}`, d.body || '', d.transcript ? `\nTranscript (EN):\n${d.transcript}` : '', d.originalTeluguText ? `\nOriginal (TE):\n${d.originalTeluguText}` : '', cl ? `\nChecklist:\n${cl}` : ''].filter(Boolean).join('\n');
      try { await navigator.clipboard.writeText(txt); showToast('Copied summary'); } catch (_) { showToast('Copy failed'); }
    } else if (a === 'chk-add' && state.noteDraft && state.newCheckText.trim()) {
      const cl = parseChecklist(state.noteDraft);
      cl.push({ text: state.newCheckText.trim(), done: false });
      state.noteDraft.checklistJson = JSON.stringify(cl);
      state.newCheckText = '';
      await commitNoteSave(); render();
    } else if (a === 'note-dictate') {
      if (noteSr) { noteSr.stop(); noteSr = null; state.noteDictStatus = ''; render(); return; }
      noteSr = startBrowserDictation(state.noteDictLang, (s) => { state.noteDictStatus = s; render(); }, async (spoken) => {
        noteSr = null; state.noteDictStatus = 'Converting…'; render();
        const res = await translateToEnglishIfNeeded(spoken, state.noteDictLang, state.cfg.voiceToEnProvider);
        state.noteDictStatus = '';
        if (state.noteDraft) {
          state.noteDraft.transcript = state.noteDraft.transcript ? `${state.noteDraft.transcript.trim()} ${res.englishText}` : res.englishText;
          if (res.originalTeluguText) state.noteDraft.originalTeluguText = state.noteDraft.originalTeluguText ? `${state.noteDraft.originalTeluguText.trim()} ${res.originalTeluguText}` : res.originalTeluguText;
          state.noteDraft.transcriptLang = res.sourceLang;
          await commitNoteSave();
        }
        render();
      }, (err) => { noteSr = null; state.noteDictStatus = ''; showToast(err); render(); });
    } else if (a === 'note-ai-audio') {
      if (state.noteAiRec && noteRec) {
        state.noteAiRec = false; state.noteDictStatus = 'Converting audio…'; render();
        const clip = await noteRec.stop(); noteRec = null;
        if (clip && state.noteDraft) {
          try {
            const res = await transcribeAudioToEnglish(clip.base64, clip.mimeType, state.cfg.voiceToEnProvider);
            state.noteDraft.transcript = state.noteDraft.transcript ? `${state.noteDraft.transcript.trim()} ${res.englishText}` : res.englishText;
            state.noteDraft.originalTeluguText = res.originalTeluguText || state.noteDraft.originalTeluguText;
            state.noteDraft.transcriptLang = res.sourceLang;
            state.noteDraft.hasAudio = true;
            state.noteDraft.audioDurationMs = Math.round(clip.durationSec * 1000);
            await commitNoteSave();
            showToast(`Converted via ${res.engine}`);
          } catch (e) { showToast(e.message || 'Audio conversion failed'); }
        }
        state.noteDictStatus = ''; render();
      } else {
        try { noteRec = createVoiceRecorder(90); await noteRec.start(); state.noteAiRec = true; state.noteDictStatus = 'Recording…'; render(); }
        catch (_) { showToast('Microphone access denied'); }
      }
    } else if (a === 'pin-toggle') {
      if (!state.cfg.diaryLockEnabled) { state.pinError = ''; state.pinSetupOpen = true; render(); }
      else { await updateCfg({ diaryLockEnabled: false }); render(); }
    } else if (a === 'pin-cancel') { state.pinSetupOpen = false; state.pinError = ''; render(); }
    else if (a === 'pin-save') {
      const pin = document.getElementById('hf-pin-input')?.value || '';
      if (pin.length < 4) { state.pinError = 'Enter at least 4 digits'; render(); return; }
      const salt = randomSalt();
      const hash = await hashPin(salt, pin);
      await updateCfg({ diaryLockEnabled: true, diaryPinSalt: salt, diaryPinHash: hash });
      state.pinSetupOpen = false; state.pinError = ''; showToast('Diary PIN Lock enabled'); render();
    } else if (a === 'pin-unlock') {
      const pin = document.getElementById('hf-pin-input')?.value || '';
      const h = await hashPin(state.cfg.diaryPinSalt || '', pin);
      if (h === state.cfg.diaryPinHash) { state.diaryUnlocked = true; state.pinError = ''; render(); }
      else { state.pinError = 'Incorrect PIN'; render(); }
    } else if (a === 'exp-download') {
      const opts = { title: `HourFlow Diary (${state.expStart} to ${state.expEnd})`, startDateKey: state.expStart, endDateKey: state.expEnd, categories: state.expCats, includeTelugu: state.expIncludeTelugu, includeStats: state.expIncludeStats };
      const list = filterDiaryForExport(state.diaryBlocks, opts);
      if (state.expFormat === 'md') triggerDownload(`HourFlow-Diary-${state.expStart}.md`, exportDiaryMarkdown(list, opts), 'text/markdown');
      else if (state.expFormat === 'csv') triggerDownload(`HourFlow-Diary-${state.expStart}.csv`, exportDiaryCsv(list, opts), 'text/csv');
      else triggerDownload(`HourFlow-Diary-${state.expStart}.html`, exportDiaryHtml(list, opts), 'text/html');
      showToast(`Exported ${list.length} entries`);
    }
  }));

  // Inputs
  const qi = document.getElementById('hf-quick-input');
  if (qi) {
    qi.addEventListener('input', (e) => { state.quickText = e.target.value; });
    qi.addEventListener('keydown', (e) => { if (e.key === 'Enter') root.querySelector('[data-act="quick-log"]')?.click(); });
  }
  const mi = document.getElementById('hf-mini-input');
  if (mi) {
    mi.addEventListener('input', (e) => { state.quickText = e.target.value; });
    mi.addEventListener('keydown', (e) => { if (e.key === 'Enter') root.querySelector('[data-act="mini-log"]')?.click(); });
  }
  root.querySelectorAll('[data-task-done]').forEach((el) => el.addEventListener('click', async () => {
    const t = state.notes.find((n) => n.id === el.dataset.taskDone);
    if (t) { await saveNote({ ...t, status: 'done' }); render(); }
  }));

  // Diary wiring
  root.querySelectorAll('[data-year-delta]').forEach((el) => el.addEventListener('click', () => { state.selectedYear += Number(el.dataset.yearDelta); render(); }));
  root.querySelectorAll('[data-day-delta]').forEach((el) => el.addEventListener('click', () => { state.selectedDate = addDaysKey(state.selectedDate, Number(el.dataset.dayDelta)); openDiarySlot(state.selectedSlot, 1, null); render(); }));
  root.querySelectorAll('[data-date]').forEach((el) => el.addEventListener('click', () => { state.selectedDate = el.dataset.date; openDiarySlot(el.dataset.date === todayKey() ? currentSlotNow() : 36, 1, null); render(); }));
  root.querySelectorAll('[data-open-block]').forEach((el) => el.addEventListener('click', () => {
    const b = state.diaryBlocks.find((x) => x.id === el.dataset.openBlock);
    if (b) { openDiarySlot(b.startSlot, b.spanSlots, b); render(); }
  }));
  root.querySelectorAll('[data-slot]').forEach((el) => {
    const s = Number(el.dataset.slot);
    el.addEventListener('mousedown', () => {
      state.dragStart = s;
      state.dragEnd = s;
      root.querySelectorAll('[data-slot]').forEach((r) => r.classList.toggle('drag-sel', Number(r.dataset.slot) === s));
    });
    el.addEventListener('mouseenter', () => {
      if (state.dragStart !== null) {
        state.dragEnd = s;
        const lo = Math.min(state.dragStart, s);
        const hi = Math.max(state.dragStart, s);
        root.querySelectorAll('[data-slot]').forEach((r) => {
          const rs = Number(r.dataset.slot);
          r.classList.toggle('drag-sel', rs >= lo && rs <= hi);
        });
      }
    });
    el.addEventListener('mouseup', () => {
      if (state.dragStart !== null) {
        const lo = Math.min(state.dragStart, s);
        const hi = Math.max(state.dragStart, s);
        state.dragStart = null; state.dragEnd = null;
        openDiarySlot(lo, Math.max(1, Math.min(16, hi - lo + 1)), null);
        render();
      }
    });
  });
  const pinIn = document.getElementById('hf-pin-input');
  if (pinIn) pinIn.addEventListener('keydown', (e) => {
    if (e.key === 'Enter') root.querySelector('[data-act="pin-unlock"], [data-act="pin-save"]')?.click();
  });
  root.querySelectorAll('[data-diary-span]').forEach((el) => el.addEventListener('click', () => { if (state.diaryDraft) { state.diaryDraft.spanSlots = Number(el.dataset.diarySpan); render(); scheduleDiarySave(true); } }));
  root.querySelectorAll('[data-diary-lang]').forEach((el) => el.addEventListener('click', () => { state.diaryDictLang = el.dataset.diaryLang; render(); }));
  root.querySelectorAll('[data-diary-cat]').forEach((el) => el.addEventListener('click', () => { if (state.diaryDraft) { state.diaryDraft.category = el.dataset.diaryCat; render(); scheduleDiarySave(true); } }));
  root.querySelectorAll('[data-diary-mood]').forEach((el) => el.addEventListener('click', () => { if (state.diaryDraft) { state.diaryDraft.mood = state.diaryDraft.mood === el.dataset.diaryMood ? '' : el.dataset.diaryMood; render(); scheduleDiarySave(true); } }));
  root.querySelectorAll('[data-pick-note-id]').forEach((el) => el.addEventListener('click', () => {
    const n = state.notes.find((x) => x.id === el.dataset.pickNoteId);
    if (n && state.diaryDraft) {
      const add = [n.title, n.body || n.transcript].filter(Boolean).join(': ');
      state.diaryDraft.englishText = state.diaryDraft.englishText ? `${state.diaryDraft.englishText}\n${add}` : add;
      state.diaryDraft.linkedNoteId = n.id;
      state.showPickNote = false;
      render();
      scheduleDiarySave(true);
    }
  }));
  const dEn = document.getElementById('hf-diary-en');
  if (dEn) dEn.addEventListener('input', (e) => { if (state.diaryDraft) { state.diaryDraft.englishText = e.target.value; scheduleDiarySave(false); } });
  const dTe = document.getElementById('hf-diary-te');
  if (dTe) dTe.addEventListener('input', (e) => { if (state.diaryDraft) { state.diaryDraft.originalTeluguText = e.target.value; scheduleDiarySave(false); } });

  // Notes wiring
  root.querySelectorAll('[data-note-filter]').forEach((el) => el.addEventListener('click', () => { state.noteFilter = el.dataset.noteFilter; render(); }));
  const ns = document.getElementById('hf-note-search');
  if (ns) ns.addEventListener('input', (e) => { state.noteQuery = e.target.value; render(); setTimeout(() => { const x = document.getElementById('hf-note-search'); if (x) { x.focus(); x.setSelectionRange(state.noteQuery.length, state.noteQuery.length); } }, 0); });
  root.querySelectorAll('[data-note-card]').forEach((el) => {
    const id = el.dataset.noteCard;
    el.addEventListener('click', () => {
      const n = state.notes.find((x) => x.id === id);
      if (n) { clearTimeout(noteDebounce); state.noteActiveId = n.id; state.noteDraft = { ...n }; state.noteSnapshot = { ...n }; state.noteSaveState = 'saved'; render(); }
    });
    el.addEventListener('dragstart', (e) => e.dataTransfer?.setData('text/plain', id));
  });
  root.querySelectorAll('[data-kanban-col]').forEach((col) => {
    col.addEventListener('dragover', (e) => e.preventDefault());
    col.addEventListener('drop', async (e) => {
      e.preventDefault();
      const id = e.dataTransfer?.getData('text/plain');
      const n = state.notes.find((x) => x.id === id);
      if (n) { await saveNote({ ...n, isTask: true, status: col.dataset.kanbanCol }); render(); }
    });
  });
  root.querySelectorAll('[data-note-check]').forEach((el) => el.addEventListener('click', async (e) => {
    e.stopPropagation();
    const n = state.notes.find((x) => x.id === el.dataset.noteCheck);
    if (n) { await saveNote({ ...n, status: n.status === 'done' ? 'todo' : 'done' }); render(); }
  }));
  root.querySelectorAll('[data-note-restore]').forEach((el) => el.addEventListener('click', async (e) => {
    e.stopPropagation();
    const n = state.notes.find((x) => x.id === el.dataset.noteRestore);
    if (n) { await saveNote({ ...n, isDeleted: false }); showToast('Restored from Trash'); render(); }
  }));
  const nt = document.getElementById('hf-note-title'); if (nt) nt.addEventListener('input', (e) => { if (state.noteDraft) { state.noteDraft.title = e.target.value; scheduleNoteSave(false); } });
  const nb = document.getElementById('hf-note-body'); if (nb) nb.addEventListener('input', (e) => { if (state.noteDraft) { state.noteDraft.body = e.target.value; scheduleNoteSave(false); } });
  const ntr = document.getElementById('hf-note-tr'); if (ntr) ntr.addEventListener('input', (e) => { if (state.noteDraft) { state.noteDraft.transcript = e.target.value; scheduleNoteSave(false); } });
  const nte = document.getElementById('hf-note-te'); if (nte) nte.addEventListener('input', (e) => { if (state.noteDraft) { state.noteDraft.originalTeluguText = e.target.value; scheduleNoteSave(false); } });
  const nst = document.getElementById('hf-note-status'); if (nst) nst.addEventListener('change', (e) => { if (state.noteDraft) { state.noteDraft.status = e.target.value; scheduleNoteSave(true); } });
  const npr = document.getElementById('hf-note-prio'); if (npr) npr.addEventListener('change', (e) => { if (state.noteDraft) { state.noteDraft.priority = e.target.value; scheduleNoteSave(true); } });
  const npj = document.getElementById('hf-note-proj'); if (npj) npj.addEventListener('input', (e) => { if (state.noteDraft) { state.noteDraft.project = e.target.value; scheduleNoteSave(false); } });
  const ndl = document.getElementById('hf-note-del'); if (ndl) ndl.addEventListener('input', (e) => { if (state.noteDraft) { state.noteDraft.delegateTo = e.target.value; scheduleNoteSave(false); } });
  const cnew = document.getElementById('hf-chk-new'); if (cnew) { cnew.addEventListener('input', (e) => { state.newCheckText = e.target.value; }); cnew.addEventListener('keydown', (e) => { if (e.key === 'Enter') root.querySelector('[data-act="chk-add"]')?.click(); }); }
  root.querySelectorAll('[data-note-lang]').forEach((el) => el.addEventListener('click', () => { state.noteDictLang = el.dataset.noteLang; render(); }));
  root.querySelectorAll('[data-note-cat]').forEach((el) => el.addEventListener('click', () => { if (state.noteDraft) { state.noteDraft.category = el.dataset.noteCat; render(); scheduleNoteSave(true); } }));
  root.querySelectorAll('[data-chk-toggle]').forEach((el) => el.addEventListener('change', () => {
    const cl = parseChecklist(state.noteDraft); const i = Number(el.dataset.chkToggle);
    if (cl[i]) { cl[i].done = el.checked; state.noteDraft.checklistJson = JSON.stringify(cl); render(); scheduleNoteSave(true); }
  }));
  root.querySelectorAll('[data-chk-del]').forEach((el) => el.addEventListener('click', () => {
    const cl = parseChecklist(state.noteDraft); cl.splice(Number(el.dataset.chkDel), 1);
    state.noteDraft.checklistJson = JSON.stringify(cl); render(); scheduleNoteSave(true);
  }));

  // Settings wiring
  root.querySelectorAll('[data-theme-id]').forEach((el) => el.addEventListener('click', async () => { await updateCfg({ themeId: el.dataset.themeId }); render(); }));
  root.querySelectorAll('[data-add-tok]').forEach((el) => el.addEventListener('click', async () => { await updateCfg({ ttsTemplate: `${(state.cfg.ttsTemplate || '').trim()} ${el.dataset.addTok}` }); render(); }));
  const tplEl = document.getElementById('hf-cfg-tpl'); if (tplEl) tplEl.addEventListener('blur', (e) => updateCfg({ ttsTemplate: e.target.value }));
  root.querySelectorAll('[data-interval]').forEach((el) => el.addEventListener('click', async () => { await updateCfg({ intervalMinutes: Number(el.dataset.interval) }); render(); }));
  const shEl = document.getElementById('hf-cfg-sh'); if (shEl) shEl.addEventListener('change', (e) => updateCfg({ startHour: Number(e.target.value) }));
  const ehEl = document.getElementById('hf-cfg-eh'); if (ehEl) ehEl.addEventListener('change', (e) => updateCfg({ endHour: Number(e.target.value) }));
  root.querySelectorAll('[data-day-bit]').forEach((el) => el.addEventListener('click', async () => { const next = (state.cfg.activeDaysMask ?? 0x7f) ^ (1 << Number(el.dataset.dayBit)); if (next !== 0) { await updateCfg({ activeDaysMask: next }); render(); } }));
  root.querySelectorAll('[data-chime]').forEach((el) => el.addEventListener('click', async () => { playChime(el.dataset.chime); await updateCfg({ chimeSound: el.dataset.chime }); render(); }));
  const rateEl = document.getElementById('hf-cfg-rate'); if (rateEl) rateEl.addEventListener('change', (e) => updateCfg({ ttsRate: Number(e.target.value) }));
  const pitchEl = document.getElementById('hf-cfg-pitch'); if (pitchEl) pitchEl.addEventListener('change', (e) => updateCfg({ ttsPitch: Number(e.target.value) }));
  root.querySelectorAll('[data-voice-mode]').forEach((el) => el.addEventListener('click', async () => { await updateCfg({ voiceMode: el.dataset.voiceMode }); render(); }));
  root.querySelectorAll('[data-prov]').forEach((el) => el.addEventListener('click', async () => { await updateCfg({ voiceToEnProvider: el.dataset.prov }); render(); }));
  const kg = document.getElementById('hf-key-gem'); if (kg) kg.addEventListener('blur', (e) => { state.localKeys.gemini = e.target.value; saveLocalApiKeys(state.localKeys); showToast('API key saved locally'); });
  const ko = document.getElementById('hf-key-oai'); if (ko) ko.addEventListener('blur', (e) => { state.localKeys.openai = e.target.value; saveLocalApiKeys(state.localKeys); showToast('API key saved locally'); });
  const c24 = document.getElementById('hf-cfg-24h'); if (c24) c24.addEventListener('change', (e) => updateCfg({ diaryDefaultFullDay: e.target.checked }));

  // Voice Studio clips
  root.querySelectorAll('[data-clip-play]').forEach((el) => el.addEventListener('click', () => { const c = state.voiceClips[el.dataset.clipPlay]; if (c) playDataUrl(`data:${c.mimeType};base64,${c.audioBase64}`); }));
  root.querySelectorAll('[data-clip-del]').forEach((el) => el.addEventListener('click', async () => { await deleteVoiceClip(el.dataset.clipDel); render(); }));
  root.querySelectorAll('[data-clip-up]').forEach((el) => el.addEventListener('click', () => { uploadSlot = el.dataset.clipUp; document.getElementById('hf-clip-file')?.click(); }));
  const cf = document.getElementById('hf-clip-file');
  if (cf) cf.addEventListener('change', async (e) => {
    const f = e.target.files?.[0]; e.target.value = '';
    if (!f) return;
    if (f.size > 480000) { showToast('Keep clips under 480 KB (~20s compressed audio)'); return; }
    const base64 = await blobToBase64(f);
    await saveVoiceClip({ slot: uploadSlot, mimeType: f.type || 'audio/mpeg', durationSec: 0, sizeBytes: f.size, audioBase64: base64 });
    showToast(`Uploaded clip for ${uploadSlot}`); render();
  });
  root.querySelectorAll('[data-clip-rec]').forEach((el) => el.addEventListener('click', async () => {
    const slot = el.dataset.clipRec;
    if (state.recSlot === slot && studioRec) {
      const clip = await studioRec.stop(); studioRec = null; state.recSlot = null; state.recSec = 0;
      if (clip && clip.base64.length <= 680000) {
        await saveVoiceClip({ slot, mimeType: clip.mimeType, durationSec: clip.durationSec, sizeBytes: clip.sizeBytes, audioBase64: clip.base64 });
        showToast(`Saved clip: ${slot}`);
      } else if (clip) showToast('Clip too large — keep under 25s');
      render();
      return;
    }
    try {
      studioRec = createVoiceRecorder(28, (sec) => { state.recSec = sec; const btn = root.querySelector(`[data-clip-rec="${slot}"]`); if (btn) btn.innerHTML = `${svgIcon('mic', 12)} ${sec.toFixed(0)}s`; });
      await studioRec.start(); state.recSlot = slot; state.recSec = 0; render();
    } catch (_) { showToast('Microphone access denied'); }
  }));

  // Overlays wiring
  const pi = document.getElementById('hf-pal-input');
  if (pi) pi.addEventListener('input', (e) => { state.paletteQuery = e.target.value; render(); setTimeout(() => { const x = document.getElementById('hf-pal-input'); if (x) { x.focus(); x.setSelectionRange(state.paletteQuery.length, state.paletteQuery.length); } }, 0); });
  root.querySelectorAll('[data-exp-preset]').forEach((el) => el.addEventListener('click', () => {
    const p = el.dataset.expPreset; state.expPreset = p;
    const d = dateFromKey(state.selectedDate);
    if (p === 'weekly') [state.expStart, state.expEnd] = weekRangeMonSun(state.selectedDate);
    else if (p === 'monthly') [state.expStart, state.expEnd] = monthRange(d.getFullYear(), d.getMonth());
    else if (p === 'quarterly') [state.expStart, state.expEnd] = fyQuarterRange(fyStartYearForDate(state.selectedDate), state.expQuarter);
    else if (p === 'annual') [state.expStart, state.expEnd] = annualRange(state.expFyMode ? fyStartYearForDate(state.selectedDate) : d.getFullYear(), state.expFyMode);
    render();
  }));
  root.querySelectorAll('[data-exp-q]').forEach((el) => el.addEventListener('click', () => {
    state.expQuarter = Number(el.dataset.expQ);
    [state.expStart, state.expEnd] = fyQuarterRange(fyStartYearForDate(state.selectedDate), state.expQuarter);
    render();
  }));
  root.querySelectorAll('[data-exp-fy]').forEach((el) => el.addEventListener('click', () => {
    state.expFyMode = el.dataset.expFy === '1';
    const d = dateFromKey(state.selectedDate);
    [state.expStart, state.expEnd] = annualRange(state.expFyMode ? fyStartYearForDate(state.selectedDate) : d.getFullYear(), state.expFyMode);
    render();
  }));
  root.querySelectorAll('[data-exp-fmt]').forEach((el) => el.addEventListener('click', () => { state.expFormat = el.dataset.expFmt; render(); }));
  root.querySelectorAll('[data-exp-cat]').forEach((el) => el.addEventListener('click', () => {
    const c = el.dataset.expCat;
    if (state.expCats.has(c)) state.expCats.delete(c); else state.expCats.add(c);
    render();
  }));
  const es = document.getElementById('hf-exp-s'); if (es) es.addEventListener('change', (e) => { state.expStart = e.target.value; render(); });
  const ee = document.getElementById('hf-exp-e'); if (ee) ee.addEventListener('change', (e) => { state.expEnd = e.target.value; render(); });
  const ete = document.getElementById('hf-exp-te'); if (ete) ete.addEventListener('change', (e) => { state.expIncludeTelugu = e.target.checked; });
  const est = document.getElementById('hf-exp-st'); if (est) est.addEventListener('change', (e) => { state.expIncludeStats = e.target.checked; });
}

if ('serviceWorker' in navigator) {
  window.addEventListener('load', () => navigator.serviceWorker.register('/sw.js').catch(() => {}));
}

render();
