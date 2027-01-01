package com.hourflow.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;

public class NotificationActionReceiver extends BroadcastReceiver {
    public static final String ACTION_REPEAT_VOICE = "com.hourflow.app.ACTION_REPEAT_VOICE";
    public static final String ACTION_SNOOZE = "com.hourflow.app.ACTION_SNOOZE";
    public static final String ACTION_DISMISS = "com.hourflow.app.ACTION_DISMISS";
    public static final String ACTION_TASK_DONE = "com.hourflow.app.ACTION_TASK_DONE";
    public static final String ACTION_TASK_SNOOZE_1H = "com.hourflow.app.ACTION_TASK_SNOOZE_1H";
    public static final String EXTRA_TEXT = "extra_spoken_text";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        AppConfig cfg = AppConfig.load(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);

        if (ACTION_REPEAT_VOICE.equals(action)) {
            String msg = intent.getStringExtra(EXTRA_TEXT);
            if (msg == null || msg.trim().isEmpty()) {
                msg = cfg.buildSpeechText(System.currentTimeMillis(), ctx);
            }
            TtsHelper.speak(ctx.getApplicationContext(), msg, cfg.ttsRate, cfg.ttsPitch,
                    AppConfig.POLICY_ALWAYS.equals(cfg.silentPolicy));
        } else if (ACTION_SNOOZE.equals(action)) {
            AlarmScheduler.scheduleSnooze(ctx, cfg.snoozeMinutes);
            if (nm != null) nm.cancel(ReminderReceiver.NOTIF_ID);
            showInfo(ctx, nm, ReminderReceiver.NOTIF_ID, "Snoozed for " + cfg.snoozeMinutes + " min", "Will announce again shortly.");
        } else if (ACTION_DISMISS.equals(action)) {
            if (nm != null) nm.cancel(ReminderReceiver.NOTIF_ID);
        } else if (ACTION_TASK_DONE.equals(action)) {
            String id = intent.getStringExtra(TaskAlarmReceiver.EXTRA_NOTE_ID);
            NoteItem item = NoteStore.getById(ctx, id);
            if (item != null) {
                item.status = NoteItem.STATUS_DONE;
                item.reminderAtMs = 0L;
                NoteStore.upsert(ctx, item);
                AlarmScheduler.cancelTaskAlarm(ctx, item.reminderAlarmId);
                if (nm != null) nm.cancel(item.reminderAlarmId);
                showInfo(ctx, nm, item.reminderAlarmId, "Marked Done", item.displayTitle());
            }
        } else if (ACTION_TASK_SNOOZE_1H.equals(action)) {
            String id = intent.getStringExtra(TaskAlarmReceiver.EXTRA_NOTE_ID);
            NoteItem item = NoteStore.getById(ctx, id);
            if (item != null) {
                item.reminderAtMs = System.currentTimeMillis() + 3600_000L;
                NoteStore.upsert(ctx, item);
                AlarmScheduler.scheduleTaskAlarm(ctx, item);
                if (nm != null) nm.cancel(item.reminderAlarmId);
                showInfo(ctx, nm, item.reminderAlarmId, "Task Snoozed 1h", item.displayTitle());
            }
        }
    }

    private static void showInfo(Context ctx, NotificationManager nm, int notifId, String title, String text) {
        if (nm == null) return;
        ReminderReceiver.ensureChannel(ctx);
        Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(ctx, ReminderReceiver.CHANNEL_ID).setTimeoutAfter(4000L)
                : new Notification.Builder(ctx);
        nb.setSmallIcon(R.drawable.ic_stat_hourflow)
                .setColor(Color.parseColor("#38BDF8"))
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true);
        try {
            nm.notify(notifId, nb.build());
        } catch (Throwable ignored) {}
    }
}
