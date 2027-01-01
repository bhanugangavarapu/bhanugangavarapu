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

    public static final String[] CHIME_IDS = new String[] {
            "crystal", "marimba", "bowl", "ping"
    };
    public static final String[] CHIME_LABELS = new String[] {
            "Crystal Bell", "Soft Marimba", "Singing Bowl", "Gentle Ping"
    };

    public int intervalMinutes = 60;
    public boolean alignToHour = true;
    public int startHour = 9;
    public int startMinute = 0;
    public int endHour = 21;
    public int endMinute = 0;
    // Bitmask: bit 0 = Mon, bit 1 = Tue, ..., bit 6 = Sun. Default Mon-Fri (0x1F) or all days (0x7F)
    public int activeDaysMask = 0x7F;
    public boolean remindersEnabled = true;
    public long pausedUntilMs = 0L;
    public long nextAlarmMs = 0L;

    public boolean chimeEnabled = true;
    public String chimeSound = "crystal";
    public boolean ttsEnabled = true;
    public String ttsTemplate = "It is {time}. Quick check-in: what are you working on?";
    public boolean vibrateEnabled = true;
    public String silentPolicy = POLICY_ADAPTIVE;
    public int snoozeMinutes = 10;

    public String themeId = ThemePalette.AURORA_GLASS.id;
    public String defaultCategory = "Deep Work";

    public static AppConfig load(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        AppConfig c = new AppConfig();
        c.intervalMinutes = p.getInt("intervalMinutes", 60);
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
        c.ttsEnabled = p.getBoolean("ttsEnabled", true);
        c.ttsTemplate = p.getString("ttsTemplate", "It is {time}. Quick check-in: what are you working on?");
        c.vibrateEnabled = p.getBoolean("vibrateEnabled", true);
        c.silentPolicy = p.getString("silentPolicy", POLICY_ADAPTIVE);
        c.snoozeMinutes = p.getInt("snoozeMinutes", 10);
        c.themeId = p.getString("themeId", ThemePalette.AURORA_GLASS.id);
        c.defaultCategory = p.getString("defaultCategory", "Deep Work");
        return c;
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
                .putBoolean("ttsEnabled", ttsEnabled)
                .putString("ttsTemplate", ttsTemplate)
                .putBoolean("vibrateEnabled", vibrateEnabled)
                .putString("silentPolicy", silentPolicy)
                .putInt("snoozeMinutes", snoozeMinutes)
                .putString("themeId", themeId)
                .putString("defaultCategory", defaultCategory)
                .apply();
    }

    public boolean isPaused(long nowMs) {
        return !remindersEnabled || (pausedUntilMs > nowMs);
    }

    public boolean isDayActive(int calendarDayOfWeek) {
        // Calendar.MONDAY=2 -> bit 0 ... Calendar.SUNDAY=1 -> bit 6
        int bit = (calendarDayOfWeek == Calendar.SUNDAY) ? 6 : (calendarDayOfWeek - Calendar.MONDAY);
        return (activeDaysMask & (1 << bit)) != 0;
    }

    public void toggleDayBit(int bit) {
        int next = activeDaysMask ^ (1 << bit);
        if (next != 0) activeDaysMask = next; // keep at least 1 active day
    }

    public String formattedStart() {
        return formatHourMinute(startHour, startMinute);
    }

    public String formattedEnd() {
        return formatHourMinute(endHour, endMinute);
    }

    public static String formatHourMinute(int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, minute);
        return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(cal.getTime());
    }

    public static String chimeLabel(String id) {
        for (int i = 0; i < CHIME_IDS.length; i++) {
            if (CHIME_IDS[i].equals(id)) return CHIME_LABELS[i];
        }
        return CHIME_LABELS[0];
    }

    public static String policyLabel(String policy) {
        if (POLICY_ALWAYS.equals(policy)) return "Always Announce";
        if (POLICY_RESPECT_DND.equals(policy)) return "Respect Silent / DND";
        return "Adaptive Work Hours";
    }

    public static String policyDesc(String policy) {
        if (POLICY_ALWAYS.equals(policy)) {
            return "Exact chime & voice reminder even when muted";
        }
        if (POLICY_RESPECT_DND.equals(policy)) {
            return "Vibrate only on Silent; stay quiet during DND";
        }
        return "Gentle chime & voice during active hours; quiet during DND";
    }

    public String buildSpeechText(long timestampMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(timestampMs);
        int min = cal.get(Calendar.MINUTE);
        String fmt = (min == 0) ? "h a" : "h:mm a";
        String timeStr = new SimpleDateFormat(fmt, Locale.getDefault()).format(cal.getTime());
        String tpl = (ttsTemplate == null || ttsTemplate.trim().isEmpty())
                ? "It is {time}. What are you working on?"
                : ttsTemplate;
        return tpl.replace("{time}", timeStr);
    }
}
