package com.hourflow.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.media.PlaybackParams;
import android.os.Build;

import java.io.File;

public class AudioHelper {
    public static final int MAX_DURATION_MS = 5 * 60 * 1000; // 5 minutes hard cap per PRD D-1
    public static final long MIN_FREE_BYTES = 20L * 1024L * 1024L; // 20 MB safety threshold

    public static boolean hasEnoughSpace(Context ctx) {
        try {
            return ctx.getFilesDir().getUsableSpace() >= MIN_FREE_BYTES;
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** Real MPEG-4 / AAC-LC mono 32 kbps recorder with Pause/Resume & 5-minute cap. */
    public static class VoiceRecorder {
        private MediaRecorder recorder;
        private File outputFile;
        private String relativePath;
        private boolean recording = false;
        private boolean paused = false;
        private long accumulatedMs = 0L;
        private long segmentStartMs = 0L;

        public String start(Context ctx, String noteId) throws Exception {
            stopAndDiscard();
            String rel = "audio/" + noteId + "_" + System.currentTimeMillis() + ".m4a";
            File dir = NoteStore.audioDir(ctx);
            File out = new File(dir, rel.substring("audio/".length()));

            MediaRecorder mr = (Build.VERSION.SDK_INT >= 31)
                    ? new MediaRecorder(ctx)
                    : new MediaRecorder();
            mr.setAudioSource(MediaRecorder.AudioSource.MIC);
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mr.setAudioChannels(1);
            mr.setAudioSamplingRate(44100);
            mr.setAudioEncodingBitRate(32000);
            mr.setMaxDuration(MAX_DURATION_MS);
            mr.setOutputFile(out.getAbsolutePath());
            mr.prepare();
            mr.start();

            this.recorder = mr;
            this.outputFile = out;
            this.relativePath = rel;
            this.recording = true;
            this.paused = false;
            this.accumulatedMs = 0L;
            this.segmentStartMs = System.currentTimeMillis();
            return rel;
        }

        public void pause() {
            if (!recording || paused || recorder == null) return;
            try {
                recorder.pause();
                accumulatedMs += System.currentTimeMillis() - segmentStartMs;
                paused = true;
            } catch (Throwable ignored) {}
        }

        public void resume() {
            if (!recording || !paused || recorder == null) return;
            try {
                recorder.resume();
                segmentStartMs = System.currentTimeMillis();
                paused = false;
            } catch (Throwable ignored) {}
        }

        public int elapsedMs() {
            if (!recording) return (int) accumulatedMs;
            if (paused) return (int) accumulatedMs;
            return (int) (accumulatedMs + (System.currentTimeMillis() - segmentStartMs));
        }

        public int maxAmplitude() {
            if (!recording || paused || recorder == null) return 0;
            try {
                return recorder.getMaxAmplitude();
            } catch (Throwable ignored) {
                return 0;
            }
        }

        public boolean isRecording() { return recording; }
        public boolean isPaused() { return paused; }

        public SavedClip stopAndSave() {
            if (!recording || recorder == null) return null;
            int dur = elapsedMs();
            try {
                recorder.stop();
            } catch (Throwable ignored) {}
            try { recorder.reset(); recorder.release(); } catch (Throwable ignored) {}
            recorder = null;
            recording = false;
            paused = false;
            if (outputFile == null || !outputFile.exists() || outputFile.length() < 100L) {
                if (outputFile != null) outputFile.delete();
                return null;
            }
            SavedClip clip = new SavedClip(relativePath, Math.max(1000, dur), outputFile.length());
            outputFile = null;
            relativePath = null;
            return clip;
        }

        public void stopAndDiscard() {
            if (recorder != null) {
                try { recorder.stop(); } catch (Throwable ignored) {}
                try { recorder.reset(); recorder.release(); } catch (Throwable ignored) {}
                recorder = null;
            }
            recording = false;
            paused = false;
            accumulatedMs = 0L;
            if (outputFile != null && outputFile.exists()) {
                try { outputFile.delete(); } catch (Throwable ignored) {}
            }
            outputFile = null;
            relativePath = null;
        }
    }

    public static class SavedClip {
        public final String relativePath;
        public final int durationMs;
        public final long sizeBytes;
        public SavedClip(String relativePath, int durationMs, long sizeBytes) {
            this.relativePath = relativePath;
            this.durationMs = durationMs;
            this.sizeBytes = sizeBytes;
        }
    }

    /** Clean inline MediaPlayer wrapper with scrub & speed control. */
    public static class VoicePlayer {
        private MediaPlayer player;
        private String loadedPath;
        private float speed = 1.0f;

        public boolean isPlaying() {
            return player != null && player.isPlaying();
        }

        public String getLoadedPath() {
            return loadedPath;
        }

        public int currentPositionMs() {
            try { return player != null ? player.getCurrentPosition() : 0; }
            catch (Throwable ignored) { return 0; }
        }

        public int durationMs() {
            try { return player != null ? player.getDuration() : 0; }
            catch (Throwable ignored) { return 0; }
        }

        public void seekTo(int ms) {
            try { if (player != null) player.seekTo(ms); }
            catch (Throwable ignored) {}
        }

        public void setSpeed(float s) {
            this.speed = s;
            applySpeed();
        }

        private void applySpeed() {
            if (player == null) return;
            try {
                if (player.isPlaying()) {
                    PlaybackParams pp = player.getPlaybackParams();
                    pp.setSpeed(speed);
                    player.setPlaybackParams(pp);
                }
            } catch (Throwable ignored) {}
        }

        public boolean toggle(File file, final Runnable onComplete, final Runnable onError) {
            if (file == null || !file.exists()) {
                if (onError != null) onError.run();
                return false;
            }
            String path = file.getAbsolutePath();
            if (player != null && path.equals(loadedPath)) {
                try {
                    if (player.isPlaying()) {
                        player.pause();
                        return false;
                    } else {
                        player.start();
                        applySpeed();
                        return true;
                    }
                } catch (Throwable ignored) {}
            }
            release();
            try {
                MediaPlayer mp = new MediaPlayer();
                mp.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
                mp.setDataSource(path);
                mp.setOnCompletionListener(p -> {
                    if (onComplete != null) onComplete.run();
                });
                mp.setOnErrorListener((p, what, extra) -> {
                    if (onError != null) onError.run();
                    return true;
                });
                mp.prepare();
                mp.start();
                player = mp;
                loadedPath = path;
                applySpeed();
                return true;
            } catch (Throwable e) {
                release();
                if (onError != null) onError.run();
                return false;
            }
        }

        public void release() {
            if (player != null) {
                try { if (player.isPlaying()) player.stop(); } catch (Throwable ignored) {}
                try { player.release(); } catch (Throwable ignored) {}
                player = null;
            }
            loadedPath = null;
        }
    }

    public static AudioManager audioManager(Context ctx) {
        return (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
    }
}
