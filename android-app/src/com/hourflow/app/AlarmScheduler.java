package com.hourflow.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class AlarmScheduler {
    public static final String ACTION_REMINDER = "com.hourflow.app.ACTION_REMINDER";
    public static final String ACTION_SNOOZE_FIRE = "com.hourflow.app.ACTION_SNOOZE_FIRE";
    private static final int REQ_MAIN = 1001;
    private static final int REQ_SNOOZE = 1002;

    public static long computeNextTriggerMs(AppConfig cfg, long fromMs) {
        if (!cfg.remindersEnabled) return 0L;

        long baseMs = Math.max(fromMs, cfg.pausedUntilMs);
        int interval = Math.max(5, Math.min(720, cfg.intervalMinutes));
        int startMin = cfg.startHour * 60 + cfg.startMinute;
        int endMin = cfg.endHour * 60 + cfg.endMinute;
        if (endMin <= startMin) endMin = startMin + 60;

        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(baseMs);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);

        if (cfg.alignToHour && (interval < 60 && 60 % interval == 0 || interval % 60 == 0)) {
            if (interval < 60) {
                int m = cal.get(Calendar.MINUTE);
                int nextM = ((m / interval) + 1) * interval;
                cal.set(Calendar.MINUTE, 0);
                cal.add(Calendar.MINUTE, nextM);
            } else {
                int stepHours = Math.max(1, interval / 60);
                cal.set(Calendar.MINUTE, 0);
                cal.add(Calendar.HOUR_OF_DAY, 1);
                int tries = 0;
                while (tries < 24 && Math.floorMod(cal.get(Calendar.HOUR_OF_DAY) - cfg.startHour, stepHours) != 0) {
                    cal.add(Calendar.HOUR_OF_DAY, 1);
                    tries++;
                }
            }
        } else {
            cal.add(Calendar.MINUTE, interval);
        }

        if (cal.getTimeInMillis() <= fromMs + 1000L) {
            cal.add(Calendar.MINUTE, interval);
        }

        for (int i = 0; i < 40; i++) {
            int dayOfWeek = cal.get(Calendar.DAY_OF_WEEK);
            int curMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
            if (!cfg.isDayActive(dayOfWeek) || curMin > endMin) {
                cal.add(Calendar.DAY_OF_YEAR, 1);
                cal.set(Calendar.HOUR_OF_DAY, cfg.startHour);
                cal.set(Calendar.MINUTE, cfg.startMinute);
                cal.set(Calendar.SECOND, 0);
                cal.set(Calendar.MILLISECOND, 0);
                continue;
            }
            if (curMin < startMin) {
                cal.set(Calendar.HOUR_OF_DAY, cfg.startHour);
                cal.set(Calendar.MINUTE, cfg.startMinute);
                cal.set(Calendar.SECOND, 0);
                cal.set(Calendar.MILLISECOND, 0);
            }
            if (cal.getTimeInMillis() > baseMs) {
                return cal.getTimeInMillis();
            }
            cal.add(Calendar.MINUTE, interval);
        }
        return cal.getTimeInMillis();
    }

    public static List<Long> computeUpcoming(AppConfig cfg, long fromMs, int count) {
        List<Long> list = new ArrayList<>();
        if (!cfg.remindersEnabled || count <= 0) return list;
        long cursor = fromMs;
        for (int i = 0; i < count; i++) {
            long next = computeNextTriggerMs(cfg, cursor);
            if (next <= cursor) break;
            list.add(next);
            cursor = next + 1000L;
        }
        return list;
    }

    public static long scheduleNext(Context ctx) {
        AppConfig cfg = AppConfig.load(ctx);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return 0L;

        PendingIntent pi = mainPendingIntent(ctx);
        try { am.cancel(pi); } catch (Throwable ignored) {}

        if (!cfg.remindersEnabled) {
            cfg.nextAlarmMs = 0L;
            cfg.save(ctx);
            HourFlowWidgetProvider.updateAll(ctx);
            return 0L;
        }

        long now = System.currentTimeMillis();
        if (cfg.pausedUntilMs > 0L && cfg.pausedUntilMs <= now) {
            cfg.pausedUntilMs = 0L;
        }

        long triggerMs = computeNextTriggerMs(cfg, now);
        cfg.nextAlarmMs = triggerMs;
        cfg.save(ctx);

        setExactSafe(ctx, am, triggerMs, pi, true);
        HourFlowWidgetProvider.updateAll(ctx);
        return triggerMs;
    }

    public static void scheduleSnooze(Context ctx, int minutes) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long triggerMs = System.currentTimeMillis() + Math.max(1, minutes) * 60_000L;
        Intent intent = new Intent(ctx, ReminderReceiver.class);
        intent.setAction(ACTION_SNOOZE_FIRE);
        PendingIntent pi = PendingIntent.getBroadcast(
                ctx, REQ_SNOOZE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        try { am.cancel(pi); } catch (Throwable ignored) {}
        setExactSafe(ctx, am, triggerMs, pi, true);
    }

    public static void scheduleQuickTestSeconds(Context ctx, int seconds) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long triggerMs = System.currentTimeMillis() + Math.max(3, seconds) * 1000L;
        Intent intent = new Intent(ctx, ReminderReceiver.class);
        intent.setAction(ACTION_SNOOZE_FIRE);
        PendingIntent pi = PendingIntent.getBroadcast(
                ctx, REQ_SNOOZE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        try { am.cancel(pi); } catch (Throwable ignored) {}
        setExactSafe(ctx, am, triggerMs, pi, true);
    }

    private static PendingIntent mainPendingIntent(Context ctx) {
        Intent intent = new Intent(ctx, ReminderReceiver.class);
        intent.setAction(ACTION_REMINDER);
        return PendingIntent.getBroadcast(
                ctx, REQ_MAIN, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    public static boolean canScheduleExact(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    private static void setExactSafe(Context ctx, AlarmManager am, long triggerMs, PendingIntent pi, boolean useAlarmClock) {
        try {
            boolean exactOk = (Build.VERSION.SDK_INT < 31) || am.canScheduleExactAlarms();
            if (useAlarmClock && exactOk) {
                // setAlarmClock is explicitly exempt from Doze Mode & grants FGS launch exemption on Android 12-16
                Intent showIntent = new Intent(ctx, MainActivity.class);
                showIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent showPi = PendingIntent.getActivity(
                        ctx, 1099, showIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                );
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(triggerMs, showPi), pi);
                return;
            }
            if (exactOk) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi);
            }
        } catch (Throwable se) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi);
            } catch (Throwable ignored) {
                try {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi);
                } catch (Throwable ignored2) {}
            }
        }
    }

    public static void scheduleTaskAlarm(Context ctx, NoteItem item) {
        if (item == null || item.isDeleted || item.isArchived || !item.isTask
                || NoteItem.STATUS_DONE.equals(item.status) || item.reminderAtMs <= System.currentTimeMillis()) {
            if (item != null) cancelTaskAlarm(ctx, item.reminderAlarmId);
            return;
        }
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = taskPendingIntent(ctx, item.id, item.reminderAlarmId);
        try { am.cancel(pi); } catch (Throwable ignored) {}
        setExactSafe(ctx, am, item.reminderAtMs, pi, false);
    }

    public static void cancelTaskAlarm(Context ctx, int alarmId) {
        if (alarmId == 0) return;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = taskPendingIntent(ctx, "", alarmId);
        try { am.cancel(pi); } catch (Throwable ignored) {}
    }

    public static void rescheduleAllTaskAlarms(Context ctx) {
        long now = System.currentTimeMillis();
        for (NoteItem n : NoteStore.loadAll(ctx)) {
            if (!n.isDeleted && !n.isArchived && n.isTask
                    && !NoteItem.STATUS_DONE.equals(n.status) && n.reminderAtMs > now) {
                scheduleTaskAlarm(ctx, n);
            }
        }
    }

    private static PendingIntent taskPendingIntent(Context ctx, String noteId, int alarmId) {
        Intent i = new Intent(ctx, TaskAlarmReceiver.class);
        i.setAction(TaskAlarmReceiver.ACTION_TASK_ALARM);
        i.putExtra(TaskAlarmReceiver.EXTRA_NOTE_ID, noteId == null ? "" : noteId);
        return PendingIntent.getBroadcast(
                ctx, alarmId, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    public static boolean isWithinActiveWindow(AppConfig cfg, long nowMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(nowMs);
        if (!cfg.isDayActive(cal.get(Calendar.DAY_OF_WEEK))) return false;
        int curMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        int startMin = cfg.startHour * 60 + cfg.startMinute;
        int endMin = cfg.endHour * 60 + cfg.endMinute;
        // 15-minute grace window so slightly delayed end-of-window alarms are never silently dropped
        return curMin >= startMin && curMin <= endMin + 15;
    }
}
