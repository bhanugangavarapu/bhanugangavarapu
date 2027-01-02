package com.hourflow.app;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.io.File;
import java.util.Calendar;
import java.util.Locale;
import java.util.UUID;

public class TtsHelper {
    private static TextToSpeech activeTts;
    private static MediaPlayer activePlayer;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static boolean shouldSkipForDnd(Context ctx, AppConfig cfg) {
        if (AppConfig.POLICY_ALWAYS.equals(cfg.silentPolicy)) return false;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                int filter = nm.getCurrentInterruptionFilter();
                if (filter == NotificationManager.INTERRUPTION_FILTER_NONE
                        || filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
                        || filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean isRingerSilentOrVibrate(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            int mode = am.getRingerMode();
            return mode == AudioManager.RINGER_MODE_SILENT || mode == AudioManager.RINGER_MODE_VIBRATE;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int soundResId(String soundId) {
        if ("marimba".equals(soundId)) return R.raw.chime_marimba;
        if ("bowl".equals(soundId)) return R.raw.chime_bowl;
        if ("ping".equals(soundId)) return R.raw.chime_ping;
        return R.raw.chime_crystal;
    }

    public static void playAlert(Context ctx, AppConfig cfg, String speechText, boolean forcePlay) {
        playAlert(ctx, cfg, speechText, System.currentTimeMillis(), forcePlay);
    }

    public static void playAlert(Context ctx, AppConfig cfg, String speechText, long timestampMs, boolean forcePlay) {
        playAlertWithCallback(ctx, cfg, speechText, timestampMs, forcePlay, null);
    }

    public static void playAlertWithCallback(Context ctx, AppConfig cfg, String speechText,
                                             long timestampMs, boolean forcePlay, final Runnable onAllDone) {
        final Context appCtx = ctx.getApplicationContext();
        boolean dnd = !forcePlay && shouldSkipForDnd(appCtx, cfg);
        if (dnd) {
            if (onAllDone != null) MAIN.post(onAllDone);
            return;
        }

        boolean ringerMuted = !forcePlay && isRingerSilentOrVibrate(appCtx);
        boolean allowAudio = forcePlay
                || AppConfig.POLICY_ALWAYS.equals(cfg.silentPolicy)
                || !ringerMuted;

        if (cfg.vibrateEnabled) vibrate(appCtx);
        if (!allowAudio) {
            if (onAllDone != null) MAIN.post(onAllDone);
            return;
        }

        final boolean useAlarmStream = AppConfig.POLICY_ALWAYS.equals(cfg.silentPolicy);
        final Runnable afterChime = () -> playVoiceForMode(appCtx, cfg, speechText, timestampMs, useAlarmStream, forcePlay, onAllDone);

        if (cfg.chimeEnabled) {
            playChimeWithDone(appCtx, cfg, useAlarmStream, afterChime);
        } else {
            afterChime.run();
        }
    }

    private static void playVoiceForMode(Context appCtx, AppConfig cfg, String speechText,
                                         long timestampMs, boolean useAlarmStream, boolean forcePlay,
                                         final Runnable onAllDone) {
        boolean wantVoice = cfg.ttsEnabled || forcePlay;
        if (!wantVoice) {
            if (onAllDone != null) MAIN.post(onAllDone);
            return;
        }

        String mode = cfg.voiceMode == null ? AppConfig.VOICE_MODE_TTS : cfg.voiceMode;

        // 1. Personal Hourly Clock Pack: exact clip for this hour
        if (AppConfig.VOICE_MODE_CLOCK_PACK.equals(mode)) {
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(timestampMs);
            int hr = cal.get(Calendar.HOUR_OF_DAY);
            if (VoiceStudioStore.hasHour(appCtx, hr)) {
                playClipFile(appCtx, VoiceStudioStore.fileForHour(appCtx, hr), useAlarmStream, onAllDone);
                return;
            }
            // Fallback to default phrase clip + natural spoken time
            if (VoiceStudioStore.hasPhrase(appCtx)) {
                final String naturalTime = VoiceStudioStore.naturalTimePhrase(timestampMs);
                playClipFile(appCtx, VoiceStudioStore.phraseFile(appCtx), useAlarmStream, () ->
                        MAIN.postDelayed(() -> speak(appCtx, naturalTime, cfg.ttsRate, cfg.ttsPitch, useAlarmStream, onAllDone), 220L));
                return;
            }
        }

        // 2. Shared Personal Clip + Natural Spoken Time
        if (AppConfig.VOICE_MODE_PHRASE_TIME.equals(mode) && VoiceStudioStore.hasPhrase(appCtx)) {
            final String naturalTime = VoiceStudioStore.naturalTimePhrase(timestampMs);
            playClipFile(appCtx, VoiceStudioStore.phraseFile(appCtx), useAlarmStream, () ->
                    MAIN.postDelayed(() -> speak(appCtx, naturalTime, cfg.ttsRate, cfg.ttsPitch, useAlarmStream, onAllDone), 220L));
            return;
        }

        // 3. Fallback / Standard System TTS
        if (speechText != null && !speechText.trim().isEmpty()) {
            speak(appCtx, speechText, cfg.ttsRate, cfg.ttsPitch, useAlarmStream, onAllDone);
        } else if (onAllDone != null) {
            MAIN.post(onAllDone);
        }
    }

    public static void previewChime(Context ctx, String soundId) {
        AppConfig tmp = new AppConfig();
        tmp.chimeSound = soundId;
        playChimeWithDone(ctx.getApplicationContext(), tmp, false, null);
    }

    public static void previewChime(Context ctx, AppConfig cfg) {
        playChimeWithDone(ctx.getApplicationContext(), cfg, false, null);
    }

    public static void previewClipFile(Context ctx, File file) {
        playClipFile(ctx.getApplicationContext(), file, false, null);
    }

    private static void playChimeWithDone(Context ctx, AppConfig cfg, boolean useAlarmStream, final Runnable onDone) {
        String soundId = cfg != null ? cfg.chimeSound : "crystal";
        boolean isCustom = AppConfig.CHIME_CUSTOM.equals(soundId);
        Uri targetUri = null;
        if (isCustom) {
            targetUri = CustomChimeHelper.resolveCustomUri(ctx, cfg);
        }
        if (targetUri == null) {
            isCustom = false;
            targetUri = Uri.parse("android.resource://" + ctx.getPackageName() + "/" + soundResId(soundId));
        }
        playChimeUri(ctx, targetUri, isCustom, useAlarmStream, onDone);
    }

    private static void playChimeUri(final Context ctx, Uri uri, final boolean allowFallbackToDefault,
                                     final boolean useAlarmStream, final Runnable onDone) {
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        final PowerManager.WakeLock wl = pm != null
                ? pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hourflow:chime")
                : null;
        if (wl != null) {
            try { wl.acquire(16_000L); } catch (Throwable ignored) {}
        }

        final boolean[] finished = new boolean[] {false};
        final Runnable[] timeoutRef = new Runnable[1];
        final MediaPlayer[] mpRef = new MediaPlayer[1];

        final Runnable finishOnce = () -> {
            if (finished[0]) return;
            finished[0] = true;
            if (timeoutRef[0] != null) MAIN.removeCallbacks(timeoutRef[0]);
            if (mpRef[0] != null) {
                releasePlayer(mpRef[0]);
                mpRef[0] = null;
            }
            releaseWake(wl);
            if (onDone != null) MAIN.postDelayed(onDone, 140L);
        };

        try {
            stopActivePlayer();
            MediaPlayer mp = new MediaPlayer();
            mpRef[0] = mp;
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(useAlarmStream ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            mp.setAudioAttributes(attrs);
            mp.setDataSource(ctx, uri);
            mp.setOnPreparedListener(player -> {
                if (finished[0]) { releasePlayer(player); return; }
                player.start();
            });
            mp.setOnCompletionListener(player -> finishOnce.run());
            mp.setOnErrorListener((player, what, extra) -> {
                if (finished[0]) return true;
                if (allowFallbackToDefault) {
                    finished[0] = true;
                    if (timeoutRef[0] != null) MAIN.removeCallbacks(timeoutRef[0]);
                    releasePlayer(player);
                    mpRef[0] = null;
                    releaseWake(wl);
                    Uri fallback = Uri.parse("android.resource://" + ctx.getPackageName() + "/" + R.raw.chime_crystal);
                    playChimeUri(ctx, fallback, false, useAlarmStream, onDone);
                    return true;
                }
                finishOnce.run();
                return true;
            });
            // Cap long custom ringtones/songs at 12s so spoken time always plays promptly
            timeoutRef[0] = () -> {
                if (!finished[0]) {
                    try {
                        if (mpRef[0] != null && mpRef[0].isPlaying()) mpRef[0].stop();
                    } catch (Throwable ignored) {}
                    finishOnce.run();
                }
            };
            MAIN.postDelayed(timeoutRef[0], 12_000L);
            activePlayer = mp;
            mp.prepareAsync();
        } catch (Throwable ignored) {
            if (mpRef[0] != null) { releasePlayer(mpRef[0]); mpRef[0] = null; }
            releaseWake(wl);
            if (allowFallbackToDefault) {
                Uri fallback = Uri.parse("android.resource://" + ctx.getPackageName() + "/" + R.raw.chime_crystal);
                playChimeUri(ctx, fallback, false, useAlarmStream, onDone);
            } else if (onDone != null) {
                MAIN.post(onDone);
            }
        }
    }

    public static void playClipFile(Context ctx, File file, boolean useAlarmStream, final Runnable onDone) {
        if (file == null || !file.exists()) {
            if (onDone != null) MAIN.post(onDone);
            return;
        }
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        final PowerManager.WakeLock wl = pm != null
                ? pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hourflow:voiceclip")
                : null;
        if (wl != null) {
            try { wl.acquire(35_000L); } catch (Throwable ignored) {}
        }
        try {
            stopActivePlayer();
            MediaPlayer mp = new MediaPlayer();
            // Use ALARM stream when Always Announce is on; NOTIFICATION otherwise (avoid USAGE_ASSISTANT being muted on lock screen)
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(useAlarmStream ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build();
            mp.setAudioAttributes(attrs);
            mp.setDataSource(file.getAbsolutePath());
            mp.setOnPreparedListener(MediaPlayer::start);
            mp.setOnCompletionListener(player -> {
                releasePlayer(player);
                releaseWake(wl);
                if (onDone != null) MAIN.post(onDone);
            });
            mp.setOnErrorListener((player, what, extra) -> {
                releasePlayer(player);
                releaseWake(wl);
                if (onDone != null) MAIN.post(onDone);
                return true;
            });
            activePlayer = mp;
            mp.prepareAsync();
        } catch (Throwable ignored) {
            releaseWake(wl);
            if (onDone != null) MAIN.post(onDone);
        }
    }

    private static void stopActivePlayer() {
        if (activePlayer != null) {
            try { activePlayer.stop(); activePlayer.release(); } catch (Throwable ignored) {}
            activePlayer = null;
        }
    }

    private static void releasePlayer(MediaPlayer player) {
        try { player.release(); } catch (Throwable ignored) {}
        if (activePlayer == player) activePlayer = null;
    }

    public static void speak(Context ctx, String text, float rate, float pitch, boolean useAlarmStream) {
        speak(ctx, text, rate, pitch, useAlarmStream, null);
    }

    public static void speak(Context ctx, String text, float rate, float pitch,
                             boolean useAlarmStream, final Runnable onDone) {
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        final PowerManager.WakeLock wl = pm != null
                ? pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hourflow:tts")
                : null;
        if (wl != null) {
            try { wl.acquire(28_000L); } catch (Throwable ignored) {}
        }

        final boolean[] finished = new boolean[] {false};
        final Runnable finishOnce = () -> {
            if (finished[0]) return;
            finished[0] = true;
            cleanupTts(wl);
            if (onDone != null) MAIN.post(onDone);
        };

        MAIN.post(() -> {
            try {
                if (activeTts != null) {
                    try { activeTts.stop(); activeTts.shutdown(); } catch (Exception ignored) {}
                    activeTts = null;
                }
                activeTts = new TextToSpeech(ctx, status -> {
                    if (status != TextToSpeech.SUCCESS || activeTts == null) {
                        finishOnce.run();
                        return;
                    }
                    try {
                        int lr = activeTts.setLanguage(Locale.getDefault());
                        if (lr == TextToSpeech.LANG_MISSING_DATA || lr == TextToSpeech.LANG_NOT_SUPPORTED) {
                            int en = activeTts.setLanguage(Locale.ENGLISH);
                            if (en == TextToSpeech.LANG_MISSING_DATA || en == TextToSpeech.LANG_NOT_SUPPORTED) {
                                activeTts.setLanguage(Locale.US);
                            }
                        }
                        activeTts.setSpeechRate(Math.max(0.6f, Math.min(1.6f, rate)));
                        activeTts.setPitch(Math.max(0.7f, Math.min(1.4f, pitch)));
                        // Use ALARM stream on Always Announce; NOTIFICATION stream otherwise so lock screen doesn't silence it
                        AudioAttributes attrs = new AudioAttributes.Builder()
                                .setUsage(useAlarmStream ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_NOTIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build();
                        activeTts.setAudioAttributes(attrs);
                        final String uttId = UUID.randomUUID().toString();
                        activeTts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            @Override public void onStart(String id) {}
                            @Override public void onDone(String id) { MAIN.post(finishOnce); }
                            @Override public void onError(String id) { MAIN.post(finishOnce); }
                            @Override public void onError(String id, int errorCode) { MAIN.post(finishOnce); }
                        });
                        int res = activeTts.speak(text, TextToSpeech.QUEUE_FLUSH, null, uttId);
                        if (res == TextToSpeech.ERROR) {
                            finishOnce.run();
                            return;
                        }
                        // Safety cap (25s handles cold TTS binding on locked phones + longer custom prompts)
                        MAIN.postDelayed(finishOnce, 25_000L);
                    } catch (Throwable e) {
                        finishOnce.run();
                    }
                });
            } catch (Throwable e) {
                finishOnce.run();
            }
        });
    }

    private static void cleanupTts(PowerManager.WakeLock wl) {
        MAIN.post(() -> {
            if (activeTts != null) {
                try { activeTts.stop(); activeTts.shutdown(); } catch (Exception ignored) {}
                activeTts = null;
            }
            releaseWake(wl);
        });
    }

    private static void releaseWake(PowerManager.WakeLock wl) {
        if (wl != null && wl.isHeld()) {
            try { wl.release(); } catch (Exception ignored) {}
        }
    }

    public static void vibrate(Context ctx) {
        try {
            Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                long[] pattern = new long[] {0, 110, 80, 160};
                if (Build.VERSION.SDK_INT >= 26) {
                    v.vibrate(VibrationEffect.createWaveform(pattern, -1));
                } else {
                    v.vibrate(pattern, -1);
                }
            }
        } catch (Throwable ignored) {}
    }
}
