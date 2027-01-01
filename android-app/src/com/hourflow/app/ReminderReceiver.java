package com.hourflow.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class ReminderReceiver extends BroadcastReceiver {
    public static final String CHANNEL_ID = "hourflow_reminders_v2";
    public static final String KEY_QUICK_REPLY = "key_quick_reply_text";
    public static final int NOTIF_ID = 4201;

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent != null ? intent.getAction() : "";
        boolean isSnooze = AlarmScheduler.ACTION_SNOOZE_FIRE.equals(action);
        AppConfig cfg = AppConfig.load(ctx);
        long now = System.currentTimeMillis();

        if (!isSnooze) {
            AlarmScheduler.scheduleNext(ctx);
        }

        if (!isSnooze && cfg.isPaused(now)) {
            return;
        }
        if (!isSnooze && !AlarmScheduler.isWithinActiveWindow(cfg, now)) {
            return;
        }

        showReminderNotification(ctx, cfg, now, false);
        TtsHelper.playAlert(ctx, cfg, cfg.buildSpeechText(now), false);
        HourFlowWidgetProvider.updateAll(ctx);
    }

    public static void ensureChannel(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                "Hourly Focus Check-Ins",
                NotificationManager.IMPORTANCE_HIGH
        );
        ch.setDescription("HourFlow check-in alerts with quick reply, done, and snooze actions.");
        ch.enableLights(true);
        ch.setLightColor(Color.parseColor("#38BDF8"));
        ch.enableVibration(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    public static void showReminderNotification(Context ctx, AppConfig cfg, long nowMs, boolean isTest) {
        ensureChannel(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        String timeLabel = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(nowMs));
        String title = (isTest ? "Preview • " : "") + timeLabel + " Check-In";
        String body = "What are you focusing on right now? Reply here or tap to log with voice.";
        Icon actionIcon = Icon.createWithResource(ctx, R.drawable.ic_stat_hourflow);

        Intent openIntent = new Intent(ctx, MainActivity.class);
        openIntent.setAction(MainActivity.ACTION_OPEN_CHECKIN);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                ctx, 2001, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        // Quick Reply action (MUST be FLAG_MUTABLE on Android 12+)
        Intent replyIntent = new Intent(ctx, NotificationActionReceiver.class);
        replyIntent.setAction(NotificationActionReceiver.ACTION_QUICK_REPLY);
        int replyFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        PendingIntent replyPi = PendingIntent.getBroadcast(ctx, 2002, replyIntent, replyFlags);
        RemoteInput remoteInput = new RemoteInput.Builder(KEY_QUICK_REPLY)
                .setLabel("What did you work on?")
                .setChoices(new CharSequence[] {"Deep work session", "Team meeting", "Short break", "Email & admin"})
                .build();
        Notification.Action replyAction = new Notification.Action.Builder(
                actionIcon, "Quick Reply", replyPi)
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(true)
                .build();

        // Done action
        Intent doneIntent = new Intent(ctx, NotificationActionReceiver.class);
        doneIntent.setAction(NotificationActionReceiver.ACTION_DONE);
        PendingIntent donePi = PendingIntent.getBroadcast(
                ctx, 2003, doneIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        Notification.Action doneAction = new Notification.Action.Builder(actionIcon, "Done", donePi).build();

        // Snooze action
        Intent snoozeIntent = new Intent(ctx, NotificationActionReceiver.class);
        snoozeIntent.setAction(NotificationActionReceiver.ACTION_SNOOZE);
        PendingIntent snoozePi = PendingIntent.getBroadcast(
                ctx, 2004, snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        Notification.Action snoozeAction = new Notification.Action.Builder(
                actionIcon, "Snooze " + cfg.snoozeMinutes + "m", snoozePi).build();

        Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(ctx, CHANNEL_ID)
                : new Notification.Builder(ctx).setPriority(Notification.PRIORITY_HIGH);

        nb.setSmallIcon(R.drawable.ic_stat_hourflow)
                .setColor(Color.parseColor("#38BDF8"))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(contentPi)
                .addAction(replyAction)
                .addAction(doneAction)
                .addAction(snoozeAction);

        try {
            nm.notify(NOTIF_ID, nb.build());
        } catch (Throwable ignored) {
        }
    }
}
