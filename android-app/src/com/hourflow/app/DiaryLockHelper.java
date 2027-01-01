package com.hourflow.app;

import android.app.Activity;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Opt-in Privacy Lock for the Yearly Daily Diary tab.
 * Uses salted SHA-256 4-digit PIN + optional Android device credential/biometric prompt
 * (KeyguardManager.createConfirmDeviceCredentialIntent — zero external deps, API 24-35).
 */
public class DiaryLockHelper {
    public static final int REQ_DEVICE_UNLOCK = 505;

    private static boolean sessionUnlocked = false;
    private static long lastBackgroundMs = 0L;

    public static void markAppPaused() {
        lastBackgroundMs = System.currentTimeMillis();
    }

    public static void lockNow() {
        sessionUnlocked = false;
    }

    public static void markUnlocked() {
        sessionUnlocked = true;
    }

    public static boolean isLocked(AppConfig cfg) {
        if (!cfg.diaryLockEnabled) return false;
        if (!sessionUnlocked) return true;
        if (lastBackgroundMs > 0L && cfg.diaryAutoLockSec >= 0) {
            long elapsedSec = (System.currentTimeMillis() - lastBackgroundMs) / 1000L;
            if (cfg.diaryAutoLockSec == 0 || elapsedSec >= cfg.diaryAutoLockSec) {
                sessionUnlocked = false;
                return true;
            }
        }
        return false;
    }

    public static boolean hasPin(AppConfig cfg) {
        return cfg.diaryPinHash != null && !cfg.diaryPinHash.isEmpty();
    }

    public static void setPin(Context ctx, AppConfig cfg, String pin) {
        byte[] saltBytes = new byte[12];
        new SecureRandom().nextBytes(saltBytes);
        String salt = toHex(saltBytes);
        cfg.diaryPinSalt = salt;
        cfg.diaryPinHash = sha256(salt + ":" + pin);
        cfg.diaryLockEnabled = true;
        cfg.save(ctx);
        markUnlocked();
    }

    public static boolean verifyPin(AppConfig cfg, String pin) {
        if (!hasPin(cfg)) return false;
        return cfg.diaryPinHash.equals(sha256(cfg.diaryPinSalt + ":" + pin));
    }

    public static boolean canUseDeviceCredential(Context ctx) {
        try {
            KeyguardManager km = (KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isDeviceSecure();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean launchDeviceCredential(Activity act) {
        try {
            KeyguardManager km = (KeyguardManager) act.getSystemService(Context.KEYGUARD_SERVICE);
            if (km == null || !km.isDeviceSecure()) return false;
            Intent intent = km.createConfirmDeviceCredentialIntent(
                    "Unlock HourFlow Diary", "Verify with Fingerprint, Face, or Device PIN");
            if (intent != null) {
                act.startActivityForResult(intent, REQ_DEVICE_UNLOCK);
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static String autoLockLabel(int sec) {
        if (sec == 0) return "Immediately";
        if (sec == 60) return "After 1 min";
        if (sec == 300) return "After 5 min";
        return "On app close";
    }

    public static void showPinDialog(final Activity act, final ThemePalette theme, final String title,
                                     final String subtitle, final boolean allowDeviceBtn,
                                     final PinCallback cb) {
        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final StringBuilder entered = new StringBuilder();

        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(GlassViews.glassCard(act, theme, 26, true));
        card.setPadding(GlassViews.dp(act, 22), GlassViews.dp(act, 22), GlassViews.dp(act, 22), GlassViews.dp(act, 18));

        card.addView(GlassViews.icon(act, R.drawable.ic_lock, theme.accent, 26));
        TextView t = new TextView(act);
        t.setText(title);
        t.setTextSize(18f);
        t.setTextColor(theme.textPrimary);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setPadding(0, GlassViews.dp(act, 8), 0, GlassViews.dp(act, 4));
        card.addView(t);

        TextView sub = new TextView(act);
        sub.setText(subtitle);
        sub.setTextSize(12.5f);
        sub.setTextColor(theme.textSecondary);
        sub.setGravity(Gravity.CENTER);
        card.addView(sub);

        final TextView dots = new TextView(act);
        dots.setText("○  ○  ○  ○");
        dots.setTextSize(22f);
        dots.setTextColor(theme.accent);
        dots.setPadding(0, GlassViews.dp(act, 16), 0, GlassViews.dp(act, 16));
        card.addView(dots);

        String[][] rows = new String[][] {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"Cancel", "0", "⌫"}
        };

        Runnable refreshDots = () -> {
            StringBuilder d = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                if (i > 0) d.append("  ");
                d.append(i < entered.length() ? "●" : "○");
            }
            dots.setText(d.toString());
        };

        for (String[] row : rows) {
            LinearLayout r = new LinearLayout(act);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER);
            for (final String key : row) {
                TextView btn = new TextView(act);
                btn.setText(key);
                btn.setTextSize(key.length() > 1 ? 13f : 18f);
                btn.setTextColor(key.length() > 1 ? theme.textSecondary : theme.textPrimary);
                btn.setTypeface(Typeface.create("sans-serif-medium", key.length() > 1 ? Typeface.NORMAL : Typeface.BOLD));
                btn.setGravity(Gravity.CENTER);
                btn.setBackground(GlassViews.inputSurface(act, theme, 18));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, GlassViews.dp(act, 50), 1f);
                lp.setMargins(GlassViews.dp(act, 5), GlassViews.dp(act, 5), GlassViews.dp(act, 5), GlassViews.dp(act, 5));
                btn.setOnClickListener(v -> {
                    if ("Cancel".equals(key)) {
                        dlg.dismiss();
                    } else if ("⌫".equals(key)) {
                        if (entered.length() > 0) entered.deleteCharAt(entered.length() - 1);
                        refreshDots.run();
                    } else if (entered.length() < 4) {
                        entered.append(key);
                        refreshDots.run();
                        if (entered.length() == 4) {
                            String code = entered.toString();
                            boolean ok = cb.onPinComplete(code);
                            if (ok) {
                                dlg.dismiss();
                            } else {
                                Toast.makeText(act, "Incorrect PIN", Toast.LENGTH_SHORT).show();
                                entered.setLength(0);
                                refreshDots.run();
                            }
                        }
                    }
                });
                GlassViews.attachPressScale(btn);
                r.addView(btn, lp);
            }
            card.addView(r, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        if (allowDeviceBtn && canUseDeviceCredential(act)) {
            TextView bio = new TextView(act);
            bio.setText("Use Fingerprint / Device Lock");
            bio.setTextSize(13f);
            bio.setTextColor(theme.accent);
            bio.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            bio.setGravity(Gravity.CENTER);
            bio.setPadding(0, GlassViews.dp(act, 14), 0, GlassViews.dp(act, 4));
            bio.setOnClickListener(v -> {
                dlg.dismiss();
                launchDeviceCredential(act);
            });
            card.addView(bio);
        }

        dlg.setContentView(card);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(act.getResources().getDisplayMetrics().widthPixels - GlassViews.dp(act, 36), GlassViews.dp(act, 380));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    public interface PinCallback {
        boolean onPinComplete(String pin);
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return toHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Throwable e) {
            return String.valueOf(input.hashCode());
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xFF));
        return sb.toString();
    }
}
