package com.hourflow.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * App-wide Bilingual Voice-to-English helper (English + Telugu + mixed "Tenglish" -> English).
 * Preserves the original Telugu transcript when Telugu was spoken.
 *
 * Supported providers:
 *   - Gemini API (inline .m4a audio -> clean English + original Telugu JSON in 1 call)
 *   - OpenAI API (whisper-1 /audio/translations for audio, gpt-4o-mini for text translation)
 *   - Free Device SpeechRecognizer (en-IN / te-IN) + MyMemory HTTPS te|en fallback (zero key)
 */
public class BilingualVoiceHelper {
    public static final String PROVIDER_AUTO = "auto";
    public static final String PROVIDER_GEMINI = "gemini";
    public static final String PROVIDER_OPENAI = "openai";
    public static final String PROVIDER_FREE = "free_stt";

    public static final String LANG_AUTO = "auto";
    public static final String LANG_EN = "en-IN";
    public static final String LANG_TE = "te-IN";

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int MAX_AUDIO_BYTES = 14 * 1024 * 1024; // 14 MB cap for API upload

    public static class Result {
        public final boolean ok;
        public final String englishText;
        public final String originalTeluguText;
        public final String sourceLang; // "en", "te", "mixed"
        public final String engineUsed;
        public final String errorMessage;

        public Result(boolean ok, String englishText, String originalTeluguText,
                      String sourceLang, String engineUsed, String errorMessage) {
            this.ok = ok;
            this.englishText = englishText == null ? "" : englishText.trim();
            this.originalTeluguText = originalTeluguText == null ? "" : originalTeluguText.trim();
            this.sourceLang = sourceLang == null ? "en" : sourceLang;
            this.engineUsed = engineUsed == null ? "" : engineUsed;
            this.errorMessage = errorMessage == null ? "" : errorMessage;
        }
    }

    public interface Callback {
        void onComplete(Result result);
    }

    public interface StatusCallback {
        void onStatus(String message);
    }

    public static boolean hasTeluguScript(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0C00 && c <= 0x0C7F) return true;
        }
        return false;
    }

    public static String providerLabel(String p) {
        if (PROVIDER_GEMINI.equals(p)) return "Gemini AI Audio/Text";
        if (PROVIDER_OPENAI.equals(p)) return "OpenAI Whisper/GPT";
        if (PROVIDER_FREE.equals(p)) return "Free Device STT + Translate";
        return "Auto (Best Available)";
    }

    public static String providerDesc(String p) {
        if (PROVIDER_GEMINI.equals(p)) return "Best accuracy for Telugu & mixed Tenglish (.m4a + live text)";
        if (PROVIDER_OPENAI.equals(p)) return "Uses Whisper audio translation + GPT text cleanup";
        if (PROVIDER_FREE.equals(p)) return "No API key needed — uses phone mic + free te→en lookup";
        return "Uses Gemini/OpenAI if key is set, else free device STT + translate";
    }

    public static String langLabel(String code) {
        if (LANG_TE.equals(code)) return "TE";
        if (LANG_EN.equals(code)) return "EN";
        return "Auto";
    }

    public static String resolveSpeechLocale(String code) {
        if (LANG_TE.equals(code)) return "te-IN";
        if (LANG_EN.equals(code)) return "en-IN";
        // Auto defaults to en-IN which handles English nicely and passes Telugu through if phone supports it
        return "en-IN";
    }

    public static boolean hasCloudKey(AppConfig cfg) {
        if (cfg == null) return false;
        return !safe(cfg.geminiApiKey).isEmpty() || !safe(cfg.openaiApiKey).isEmpty();
    }

    private static String pickAudioEngine(AppConfig cfg) {
        String p = safe(cfg.voiceToEnProvider);
        boolean hasGem = !safe(cfg.geminiApiKey).isEmpty();
        boolean hasOai = !safe(cfg.openaiApiKey).isEmpty();
        if (PROVIDER_GEMINI.equals(p) && hasGem) return PROVIDER_GEMINI;
        if (PROVIDER_OPENAI.equals(p) && hasOai) return PROVIDER_OPENAI;
        if (PROVIDER_FREE.equals(p)) return PROVIDER_FREE;
        if (hasGem) return PROVIDER_GEMINI;
        if (hasOai) return PROVIDER_OPENAI;
        return PROVIDER_FREE;
    }

    // ==================== AUDIO FILE -> ENGLISH ====================

    public static void transcribeAudioFileAsync(final Context ctx, final AppConfig cfg,
                                                final File audioFile, final Callback cb) {
        if (audioFile == null || !audioFile.exists()) {
            post(cb, new Result(false, "", "", "en", "", "Audio file not found"));
            return;
        }
        if (audioFile.length() > MAX_AUDIO_BYTES) {
            post(cb, new Result(false, "", "", "en", "", "Audio clip too large for upload (max 14 MB)"));
            return;
        }
        final String engine = pickAudioEngine(cfg);
        if (PROVIDER_FREE.equals(engine)) {
            post(cb, new Result(false, "", "", "en", "free_stt",
                    "Add a Gemini or OpenAI API key in Settings to convert saved .m4a audio, or use live Dictate."));
            return;
        }
        EXEC.execute(() -> {
            try {
                Result r = PROVIDER_GEMINI.equals(engine)
                        ? callGeminiAudioToEnglish(cfg.geminiApiKey.trim(), audioFile)
                        : callOpenAiAudioToEnglish(cfg.openaiApiKey.trim(), audioFile);
                post(cb, r);
            } catch (Throwable e) {
                post(cb, new Result(false, "", "", "en", engine,
                        "Conversion failed: " + friendlyError(e)));
            }
        });
    }

    // ==================== TEXT (EN/TE/TENGLISH) -> ENGLISH ====================

    public static void translateToEnglishIfNeededAsync(final AppConfig cfg, final String rawText,
                                                       final String langCode, final Callback cb) {
        final String text = safe(rawText);
        if (text.isEmpty()) {
            post(cb, new Result(false, "", "", "en", "", "No speech captured"));
            return;
        }
        final boolean isTelugu = hasTeluguScript(text) || LANG_TE.equals(langCode);
        final boolean maybeMixed = LANG_AUTO.equals(langCode) && hasCloudKey(cfg);
        if (!isTelugu && !maybeMixed) {
            post(cb, new Result(true, text, "", "en", "device_stt", ""));
            return;
        }

        final String engine = pickAudioEngine(cfg);
        EXEC.execute(() -> {
            // 1. Try Gemini if configured
            if (PROVIDER_GEMINI.equals(engine)) {
                try {
                    Result r = callGeminiTextToEnglish(cfg.geminiApiKey.trim(), text, isTelugu);
                    if (r.ok) { post(cb, r); return; }
                } catch (Throwable ignored) {}
            }
            // 2. Try OpenAI if configured
            if (PROVIDER_OPENAI.equals(engine) || (!PROVIDER_FREE.equals(engine) && !safe(cfg.openaiApiKey).isEmpty())) {
                try {
                    Result r = callOpenAiTextToEnglish(cfg.openaiApiKey.trim(), text, isTelugu);
                    if (r.ok) { post(cb, r); return; }
                } catch (Throwable ignored) {}
            }
            // 3. Free HTTPS translation fallback for Telugu script (no key needed)
            if (hasTeluguScript(text)) {
                try {
                    String en = callMyMemoryTranslate(text);
                    if (!en.isEmpty()) {
                        post(cb, new Result(true, en, text, "te", "mymemory", ""));
                        return;
                    }
                } catch (Throwable ignored) {}
                // Offline fallback: preserve original Telugu cleanly so nothing is lost
                post(cb, new Result(true, text, text, "te", "offline_raw",
                        "Offline — saved Telugu transcript. Retry online to translate to English."));
                return;
            }
            // English/Latin text with no cloud key
            post(cb, new Result(true, text, "", "en", "device_stt", ""));
        });
    }

    // ==================== LIVE DEVICE DICTATION WRAPPER ====================

    public static SpeechRecognizer startLiveDictation(
            final Activity act,
            final AppConfig cfg,
            final String langCode,
            final StatusCallback statusCb,
            final Callback resultCb) {
        if (!SpeechRecognizer.isRecognitionAvailable(act)) {
            if (resultCb != null) {
                resultCb.onComplete(new Result(false, "", "", "en", "device_stt",
                        "Speech-to-text unavailable on this device. Record audio instead."));
            }
            return null;
        }
        try {
            SpeechRecognizer sr = SpeechRecognizer.createSpeechRecognizer(act);
            sr.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    if (statusCb != null) statusCb.onStatus("Listening (" + langLabel(langCode) + ")…");
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {
                    if (statusCb != null) statusCb.onStatus("Converting to English…");
                }
                @Override public void onError(int error) {
                    String hint = error == SpeechRecognizer.ERROR_NO_MATCH ? "Didn't catch that — try again"
                            : error == SpeechRecognizer.ERROR_NETWORK ? "Offline — try Record Voice"
                            : "Voice input unavailable";
                    if (resultCb != null) resultCb.onComplete(new Result(false, "", "", "en", "device_stt", hint));
                }
                @Override public void onResults(Bundle results) {
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches == null || matches.isEmpty()) {
                        if (resultCb != null) resultCb.onComplete(new Result(false, "", "", "en", "device_stt", "No speech detected"));
                        return;
                    }
                    String spoken = safe(matches.get(0));
                    translateToEnglishIfNeededAsync(cfg, spoken, langCode, resultCb);
                }
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });

            String locale = resolveSpeechLocale(langCode);
            Intent ri = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            ri.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            ri.putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale);
            ri.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale);
            ri.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false);
            ri.putExtra(RecognizerIntent.EXTRA_PROMPT,
                    LANG_TE.equals(langCode) ? "Speak in Telugu (or Tenglish)" : "Speak in English or Telugu");
            sr.startListening(ri);
            return sr;
        } catch (Throwable e) {
            if (resultCb != null) {
                resultCb.onComplete(new Result(false, "", "", "en", "device_stt", "Unable to start microphone"));
            }
            return null;
        }
    }

    public static void stopDictation(SpeechRecognizer sr) {
        if (sr == null) return;
        try { sr.stopListening(); } catch (Throwable ignored) {}
        try { sr.cancel(); } catch (Throwable ignored) {}
        try { sr.destroy(); } catch (Throwable ignored) {}
    }

    // ==================== GEMINI REST (ZERO DEPS) ====================

    private static Result callGeminiAudioToEnglish(String apiKey, File audioFile) throws Exception {
        byte[] bytes = readAllBytes(audioFile);
        String b64 = Base64.encodeToString(bytes, Base64.NO_WRAP);
        String mime = guessAudioMime(audioFile.getName());

        String prompt = "Listen carefully to this audio. The speaker may speak English, Telugu, or a mix of Telugu and English (Tenglish). "
                + "Return ONLY a valid JSON object (no markdown fences) with keys: "
                + "\"english\" (clean, natural English translation/transcription of what was said), "
                + "\"original\" (exact Telugu script transcript if Telugu or mixed Tenglish was spoken, else empty string \"\"), "
                + "\"language\" (one of \"en\", \"te\", or \"mixed\").";

        JSONObject textPart = new JSONObject().put("text", prompt);
        JSONObject inlineData = new JSONObject()
                .put("mime_type", mime)
                .put("data", b64);
        JSONObject audioPart = new JSONObject().put("inline_data", inlineData);

        JSONArray parts = new JSONArray().put(textPart).put(audioPart);
        JSONObject content = new JSONObject().put("parts", parts);
        JSONObject genCfg = new JSONObject()
                .put("temperature", 0.1)
                .put("responseMimeType", "application/json");
        JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(content))
                .put("generationConfig", genCfg);

        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key="
                + URLEncoder.encode(apiKey, "UTF-8");
        String resp = postJson(endpoint, body.toString(), null);
        return parseGeminiJsonResult(resp, "gemini_audio", "");
    }

    private static Result callGeminiTextToEnglish(String apiKey, String text, boolean isTelugu) throws Exception {
        String prompt = "Convert the following text (which may be English, Telugu, or mixed Telugu+English / Tenglish in Latin or Telugu script) "
                + "into clear, natural English. Return ONLY a valid JSON object (no markdown fences) with keys: "
                + "\"english\" (clean English text), "
                + "\"original\" (if the input contained Telugu or mixed Tenglish, copy the exact original input text here; if pure English, return \"\"), "
                + "\"language\" (one of \"en\", \"te\", or \"mixed\").\n\nInput:\n" + text;

        JSONObject textPart = new JSONObject().put("text", prompt);
        JSONObject content = new JSONObject().put("parts", new JSONArray().put(textPart));
        JSONObject genCfg = new JSONObject()
                .put("temperature", 0.1)
                .put("responseMimeType", "application/json");
        JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(content))
                .put("generationConfig", genCfg);

        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key="
                + URLEncoder.encode(apiKey, "UTF-8");
        String resp = postJson(endpoint, body.toString(), null);
        return parseGeminiJsonResult(resp, "gemini_text", isTelugu ? text : "");
    }

    private static Result parseGeminiJsonResult(String rawResp, String engine, String fallbackOrig) throws Exception {
        JSONObject root = new JSONObject(rawResp);
        JSONArray cands = root.optJSONArray("candidates");
        if (cands == null || cands.length() == 0) {
            return new Result(false, "", fallbackOrig, "en", engine, "Empty response from Gemini");
        }
        JSONObject c0 = cands.getJSONObject(0);
        JSONArray parts = c0.getJSONObject("content").getJSONArray("parts");
        String rawText = parts.getJSONObject(0).optString("text", "").trim();
        return parseStructuredJson(rawText, engine, fallbackOrig);
    }

    // ==================== OPENAI REST (ZERO DEPS) ====================

    private static Result callOpenAiAudioToEnglish(String apiKey, File audioFile) throws Exception {
        String boundary = "----HourFlowBoundary" + System.currentTimeMillis();
        URL url = new URL("https://api.openai.com/v1/audio/translations");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(45000);
        conn.setDoOutput(true);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

        try (DataOutputStream out = new DataOutputStream(conn.getOutputStream())) {
            // model field
            out.writeBytes("--" + boundary + "\r\n");
            out.writeBytes("Content-Disposition: form-data; name=\"model\"\r\n\r\n");
            out.writeBytes("whisper-1\r\n");
            // prompt hint for Telugu / English
            out.writeBytes("--" + boundary + "\r\n");
            out.writeBytes("Content-Disposition: form-data; name=\"prompt\"\r\n\r\n");
            out.writeBytes("Audio may be in English, Telugu, or mixed Tenglish. Translate cleanly to natural English.\r\n");
            // file field
            out.writeBytes("--" + boundary + "\r\n");
            out.writeBytes("Content-Disposition: form-data; name=\"file\"; filename=\"" + audioFile.getName() + "\"\r\n");
            out.writeBytes("Content-Type: " + guessAudioMime(audioFile.getName()) + "\r\n\r\n");
            try (FileInputStream fis = new FileInputStream(audioFile)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = fis.read(buf)) > 0) out.write(buf, 0, n);
            }
            out.writeBytes("\r\n--" + boundary + "--\r\n");
            out.flush();
        }
        String resp = readResponse(conn);
        JSONObject obj = new JSONObject(resp);
        String en = safe(obj.optString("text", ""));
        if (en.isEmpty()) {
            return new Result(false, "", "", "en", "openai_whisper", "Empty translation from OpenAI");
        }
        return new Result(true, en, "", "en", "openai_whisper", "");
    }

    private static Result callOpenAiTextToEnglish(String apiKey, String text, boolean isTelugu) throws Exception {
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content",
                "Convert English, Telugu, or mixed Tenglish input into clean natural English. "
                        + "Reply ONLY with JSON: {\"english\":\"...\",\"original\":\"...\",\"language\":\"en|te|mixed\"}. "
                        + "Set original to exact input if Telugu/Tenglish, else empty string."));
        msgs.put(new JSONObject().put("role", "user").put("content", text));
        JSONObject body = new JSONObject()
                .put("model", "gpt-4o-mini")
                .put("temperature", 0.1)
                .put("response_format", new JSONObject().put("type", "json_object"))
                .put("messages", msgs);

        String resp = postJson("https://api.openai.com/v1/chat/completions", body.toString(), "Bearer " + apiKey);
        JSONObject root = new JSONObject(resp);
        String content = root.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content", "").trim();
        return parseStructuredJson(content, "openai_gpt", isTelugu ? text : "");
    }

    // ==================== FREE MYMEMORY TRANSLATE FALLBACK ====================

    private static String callMyMemoryTranslate(String teluguText) throws Exception {
        String encoded = URLEncoder.encode(teluguText, "UTF-8");
        URL url = new URL("https://api.mymemory.translated.net/get?q=" + encoded + "&langpair=te|en");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(12000);
        conn.setRequestMethod("GET");
        String resp = readResponse(conn);
        JSONObject root = new JSONObject(resp);
        JSONObject rd = root.optJSONObject("responseData");
        if (rd == null) return "";
        return safe(rd.optString("translatedText", ""));
    }

    // ==================== HELPERS ====================

    private static Result parseStructuredJson(String rawText, String engine, String fallbackOrig) {
        String cleaned = rawText;
        if (cleaned.startsWith("```")) {
            int nl = cleaned.indexOf('\n');
            if (nl >= 0) cleaned = cleaned.substring(nl + 1);
            if (cleaned.endsWith("```")) cleaned = cleaned.substring(0, cleaned.length() - 3);
            cleaned = cleaned.trim();
        }
        try {
            JSONObject obj = new JSONObject(cleaned);
            String en = safe(obj.optString("english", ""));
            String orig = safe(obj.optString("original", ""));
            String lang = safe(obj.optString("language", "en"));
            if (en.isEmpty()) en = fallbackOrig;
            if (orig.isEmpty() && !fallbackOrig.isEmpty() && !"en".equals(lang)) orig = fallbackOrig;
            // Don't repeat identical English-only text in the Telugu subtitle
            if ("en".equals(lang) && orig.equalsIgnoreCase(en)) orig = "";
            if (en.isEmpty()) {
                return new Result(false, "", orig, lang, engine, "No speech detected");
            }
            return new Result(true, en, orig, lang, engine, "");
        } catch (Throwable ignored) {
            return new Result(true, cleaned, fallbackOrig, fallbackOrig.isEmpty() ? "en" : "mixed", engine, "");
        }
    }

    private static String postJson(String urlStr, String jsonBody, String authHeader) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(45000);
        conn.setDoOutput(true);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        if (authHeader != null && !authHeader.isEmpty()) {
            conn.setRequestProperty("Authorization", authHeader);
        }
        byte[] payload = jsonBody.getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload);
            os.flush();
        }
        return readResponse(conn);
    }

    private static String readResponse(HttpURLConnection conn) throws Exception {
        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
            }
        }
        conn.disconnect();
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("HTTP " + code + (sb.length() > 0 ? ": " + truncate(sb.toString().trim(), 120) : ""));
        }
        return sb.toString();
    }

    private static byte[] readAllBytes(File f) throws Exception {
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        }
    }

    private static String guessAudioMime(String name) {
        String lower = name == null ? "" : name.toLowerCase();
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".aac")) return "audio/aac";
        return "audio/mp4";
    }

    private static String friendlyError(Throwable e) {
        String msg = e.getMessage();
        if (msg == null || msg.trim().isEmpty()) return e.getClass().getSimpleName();
        return truncate(msg.trim(), 90);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    private static void post(Callback cb, Result r) {
        if (cb == null) return;
        MAIN.post(() -> cb.onComplete(r));
    }
}
