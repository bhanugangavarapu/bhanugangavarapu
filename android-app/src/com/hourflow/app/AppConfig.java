package com.hourflow.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

public class AppConfig {
    private static final String PREFS = "hourflow_config";

    public static final String POLICY_RESPECT_DND = "respect_dnd";
    public static final String POLICY_ALWAYS = "always";
    public static final String POLICY_ADAPTIVE = "adaptive";

    public static final String VOICE_MODE_TTS = "tts";
    public static final String VOICE_MODE_PHRASE_TIME = "phrase_plus_time";
    public static final String VOICE_MODE_CLOCK_PACK = "clock_pack";

    public static final String CHIME_CUSTOM = "custom";

    public static final String[] CHIME_IDS = new String[] {
            "crystal", "marimba", "bowl", "ping"
    };
    public static final String[] CHIME_LABELS = new String[] {
            "Crystal Bell", "Soft Marimba", "Singing Bowl", "Gentle Ping"
    };

    public static final String[] MESSAGE_PRESETS = new String[] {
            "It is {time}.",
            "It is {time}. Time to drink water.",
            "It is {time}. Take a quick stretch.",
            "Hey, it is {time}. Stay focused!"
    };

    public int intervalMinutes = 60;
    public boolean alignToHour = true;
    public int startHour = 9;
    public int startMinute = 0;
    public int endHour = 21;
    public int endMinute = 0;
    public int activeDaysMask = 0x7F;
    public boolean remindersEnabled = true;
    public long pausedUntilMs = 0L;
    public long nextAlarmMs = 0L;

    public boolean chimeEnabled = true;
    public String chimeSound = "crystal";
    public String customChimeName = "";
    public String customChimeUri = "";
    public boolean ttsEnabled = true;
    public String voiceMode = VOICE_MODE_TTS;
    public String ttsTemplate = "It is {time}.";
    public float ttsRate = 0.96f;
    public float ttsPitch = 1.0f;
    public boolean vibrateEnabled = true;
    public String silentPolicy = POLICY_ADAPTIVE;
    public int snoozeMinutes = 10;

    public String themeId = ThemePalette.AURORA_GLASS.id;

    // Custom storage destination for mirroring notes & .m4a recordings
    public String storageTreeUri = "";
    public String storageCustomPath = "";
    public String storageDisplayPath = "";
    public long storageLastSyncMs = 0L;

    // v5.0: Yearly 15-min Daily Diary & Lock
    public boolean diaryDefaultFullDay = false; // false = 6 AM - 10 PM (64 slots), true = 24h (96 slots)
    public boolean diaryLockEnabled = false;
    public boolean diaryUseDeviceLock = true;
    public String diaryPinHash = "";
    public String diaryPinSalt = "";
    public int diaryAutoLockSec = 60; // 0 = immediate, 60 = 1m, 300 = 5m, -1 = app close

    // v5.0: App-wide Bilingual (EN/TE -> EN) Voice Conversion (local-only keys, never exported)
    public String voiceToEnProvider = BilingualVoiceHelper.PROVIDER_AUTO;
    public String dictationLangDefault = BilingualVoiceHelper.LANG_AUTO;
    public String geminiApiKey = "";
    public String openaiApiKey = "";

    public static AppConfig load(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        AppConfig c = new AppConfig();
        c.intervalMinutes = Math.max(5, Math.min(720, p.getInt("intervalMinutes", 60)));
        c.alignToHour = p.getBoolean("alignToHour", true);
        c.startHour = p.getInt("startHour", 9);
        c.startMinute = p.getInt("startMinute", 0);
        c.endHour = p.getInt("endHour", 21);
        c.endMinute = p.getInt("endMinute", 0);
        c.activeDaysMask = p.getInt("activeDaysMask", 0x7F);
        c.remindersEnabled = p.getBoolean("remindersEnabled", true);
        c.pausedUntilMs = p.getLong("pausedUntilMs", 0L);
        c.nextAlarmMs = p.getLong("nextAlarmMs", 0L);
        c.chimeEnabled = p.getBoolean("chimeEnabled", true);
        c.chimeSound = p.getString("chimeSound", "crystal");
        c.customChimeName = p.getString("customChimeName", "");
        c.customChimeUri = p.getString("customChimeUri", "");
        c.ttsEnabled = p.getBoolean("ttsEnabled", true);
        c.voiceMode = p.getString("voiceMode", VOICE_MODE_TTS);
        String savedTpl = p.getString("ttsTemplate", "It is {time}.");
        // Clean up legacy check-in default prompt when upgrading from v1
        if (savedTpl != null && savedTpl.contains("Quick check-in: what are you working on?")) {
            savedTpl = "It is {time}.";
        }
        c.ttsTemplate = (savedTpl == null || savedTpl.trim().isEmpty()) ? "It is {time}." : savedTpl;
        c.ttsRate = p.getFloat("ttsRate", 0.96f);
        c.ttsPitch = p.getFloat("ttsPitch", 1.0f);
        c.vibrateEnabled = p.getBoolean("vibrateEnabled", true);
        c.silentPolicy = p.getString("silentPolicy", POLICY_ADAPTIVE);
        c.snoozeMinutes = p.getInt("snoozeMinutes", 10);
        c.themeId = p.getString("themeId", ThemePalette.AURORA_GLASS.id);
        c.storageTreeUri = p.getString("storageTreeUri", "");
        c.storageCustomPath = p.getString("storageCustomPath", "");
        c.storageDisplayPath = p.getString("storageDisplayPath", "");
        c.storageLastSyncMs = p.getLong("storageLastSyncMs", 0L);
        c.diaryDefaultFullDay = p.getBoolean("diaryDefaultFullDay", false);
        c.diaryLockEnabled = p.getBoolean("diaryLockEnabled", false);
        c.diaryUseDeviceLock = p.getBoolean("diaryUseDeviceLock", true);
        c.diaryPinHash = p.getString("diaryPinHash", "");
        c.diaryPinSalt = p.getString("diaryPinSalt", "");
        c.diaryAutoLockSec = p.getInt("diaryAutoLockSec", 60);
        c.voiceToEnProvider = p.getString("voiceToEnProvider", BilingualVoiceHelper.PROVIDER_AUTO);
        c.dictationLangDefault = p.getString("dictationLangDefault", BilingualVoiceHelper.LANG_AUTO);
        c.geminiApiKey = p.getString("geminiApiKey", "");
        c.openaiApiKey = p.getString("openaiApiKey", "");
        return c;
    }

    public static String voiceModeLabel(String mode) {
        if (VOICE_MODE_CLOCK_PACK.equals(mode)) return "My Hourly Clips";
        if (VOICE_MODE_PHRASE_TIME.equals(mode)) return "My Clip + Time";
        return "System Voice (TTS)";
    }

    public static String voiceModeDesc(String mode) {
        if (VOICE_MODE_CLOCK_PACK.equals(mode)) return "Plays your recorded clip for each hour (fallback to default)";
        if (VOICE_MODE_PHRASE_TIME.equals(mode)) return "Plays your personal clip, then speaks the natural time";
        return "Uses your phone's built-in Text-to-Speech voice";
    }

    public boolean hasCustomStorage() {
        return (storageTreeUri != null && !storageTreeUri.isEmpty())
                || (storageCustomPath != null && !storageCustomPath.isEmpty());
    }

    public String storageSummaryLabel() {
        if (storageDisplayPath != null && !storageDisplayPath.isEmpty()) return storageDisplayPath;
        if (storageCustomPath != null && !storageCustomPath.isEmpty()) return storageCustomPath;
        return "App-private storage (default)";
    }

    public void save(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("intervalMinutes", intervalMinutes)
                .putBoolean("alignToHour", alignToHour)
                .putInt("startHour", startHour)
                .putInt("startMinute", startMinute)
                .putInt("endHour", endHour)
                .putInt("endMinute", endMinute)
                .putInt("activeDaysMask", activeDaysMask)
                .putBoolean("remindersEnabled", remindersEnabled)
                .putLong("pausedUntilMs", pausedUntilMs)
                .putLong("nextAlarmMs", nextAlarmMs)
                .putBoolean("chimeEnabled", chimeEnabled)
                .putString("chimeSound", chimeSound)
                .putString("customChimeName", customChimeName == null ? "" : customChimeName)
                .putString("customChimeUri", customChimeUri == null ? "" : customChimeUri)
                .putBoolean("ttsEnabled", ttsEnabled)
                .putString("voiceMode", voiceMode == null ? VOICE_MODE_TTS : voiceMode)
                .putString("ttsTemplate", ttsTemplate)
                .putFloat("ttsRate", ttsRate)
                .putFloat("ttsPitch", ttsPitch)
                .putBoolean("vibrateEnabled", vibrateEnabled)
                .putString("silentPolicy", silentPolicy)
                .putInt("snoozeMinutes", snoozeMinutes)
                .putString("themeId", themeId)
                .putString("storageTreeUri", storageTreeUri == null ? "" : storageTreeUri)
                .putString("storageCustomPath", storageCustomPath == null ? "" : storageCustomPath)
                .putString("storageDisplayPath", storageDisplayPath == null ? "" : storageDisplayPath)
                .putLong("storageLastSyncMs", storageLastSyncMs)
                .putBoolean("diaryDefaultFullDay", diaryDefaultFullDay)
                .putBoolean("diaryLockEnabled", diaryLockEnabled)
                .putBoolean("diaryUseDeviceLock", diaryUseDeviceLock)
                .putString("diaryPinHash", diaryPinHash == null ? "" : diaryPinHash)
                .putString("diaryPinSalt", diaryPinSalt == null ? "" : diaryPinSalt)
                .putInt("diaryAutoLockSec", diaryAutoLockSec)
                .putString("voiceToEnProvider", voiceToEnProvider == null ? BilingualVoiceHelper.PROVIDER_AUTO : voiceToEnProvider)
                .putString("dictationLangDefault", dictationLangDefault == null ? BilingualVoiceHelper.LANG_AUTO : dictationLangDefault)
                .putString("geminiApiKey", geminiApiKey == null ? "" : geminiApiKey)
                .putString("openaiApiKey", openaiApiKey == null ? "" : openaiApiKey)
                .apply();
    }

    public boolean isPaused(long nowMs) {
        return !remindersEnabled || (pausedUntilMs > nowMs);
    }

    public boolean isDayActive(int calendarDayOfWeek) {
        int bit = (calendarDayOfWeek == Calendar.SUNDAY) ? 6 : (calendarDayOfWeek - Calendar.MONDAY);
        return (activeDaysMask & (1 << bit)) != 0;
    }

    public void toggleDayBit(int bit) {
        int next = activeDaysMask ^ (1 << bit);
        if (next != 0) activeDaysMask = next;
    }

    public String formattedStart() {
        return formatHourMinute(startHour, startMinute);
    }

    public String formattedEnd() {
        return formatHourMinute(endHour, endMinute);
    }

    public String formattedShortWindow() {
        return compactTime(startHour, startMinute) + "–" + compactTime(endHour, endMinute);
    }

    public static String compactTime(int hour, int minute) {
        int h12 = hour % 12;
        if (h12 == 0) h12 = 12;
        String ampm = hour < 12 ? "a" : "p";
        return minute == 0 ? (h12 + ampm) : String.format(Locale.US, "%d:%02d%s", h12, minute, ampm);
    }

    public static String formatHourMinute(int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(cal.getTime());
    }

    public String formattedInterval() {
        if (intervalMinutes >= 60 && intervalMinutes % 60 == 0) {
            int hrs = intervalMinutes / 60;
            return hrs == 1 ? "1 hr" : hrs + " hrs";
        }
        return intervalMinutes + " min";
    }

    public static String chimeLabel(String id) {
        if (CHIME_CUSTOM.equals(id)) return "Custom Chime";
        for (int i = 0; i < CHIME_IDS.length; i++) {
            if (CHIME_IDS[i].equals(id)) return CHIME_LABELS[i];
        }
        return CHIME_LABELS[0];
    }

    public static String activeChimeLabel(AppConfig cfg) {
        if (cfg == null) return CHIME_LABELS[0];
        if (CHIME_CUSTOM.equals(cfg.chimeSound)) {
            if (cfg.customChimeName != null && !cfg.customChimeName.trim().isEmpty()) {
                String n = cfg.customChimeName.trim();
                return n.length() > 18 ? n.substring(0, 17) + "…" : n;
            }
            return "Custom Chime";
        }
        return chimeLabel(cfg.chimeSound);
    }

    public static String policyLabel(String policy) {
        if (POLICY_ALWAYS.equals(policy)) return "Always Announce";
        if (POLICY_RESPECT_DND.equals(policy)) return "Respect Silent / DND";
        return "Adaptive Work Hours";
    }

    public static String policyDesc(String policy) {
        if (POLICY_ALWAYS.equals(policy)) {
            return "Speaks time & chime even when phone is muted";
        }
        if (POLICY_RESPECT_DND.equals(policy)) {
            return "Vibrate only on Silent; stay quiet during DND";
        }
        return "Chime & voice during active hours; quiet during DND";
    }

    /**
     * Renders the user's custom spoken message replacing:
     *   {time}       -> e.g. "3 PM" or "3:30 PM"
     *   {hour}       -> e.g. "3 PM"
     *   {day}        -> e.g. "Friday"
     *   {task_count} -> e.g. "3 open tasks" or "no open tasks"
     *   {top_task}   -> title of highest-priority overdue/pending task
     * If the user's text does not contain {time} or {hour}, automatically prepends
     * "It is {time}. " so the time is always spoken clearly.
     */
    public String buildSpeechText(long timestampMs) {
        return buildSpeechText(timestampMs, null);
    }

    public String buildSpeechText(long timestampMs, Context ctx) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(timestampMs);
        int min = cal.get(Calendar.MINUTE);
        String timeStr = new SimpleDateFormat(min == 0 ? "h a" : "h:mm a", Locale.getDefault()).format(cal.getTime());
        String hourStr = new SimpleDateFormat("h a", Locale.getDefault()).format(cal.getTime());
        String dayStr = new SimpleDateFormat("EEEE", Locale.getDefault()).format(cal.getTime());

        String tpl = (ttsTemplate == null || ttsTemplate.trim().isEmpty())
                ? "It is {time}."
                : ttsTemplate.trim();

        boolean hasTimeToken = tpl.contains("{time}") || tpl.contains("{hour}");
        String rendered = tpl
                .replace("{time}", timeStr)
                .replace("{hour}", hourStr)
                .replace("{day}", dayStr);

        if (tpl.contains("{task_count}") || tpl.contains("{top_task}")) {
            int count = (ctx != null) ? NoteStore.openTaskCount(ctx) : 0;
            String top = (ctx != null) ? NoteStore.topUrgentTaskTitle(ctx) : "";
            String countPhrase = count == 0
                    ? "no open tasks"
                    : (count == 1 ? "1 open task" : count + " open tasks");
            String topPhrase = (top == null || top.isEmpty()) ? "all caught up" : top;
            rendered = rendered
                    .replace("{task_count}", countPhrase)
                    .replace("{top_task}", topPhrase);
        }

        if (!hasTimeToken) {
            return "It is " + timeStr + ". " + rendered;
        }
        return rendered;
    }
}
