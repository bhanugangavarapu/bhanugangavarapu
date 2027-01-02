export const THEMES = [
  {
    id: 'liquid_prism',
    name: 'Aurora Glass',
    tagline: 'Cobalt prism & cyan refraction',
    bg: '/assets/bg_liquid_prism.jpg',
    isLight: false,
    scrim: 'rgba(6, 12, 28, 0.36)',
    glass: 'rgba(18, 28, 56, 0.50)',
    glassStrong: 'rgba(14, 22, 46, 0.68)',
    border: 'rgba(186, 230, 253, 0.24)',
    text: '#F8FAFC',
    textSec: '#CBD5E1',
    textMuted: '#94A3B8',
    accent: '#38BDF8',
    accent2: '#A855F7',
    onAccent: '#061224',
    success: '#34D399',
    warning: '#FBBF24',
    danger: '#FB7185',
  },
  {
    id: 'cloud_alabaster',
    name: 'Frosted Pearl',
    tagline: 'Airy daylight alabaster glass',
    bg: '/assets/bg_cloud_alabaster.jpg',
    isLight: true,
    scrim: 'rgba(241, 245, 249, 0.28)',
    glass: 'rgba(255, 255, 255, 0.62)',
    glassStrong: 'rgba(255, 255, 255, 0.78)',
    border: 'rgba(15, 23, 42, 0.12)',
    text: '#0F172A',
    textSec: '#334155',
    textMuted: '#64748B',
    accent: '#0284C7',
    accent2: '#7C3AED',
    onAccent: '#FFFFFF',
    success: '#059669',
    warning: '#D97706',
    danger: '#E11D48',
  },
  {
    id: 'graphite_titanium',
    name: 'Obsidian',
    tagline: 'Smoked titanium & electric violet',
    bg: '/assets/bg_graphite_titanium.jpg',
    isLight: false,
    scrim: 'rgba(4, 6, 12, 0.44)',
    glass: 'rgba(18, 20, 30, 0.56)',
    glassStrong: 'rgba(14, 16, 24, 0.76)',
    border: 'rgba(226, 232, 240, 0.16)',
    text: '#F8FAFC',
    textSec: '#CBD5E1',
    textMuted: '#94A3B8',
    accent: '#818CF8',
    accent2: '#C084FC',
    onAccent: '#0F0A24',
    success: '#34D399',
    warning: '#FBBF24',
    danger: '#FB7185',
  },
  {
    id: 'solar_ember',
    name: 'Sunset Amber',
    tagline: 'Warm amber & molten coral silk',
    bg: '/assets/bg_solar_ember.jpg',
    isLight: false,
    scrim: 'rgba(24, 10, 12, 0.36)',
    glass: 'rgba(46, 20, 24, 0.50)',
    glassStrong: 'rgba(36, 14, 18, 0.70)',
    border: 'rgba(254, 215, 170, 0.24)',
    text: '#FFF7ED',
    textSec: '#FED7AA',
    textMuted: '#FDBA74',
    accent: '#FB923C',
    accent2: '#F472B6',
    onAccent: '#230A04',
    success: '#4ADE80',
    warning: '#FDE047',
    danger: '#FB7185',
  },
  {
    id: 'alpine_sage',
    name: 'Emerald Zen',
    tagline: 'Deep forest moss & seafoam glass',
    bg: '/assets/bg_alpine_sage.jpg',
    isLight: false,
    scrim: 'rgba(6, 20, 16, 0.36)',
    glass: 'rgba(14, 38, 32, 0.52)',
    glassStrong: 'rgba(10, 30, 25, 0.72)',
    border: 'rgba(167, 243, 208, 0.22)',
    text: '#ECFDF5',
    textSec: '#A7F3D0',
    textMuted: '#6EE7B7',
    accent: '#34D399',
    accent2: '#2DD4BF',
    onAccent: '#032018',
    success: '#4ADE80',
    warning: '#FBBF24',
    danger: '#FB7185',
  },
  {
    id: 'lavender_haze',
    name: 'Sakura Mist',
    tagline: 'Soft rose-quartz & lilac fog',
    bg: '/assets/bg_lavender_haze.jpg',
    isLight: true,
    scrim: 'rgba(253, 242, 248, 0.28)',
    glass: 'rgba(255, 250, 253, 0.62)',
    glassStrong: 'rgba(255, 248, 252, 0.80)',
    border: 'rgba(131, 24, 67, 0.12)',
    text: '#3B0764',
    textSec: '#6B21A8',
    textMuted: '#9333EA',
    accent: '#EC4899',
    accent2: '#8B5CF6',
    onAccent: '#FFFFFF',
    success: '#059669',
    warning: '#D97706',
    danger: '#E11D48',
  },
];

export const themeById = (id) => THEMES.find((t) => t.id === id) || THEMES[0];

export const DIARY_CATEGORIES = [
  { name: 'Work', color: '#38BDF8' },
  { name: 'Meeting', color: '#A855F7' },
  { name: 'Personal', color: '#F472B6' },
  { name: 'Health', color: '#34D399' },
  { name: 'Break', color: '#FBBF24' },
  { name: 'Idea', color: '#818CF8' },
  { name: 'Family', color: '#FB7185' },
  { name: 'Study', color: '#2DD4BF' },
];

export const categoryColor = (name) =>
  (DIARY_CATEGORIES.find((c) => c.name === name) || DIARY_CATEGORIES[0]).color;

export const MOODS = [
  { name: 'Great', color: '#34D399' },
  { name: 'Good', color: '#38BDF8' },
  { name: 'Okay', color: '#FBBF24' },
  { name: 'Tired', color: '#94A3B8' },
  { name: 'Stressed', color: '#FB7185' },
];

export const moodColor = (name) =>
  (MOODS.find((m) => m.name === name) || { color: '#94A3B8' }).color;

export const NOTE_CATEGORIES = ['Idea', 'Decision', 'Stakeholder', 'Backlog', 'Bug', 'Follow-up'];

export const CHIMES = [
  { id: 'crystal', label: 'Crystal Bell', src: '/assets/chime_crystal.wav' },
  { id: 'marimba', label: 'Soft Marimba', src: '/assets/chime_marimba.wav' },
  { id: 'bowl', label: 'Singing Bowl', src: '/assets/chime_bowl.wav' },
  { id: 'ping', label: 'Gentle Ping', src: '/assets/chime_ping.wav' },
];

export const DEFAULT_CONFIG = {
  intervalMinutes: 60,
  alignToHour: true,
  startHour: 9,
  startMinute: 0,
  endHour: 21,
  endMinute: 0,
  activeDaysMask: 0x7f,
  remindersEnabled: true,
  pausedUntilMs: 0,
  chimeEnabled: true,
  chimeSound: 'crystal',
  ttsEnabled: true,
  voiceMode: 'tts',
  ttsTemplate: 'It is {time}.',
  ttsRate: 0.96,
  ttsPitch: 1.0,
  vibrateEnabled: true,
  silentPolicy: 'adaptive',
  snoozeMinutes: 10,
  themeId: 'liquid_prism',
  announceTarget: 'both', // 'phone' | 'laptop' | 'both'
  diaryDefaultFullDay: false,
  diaryLockEnabled: false,
  diaryPinHash: '',
  diaryPinSalt: '',
  dictationLangDefault: 'auto',
  voiceToEnProvider: 'auto',
  updatedAtMs: 0,
};

// ===== Date & 15-min Slot Helpers =====
export function pad2(n) { return String(n).padStart(2, '0'); }

export function keyFromDate(d) {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}

export function todayKey() { return keyFromDate(new Date()); }

export function dateFromKey(key) {
  if (!key || key.length !== 10) return new Date();
  const [y, m, d] = key.split('-').map(Number);
  return new Date(y, m - 1, d, 12, 0, 0, 0);
}

export function addDaysKey(key, delta) {
  const d = dateFromKey(key);
  d.setDate(d.getDate() + delta);
  return keyFromDate(d);
}

export function currentSlotNow() {
  const d = new Date();
  return Math.min(95, d.getHours() * 4 + Math.floor(d.getMinutes() / 15));
}

export function formatSlot(slot) {
  const clamped = Math.max(0, Math.min(96, slot));
  if (clamped === 96) return '12:00 AM';
  const totalMin = clamped * 15;
  const h24 = Math.floor(totalMin / 60);
  const m = totalMin % 60;
  const h12 = h24 % 12 || 12;
  return `${h12}:${pad2(m)} ${h24 < 12 ? 'AM' : 'PM'}`;
}

export function formatRange(startSlot, spanSlots) {
  return `${formatSlot(startSlot)} – ${formatSlot(Math.min(96, startSlot + Math.max(1, spanSlots)))}`;
}

export function formatDurationSlots(spanSlots) {
  const mins = Math.max(1, spanSlots) * 15;
  if (mins < 60) return `${mins}m`;
  const h = Math.floor(mins / 60);
  const r = mins % 60;
  return r === 0 ? `${h}h` : `${h}h ${r}m`;
}

export function formatReadableDate(key) {
  const d = dateFromKey(key);
  return d.toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric', year: 'numeric' });
}

export function shortDate(key) {
  const d = dateFromKey(key);
  return d.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
}

export function weekRangeMonSun(anchorKey) {
  const d = dateFromKey(anchorKey);
  const dow = d.getDay(); // 0=Sun..6=Sat
  const delta = dow === 0 ? 6 : dow - 1;
  const mon = new Date(d); mon.setDate(d.getDate() - delta);
  const sun = new Date(mon); sun.setDate(mon.getDate() + 6);
  return [keyFromDate(mon), keyFromDate(sun)];
}

export function monthRange(year, month0) {
  const s = new Date(year, month0, 1, 12);
  const e = new Date(year, month0 + 1, 0, 12);
  return [keyFromDate(s), keyFromDate(e)];
}

export function fyStartYearForDate(key) {
  const d = dateFromKey(key);
  return d.getMonth() >= 3 ? d.getFullYear() : d.getFullYear() - 1;
}

export function fyQuarterForDate(key) {
  const m = dateFromKey(key).getMonth();
  if (m >= 3 && m <= 5) return 1;
  if (m >= 6 && m <= 8) return 2;
  if (m >= 9) return 3;
  return 4;
}

export function fyQuarterRange(fyStartYear, q) {
  const ranges = {
    1: [monthRange(fyStartYear, 3)[0], monthRange(fyStartYear, 5)[1]],
    2: [monthRange(fyStartYear, 6)[0], monthRange(fyStartYear, 8)[1]],
    3: [monthRange(fyStartYear, 9)[0], monthRange(fyStartYear, 11)[1]],
    4: [monthRange(fyStartYear + 1, 0)[0], monthRange(fyStartYear + 1, 2)[1]],
  };
  return ranges[Math.max(1, Math.min(4, q))];
}

export function annualRange(year, fyMode) {
  return fyMode
    ? [`${year}-04-01`, `${year + 1}-03-31`]
    : [`${year}-01-01`, `${year}-12-31`];
}

export function computeNextAlarmMs(cfg, fromMs = Date.now()) {
  if (!cfg.remindersEnabled) return 0;
  const base = Math.max(fromMs, cfg.pausedUntilMs || 0);
  const interval = Math.max(5, Math.min(720, cfg.intervalMinutes || 60));
  const startMin = (cfg.startHour ?? 9) * 60 + (cfg.startMinute ?? 0);
  let endMin = (cfg.endHour ?? 21) * 60 + (cfg.endMinute ?? 0);
  if (endMin <= startMin) endMin = startMin + 60;

  const d = new Date(base);
  d.setSeconds(0, 0);
  if (cfg.alignToHour && ((interval < 60 && 60 % interval === 0) || interval % 60 === 0)) {
    if (interval < 60) {
      const m = d.getMinutes();
      d.setMinutes(0);
      d.setMinutes((Math.floor(m / interval) + 1) * interval);
    } else {
      const stepH = Math.max(1, interval / 60);
      d.setMinutes(0);
      d.setHours(d.getHours() + 1);
      for (let i = 0; i < 24; i++) {
        if (((d.getHours() - (cfg.startHour ?? 9)) % stepH + stepH) % stepH === 0) break;
        d.setHours(d.getHours() + 1);
      }
    }
  } else {
    d.setMinutes(d.getMinutes() + interval);
  }
  if (d.getTime() <= fromMs + 1000) d.setMinutes(d.getMinutes() + interval);

  for (let i = 0; i < 40; i++) {
    const dow = d.getDay(); // 0=Sun..6=Sat
    const bit = dow === 0 ? 6 : dow - 1;
    const curMin = d.getHours() * 60 + d.getMinutes();
    if (!((cfg.activeDaysMask ?? 0x7f) & (1 << bit)) || curMin > endMin) {
      d.setDate(d.getDate() + 1);
      d.setHours(cfg.startHour ?? 9, cfg.startMinute ?? 0, 0, 0);
      continue;
    }
    if (curMin < startMin) d.setHours(cfg.startHour ?? 9, cfg.startMinute ?? 0, 0, 0);
    if (d.getTime() > base) return d.getTime();
    d.setMinutes(d.getMinutes() + interval);
  }
  return d.getTime();
}

export function buildSpeechText(cfg, tsMs, openTasks = []) {
  const d = new Date(tsMs);
  const min = d.getMinutes();
  const timeStr = d.toLocaleTimeString(undefined, min === 0 ? { hour: 'numeric', hour12: true } : { hour: 'numeric', minute: '2-digit', hour12: true });
  const hourStr = d.toLocaleTimeString(undefined, { hour: 'numeric', hour12: true });
  const dayStr = d.toLocaleDateString(undefined, { weekday: 'long' });
  const tpl = (cfg.ttsTemplate || 'It is {time}.').trim();
  const hasTime = tpl.includes('{time}') || tpl.includes('{hour}');
  const count = openTasks.length;
  const countPhrase = count === 0 ? 'no open tasks' : count === 1 ? '1 open task' : `${count} open tasks`;
  const topPhrase = openTasks[0]?.title || openTasks[0]?.body?.split('\n')[0] || 'all caught up';
  const rendered = tpl
    .replaceAll('{time}', timeStr)
    .replaceAll('{hour}', hourStr)
    .replaceAll('{day}', dayStr)
    .replaceAll('{task_count}', countPhrase)
    .replaceAll('{top_task}', topPhrase);
  return hasTime ? rendered : `It is ${timeStr}. ${rendered}`;
}

export function naturalTimePhrase(tsMs) {
  const d = new Date(tsMs);
  const h = d.getHours();
  const m = d.getMinutes();
  const h12 = h % 12 || 12;
  const part = h < 5 ? 'at night' : h < 12 ? 'in the morning' : h < 17 ? 'in the afternoon' : h < 21 ? 'in the evening' : 'at night';
  if (m === 0) return `It's ${h12} o'clock ${part}.`;
  return `It's ${h12}:${pad2(m)} ${part}.`;
}

export async function hashPin(salt, pin) {
  const data = new TextEncoder().encode(`${salt}:${pin}`);
  const buf = await crypto.subtle.digest('SHA-256', data);
  return Array.from(new Uint8Array(buf)).map((b) => b.toString(16).padStart(2, '0')).join('');
}

export function randomSalt() {
  const arr = new Uint8Array(12);
  crypto.getRandomValues(arr);
  return Array.from(arr).map((b) => b.toString(16).padStart(2, '0')).join('');
}
