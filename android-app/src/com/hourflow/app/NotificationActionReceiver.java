package com.hourflow.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;

public class NotificationActionReceiver extends BroadcastReceiver {
    public static final String ACTION_QUICK_REPLY = "com.hourflow.app.ACTION_QUICK_REPLY";
    public static final String ACTION_DONE = "com.hourflow.app.ACTION_DONE";
    public static final String ACTION_SNOOZE = "com.hourflow.app.ACTION_SNOOZE";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        AppConfig cfg = AppConfig.load(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);

        if (ACTION_QUICK_REPLY.equals(action)) {
            Bundle results = RemoteInput.getResultsFromIntent(intent);
            String replyText = results != null
                    ? String.valueOf(results.getCharSequence(ReminderReceiver.KEY_QUICK_REPLY, "")).trim()
                    : "";
            if (!replyText.isEmpty()) {
                String cat = inferCategory(replyText, cfg.defaultCategory);
                CheckInEntry entry = new CheckInEntry(
                        null, System.currentTimeMillis(), replyText, cat, "quick_reply"
                );
                DataStore.upsert(ctx, entry);
                HourFlowWidgetProvider.updateAll(ctx);
                showConfirmed(ctx, nm, "Logged to " + cat, replyText);
            } else if (nm != null) {
                nm.cancel(ReminderReceiver.NOTIF_ID);
            }
        } else if (ACTION_DONE.equals(action)) {
            CheckInEntry entry = new CheckInEntry(
                    null, System.currentTimeMillis(), "Checked in on time", cfg.defaultCategory, "done_action"
            );
            DataStore.upsert(ctx, entry);
            HourFlowWidgetProvider.updateAll(ctx);
            if (nm != null) nm.cancel(ReminderReceiver.NOTIF_ID);
        } else if (ACTION_SNOOZE.equals(action)) {
            AlarmScheduler.scheduleSnooze(ctx, cfg.snoozeMinutes);
            if (nm != null) nm.cancel(ReminderReceiver.NOTIF_ID);
            showConfirmed(ctx, nm, "Snoozed for " + cfg.snoozeMinutes + " min", "We'll check back in shortly.");
        }
    }

    private static String inferCategory(String text, String fallback) {
        String lower = text.toLowerCase();
        if (lower.contains("meet") || lower.contains("call") || lower.contains("sync") || lower.contains("standup")) {
            return "Meeting";
        }
        if (lower.contains("break") || lower.contains("lunch") || lower.contains("coffee") || lower.contains("walk") || lower.contains("water")) {
            return "Break";
        }
        if (lower.contains("email") || lower.contains("admin") || lower.contains("slack") || lower.contains("plan") || lower.contains("review")) {
            return "Admin";
        }
        if (lower.contains("gym") || lower.contains("read") || lower.contains("family") || lower.contains("errand") || lower.contains("personal")) {
            return "Personal";
        }
        return fallback;
    }

    private static void showConfirmed(Context ctx, NotificationManager nm, String title, String text) {
        if (nm == null) return;
        ReminderReceiver.ensureChannel(ctx);
        Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(ctx, ReminderReceiver.CHANNEL_ID).setTimeoutAfter(4500L)
                : new Notification.Builder(ctx);
        nb.setSmallIcon(R.drawable.ic_stat_hourflow)
                .setColor(Color.parseColor("#34D399"))
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true);
        try {
            nm.notify(ReminderReceiver.NOTIF_ID, nb.build());
        } catch (Throwable ignored) {
        }
    }
}
