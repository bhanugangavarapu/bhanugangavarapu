import { CHIMES, naturalTimePhrase } from './themes.js';

const API_KEY_STORAGE = 'hourflow_local_api_keys_v1';

export function loadLocalApiKeys() {
  try {
    return JSON.parse(localStorage.getItem(API_KEY_STORAGE) || '{"gemini":"","openai":""}');
  } catch (_) {
    return { gemini: '', openai: '' };
  }
}

export function saveLocalApiKeys(keys) {
  try {
    localStorage.setItem(API_KEY_STORAGE, JSON.stringify({
      gemini: (keys.gemini || '').trim(),
      openai: (keys.openai || '').trim(),
    }));
  } catch (_) {}
}

export function hasTeluguScript(str = '') {
  return /[\u0C00-\u0C7F]/.test(str);
}

// ===== Chime, Personal Clip & TTS Playback =====
let activeAudio = null;

export function playChime(soundId) {
  return new Promise((resolve) => {
    try {
      const ch = CHIMES.find((c) => c.id === soundId) || CHIMES[0];
      const audio = new Audio(ch.src);
      activeAudio = audio;
      audio.onended = () => resolve();
      audio.onerror = () => resolve();
      audio.play().catch(() => resolve());
    } catch (_) {
      resolve();
    }
  });
}

export function playDataUrl(dataUrl) {
  return new Promise((resolve) => {
    try {
      if (activeAudio) { activeAudio.pause(); activeAudio = null; }
      const audio = new Audio(dataUrl);
      activeAudio = audio;
      audio.onended = () => resolve();
      audio.onerror = () => resolve();
      audio.play().catch(() => resolve());
    } catch (_) {
      resolve();
    }
  });
}

export function speakTts(text, rate = 0.96, pitch = 1.0) {
  return new Promise((resolve) => {
    if (!('speechSynthesis' in window) || !text) { resolve(); return; }
    try {
      window.speechSynthesis.cancel();
      const u = new SpeechSynthesisUtterance(text);
      u.rate = Math.max(0.6, Math.min(1.6, rate));
      u.pitch = Math.max(0.7, Math.min(1.4, pitch));
      u.onend = () => resolve();
      u.onerror = () => resolve();
      window.speechSynthesis.speak(u);
      setTimeout(resolve, 18000);
    } catch (_) {
      resolve();
    }
  });
}

export async function playAnnouncement(cfg, speechText, tsMs, voiceClipsMap, forcePlay = false) {
  if (!forcePlay && cfg.announceTarget === 'phone') return;
  if (cfg.chimeEnabled) await playChime(cfg.chimeSound);
  if (!cfg.ttsEnabled && !forcePlay) return;

  const mode = cfg.voiceMode || 'tts';
  const hr = new Date(tsMs).getHours();
  const hourSlot = `hour_${String(hr).padStart(2, '0')}`;
  const hourClip = voiceClipsMap?.[hourSlot];
  const defClip = voiceClipsMap?.phrase_default;

  if (mode === 'clock_pack' && hourClip?.audioBase64) {
    await playDataUrl(`data:${hourClip.mimeType};base64,${hourClip.audioBase64}`);
    return;
  }
  if ((mode === 'phrase_plus_time' || mode === 'clock_pack') && defClip?.audioBase64) {
    await playDataUrl(`data:${defClip.mimeType};base64,${defClip.audioBase64}`);
    await speakTts(naturalTimePhrase(tsMs), cfg.ttsRate, cfg.ttsPitch);
    return;
  }
  await speakTts(speechText, cfg.ttsRate, cfg.ttsPitch);
}

// ===== Browser Notification helper =====
export async function ensureNotificationPermission() {
  if (!('Notification' in window)) return 'unsupported';
  if (Notification.permission === 'granted') return 'granted';
  try { return await Notification.requestPermission(); } catch (_) { return 'denied'; }
}

export function showWebNotification(title, body) {
  try {
    if ('Notification' in window && Notification.permission === 'granted') {
      new Notification(title, { body, icon: '/assets/icon.jpg' });
    }
  } catch (_) {}
}

// ===== Web Audio Recording (Voice Studio & Audio-to-English) =====
export function createVoiceRecorder(maxSeconds = 30, onTick = () => {}) {
  let mediaRecorder = null;
  let stream = null;
  let chunks = [];
  let timer = null;
  let startMs = 0;

  return {
    async start() {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const preferred = ['audio/webm;codecs=opus', 'audio/mp4', 'audio/webm', 'audio/ogg'];
      const mimeType = preferred.find((m) => window.MediaRecorder?.isTypeSupported?.(m)) || '';
      mediaRecorder = mimeType ? new MediaRecorder(stream, { mimeType, audioBitsPerSecond: 32000 }) : new MediaRecorder(stream);
      chunks = [];
      startMs = Date.now();
      mediaRecorder.ondataavailable = (e) => { if (e.data && e.data.size > 0) chunks.push(e.data); };
      mediaRecorder.start(250);
      timer = setInterval(() => {
        const sec = (Date.now() - startMs) / 1000;
        onTick(sec);
        if (sec >= maxSeconds) this.stop();
      }, 250);
    },
    stop() {
      return new Promise((resolve) => {
        clearInterval(timer);
        if (!mediaRecorder || mediaRecorder.state === 'inactive') {
          stream?.getTracks().forEach((t) => t.stop());
          resolve(null);
          return;
        }
        const mimeType = mediaRecorder.mimeType || 'audio/webm';
        mediaRecorder.onstop = async () => {
          const blob = new Blob(chunks, { type: mimeType });
          const durationSec = Math.max(0.5, (Date.now() - startMs) / 1000);
          stream?.getTracks().forEach((t) => t.stop());
          const base64 = await blobToBase64(blob);
          resolve({ blob, base64, mimeType, sizeBytes: blob.size, durationSec });
        };
        mediaRecorder.stop();
      });
    },
    cancel() {
      clearInterval(timer);
      try { if (mediaRecorder && mediaRecorder.state !== 'inactive') mediaRecorder.stop(); } catch (_) {}
      stream?.getTracks().forEach((t) => t.stop());
    },
  };
}

export function blobToBase64(blob) {
  return new Promise((resolve, reject) => {
    const r = new FileReader();
    r.onloadend = () => {
      const s = String(r.result || '');
      resolve(s.includes(',') ? s.split(',')[1] : s);
    };
    r.onerror = reject;
    r.readAsDataURL(blob);
  });
}

// ===== Bilingual English & Telugu ("Tenglish") -> English =====
export async function translateToEnglishIfNeeded(text, langCode, provider = 'auto') {
  const clean = (text || '').trim();
  if (!clean) return { englishText: '', originalTeluguText: '', sourceLang: 'en', engine: 'none' };
  const keys = loadLocalApiKeys();
  const isTe = hasTeluguScript(clean) || langCode === 'te-IN';
  const hasCloud = Boolean(keys.gemini || keys.openai);

  if (!isTe && !(langCode === 'auto' && hasCloud)) {
    return { englishText: clean, originalTeluguText: '', sourceLang: 'en', engine: 'speech' };
  }

  const pickGemini = (provider === 'gemini' && keys.gemini) || (provider === 'auto' && keys.gemini);
  const pickOpenAi = (provider === 'openai' && keys.openai) || (provider === 'auto' && !keys.gemini && keys.openai);

  if (pickGemini) {
    try {
      const r = await callGeminiTextToEnglish(keys.gemini, clean, isTe);
      if (r.englishText) return r;
    } catch (_) {}
  }
  if (pickOpenAi) {
    try {
      const r = await callOpenAiTextToEnglish(keys.openai, clean, isTe);
      if (r.englishText) return r;
    } catch (_) {}
  }
  if (hasTeluguScript(clean)) {
    try {
      const res = await fetch(`https://api.mymemory.translated.net/get?q=${encodeURIComponent(clean)}&langpair=te|en`);
      const data = await res.json();
      const en = data?.responseData?.translatedText?.trim();
      if (en) return { englishText: en, originalTeluguText: clean, sourceLang: 'te', engine: 'mymemory' };
    } catch (_) {}
    return { englishText: clean, originalTeluguText: clean, sourceLang: 'te', engine: 'offline_raw' };
  }
  return { englishText: clean, originalTeluguText: '', sourceLang: 'en', engine: 'speech' };
}

export async function transcribeAudioToEnglish(base64, mimeType, provider = 'auto') {
  const keys = loadLocalApiKeys();
  const pickGemini = (provider === 'gemini' && keys.gemini) || (provider !== 'openai' && keys.gemini);
  const pickOpenAi = (provider === 'openai' && keys.openai) || (!pickGemini && keys.openai);
  if (pickGemini) {
    return callGeminiAudioToEnglish(keys.gemini, base64, mimeType);
  }
  if (pickOpenAi) {
    return callOpenAiAudioToEnglish(keys.openai, base64, mimeType);
  }
  throw new Error('Add a Gemini or OpenAI API key in Settings → Language for audio-to-English conversion.');
}

async function callGeminiTextToEnglish(apiKey, text, isTe) {
  const prompt = `Convert the following text (English, Telugu, or mixed Tenglish) into clean natural English. Return ONLY JSON: {"english":"...","original":"...","language":"en|te|mixed"}. Set "original" to exact input if Telugu/Tenglish, else "".\n\nInput:\n${text}`;
  const resp = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${encodeURIComponent(apiKey)}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      contents: [{ parts: [{ text: prompt }] }],
      generationConfig: { temperature: 0.1, responseMimeType: 'application/json' },
    }),
  });
  if (!resp.ok) throw new Error(`Gemini HTTP ${resp.status}`);
  const data = await resp.json();
  const raw = data?.candidates?.[0]?.content?.parts?.[0]?.text || '';
  return parseJsonTranslation(raw, 'gemini', isTe ? text : '');
}

async function callGeminiAudioToEnglish(apiKey, base64, mimeType) {
  const prompt = 'Listen carefully to this audio (English, Telugu, or mixed Tenglish). Return ONLY JSON: {"english":"clean natural English translation/transcription","original":"exact Telugu script transcript if Telugu/Tenglish was spoken else empty string","language":"en|te|mixed"}.';
  const resp = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${encodeURIComponent(apiKey)}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      contents: [{ parts: [{ text: prompt }, { inline_data: { mime_type: mimeType || 'audio/webm', data: base64 } }] }],
      generationConfig: { temperature: 0.1, responseMimeType: 'application/json' },
    }),
  });
  if (!resp.ok) throw new Error(`Gemini HTTP ${resp.status}`);
  const data = await resp.json();
  const raw = data?.candidates?.[0]?.content?.parts?.[0]?.text || '';
  return parseJsonTranslation(raw, 'gemini_audio', '');
}

async function callOpenAiTextToEnglish(apiKey, text, isTe) {
  const resp = await fetch('https://api.openai.com/v1/chat/completions', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${apiKey}` },
    body: JSON.stringify({
      model: 'gpt-4o-mini',
      temperature: 0.1,
      response_format: { type: 'json_object' },
      messages: [
        { role: 'system', content: 'Convert English, Telugu, or mixed Tenglish to clean English JSON: {"english":"...","original":"...","language":"en|te|mixed"}.' },
        { role: 'user', content: text },
      ],
    }),
  });
  if (!resp.ok) throw new Error(`OpenAI HTTP ${resp.status}`);
  const data = await resp.json();
  return parseJsonTranslation(data?.choices?.[0]?.message?.content || '', 'openai', isTe ? text : '');
}

async function callOpenAiAudioToEnglish(apiKey, base64, mimeType) {
  const bin = atob(base64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  const blob = new Blob([bytes], { type: mimeType || 'audio/webm' });
  const ext = (mimeType || '').includes('mp4') ? 'm4a' : 'webm';
  const fd = new FormData();
  fd.append('model', 'whisper-1');
  fd.append('prompt', 'Audio may be English, Telugu, or mixed Tenglish. Translate to clean English.');
  fd.append('file', blob, `clip.${ext}`);
  const resp = await fetch('https://api.openai.com/v1/audio/translations', {
    method: 'POST',
    headers: { Authorization: `Bearer ${apiKey}` },
    body: fd,
  });
  if (!resp.ok) throw new Error(`OpenAI HTTP ${resp.status}`);
  const data = await resp.json();
  return { englishText: (data.text || '').trim(), originalTeluguText: '', sourceLang: 'en', engine: 'openai_whisper' };
}

function parseJsonTranslation(raw, engine, fallbackOrig) {
  try {
    const cleaned = raw.replace(/^```json\s*/i, '').replace(/```$/, '').trim();
    const o = JSON.parse(cleaned);
    const en = (o.english || '').trim() || fallbackOrig;
    const lang = o.language || 'en';
    let orig = (o.original || '').trim();
    if (lang === 'en' && orig.toLowerCase() === en.toLowerCase()) orig = '';
    return { englishText: en, originalTeluguText: orig, sourceLang: lang, engine };
  } catch (_) {
    return { englishText: raw.trim() || fallbackOrig, originalTeluguText: fallbackOrig, sourceLang: fallbackOrig ? 'mixed' : 'en', engine };
  }
}

export function startBrowserDictation(langCode = 'auto', onStatus = () => {}, onResult = () => {}, onError = () => {}) {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) {
    onError('Browser speech recognition unavailable — use Chrome/Edge/Safari or Record Audio.');
    return null;
  }
  const sr = new SR();
  sr.lang = langCode === 'te-IN' ? 'te-IN' : 'en-IN';
  sr.interimResults = false;
  sr.maxAlternatives = 1;
  onStatus(`Listening (${langCode === 'te-IN' ? 'TE' : langCode === 'en-IN' ? 'EN' : 'Auto'})…`);
  sr.onresult = (e) => {
    const spoken = e.results?.[0]?.[0]?.transcript || '';
    onResult(spoken);
  };
  sr.onerror = (e) => onError(e.error === 'not-allowed' ? 'Microphone permission denied' : 'Voice capture stopped');
  sr.onend = () => onStatus('');
  try { sr.start(); return sr; } catch (_) { onError('Could not start microphone'); return null; }
}
