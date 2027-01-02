package com.hourflow.app;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/**
 * Short-lived Foreground Service (mediaPlayback) that guarantees chime + personal voice clip
 * or Text-to-Speech finish playing reliably when the phone is locked or in Doze mode.
 *
 * Holds a continuous PARTIAL_WAKE_LOCK from start until audio playback completes (or 42s safety cap),
 * requests transient ducking AudioFocus, and then detaches cleanly leaving the notification visible.
 */
public class AnnouncementService extends Service {
    public static final String EXTRA_TEXT = "extra_text";
    public static final String EXTRA_TIMESTAMP_MS = "extra_timestamp_ms";
    public static final String EXTRA_FORCE_PLAY = "extra_force_play";
    public static final String EXTRA_NOTIF_ID = "extra_notif_id";
    public static final String EXTRA_IS_TASK = "extra_is_task";
    public static final String EXTRA_TITLE = "extra_title";

    private static final long MAX_WAKE_MS = 45_000L;
    private static final long WATCHDOG_MS = 42_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> {};
    private int activeRunId = 0;

    private final Runnable watchdog = this::stopGracefully;

    public static void startSafely(Context ctx, String speechText, long timestampMs,
                                   boolean forcePlay, int notifId, boolean isTask, String title) {
        Intent svc = new Intent(ctx, AnnouncementService.class);
        svc.putExtra(EXTRA_TEXT, speechText == null ? "" : speechText);
        svc.putExtra(EXTRA_TIMESTAMP_MS, timestampMs);
        svc.putExtra(EXTRA_FORCE_PLAY, forcePlay);
        svc.putExtra(EXTRA_NOTIF_ID, notifId);
        svc.putExtra(EXTRA_IS_TASK, isTask);
        svc.putExtra(EXTRA_TITLE, title == null ? "" : title);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.startForegroundService(svc);
            } else {
                ctx.startService(svc);
            }
        } catch (Throwable ignored) {
            // Fallback: play inline if the OS blocks foreground service launch for any reason
            AppConfig cfg = AppConfig.load(ctx);
            TtsHelper.playAlert(ctx.getApplicationContext(), cfg, speechText, timestampMs, forcePlay);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        final int runId = ++activeRunId;
        acquireWakeLock();
        handler.removeCallbacks(watchdog);
        handler.postDelayed(watchdog, WATCHDOG_MS);

        String speechText = intent != null ? intent.getStringExtra(EXTRA_TEXT) : "";
        long tsMs = intent != null ? intent.getLongExtra(EXTRA_TIMESTAMP_MS, System.currentTimeMillis()) : System.currentTimeMillis();
        boolean forcePlay = intent != null && intent.getBooleanExtra(EXTRA_FORCE_PLAY, false);
        int notifId = intent != null ? intent.getIntExtra(EXTRA_NOTIF_ID, ReminderReceiver.NOTIF_ID) : ReminderReceiver.NOTIF_ID;
        boolean isTask = intent != null && intent.getBooleanExtra(EXTRA_IS_TASK, false);
        String customTitle = intent != null ? intent.getStringExtra(EXTRA_TITLE) : "";

        AppConfig cfg = AppConfig.load(this);
        Notification notif = isTask
                ? ReminderReceiver.buildMinimalForegroundNotification(this, customTitle, speechText, TaskAlarmReceiver.TASK_CHANNEL_ID)
                : ReminderReceiver.buildReminderNotification(this, cfg, tsMs, speechText, false);

        // Always promote to foreground immediately (required within 5s of startForegroundService)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(notifId, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(notifId, notif);
            }
        } catch (Throwable ignored) {}

        requestFocus(AppConfig.POLICY_ALWAYS.equals(cfg.silentPolicy));

        TtsHelper.playAlertWithCallback(getApplicationContext(), cfg, speechText, tsMs, forcePlay, () -> {
            handler.post(() -> {
                if (runId == activeRunId) {
                    stopGracefully();
                }
            });
        });

        return START_NOT_STICKY;
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hourflow:announce");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null) wakeLock.acquire(MAX_WAKE_MS);
        } catch (Throwable ignored) {}
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {}
    }

    private void requestFocus(boolean useAlarmStream) {
        try {
            if (audioManager == null) {
                audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            }
            if (audioManager == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(useAlarmStream ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build();
                focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(attrs)
                        .setOnAudioFocusChangeListener(focusListener)
                        .build();
                audioManager.requestAudioFocus(focusRequest);
            } else {
                audioManager.requestAudioFocus(focusListener,
                        useAlarmStream ? AudioManager.STREAM_ALARM : AudioManager.STREAM_NOTIFICATION,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            }
        } catch (Throwable ignored) {}
    }

    private void abandonFocus() {
        try {
            if (audioManager == null) return;
            if (Build.VERSION.SDK_INT >= 26 && focusRequest != null) {
                audioManager.abandonAudioFocusRequest(focusRequest);
            } else {
                audioManager.abandonAudioFocus(focusListener);
            }
        } catch (Throwable ignored) {}
    }

    private void stopGracefully() {
        handler.removeCallbacks(watchdog);
        abandonFocus();
        releaseWakeLock();
        try {
            // Keep the reminder notification visible in the shade after audio finishes
            if (Build.VERSION.SDK_INT >= 24) {
                stopForeground(STOP_FOREGROUND_DETACH);
            } else {
                stopForeground(false);
            }
        } catch (Throwable ignored) {}
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(watchdog);
        abandonFocus();
        releaseWakeLock();
        super.onDestroy();
    }
}
