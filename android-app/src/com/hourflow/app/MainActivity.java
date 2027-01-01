package com.hourflow.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQ_NOTIF_PERM = 501;

    private AppConfig cfg;
    private ThemePalette theme;

    private FrameLayout rootFrame;
    private GlassViews.AuroraBackgroundView auroraBg;
    private LinearLayout contentContainer;
    private ScrollView scrollView;
    private LinearLayout navBar;

    private int activeTab = 0; // 0 = Home, 1 = Settings
    private int insetTop = 0;
    private int insetBottom = 0;

    private GlassViews.CountdownRingView liveRing;
    private TextView liveStatusPill;
    private TextView livePauseBtn;
    private TextView liveMessagePreview;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (activeTab == 0 && liveRing != null) {
                refreshCountdownUI();
            }
            handler.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            cfg = AppConfig.load(this);
            theme = ThemePalette.byId(cfg.themeId);

            buildRootShell();
            setupWindow();
            renderActiveTab();

            try {
                if (cfg.remindersEnabled) {
                    AlarmScheduler.scheduleNext(this);
                }
            } catch (Throwable ignored) {}

            handler.postDelayed(() -> {
                try { requestNotificationPermissionIfNeeded(); } catch (Throwable ignored) {}
            }, 450L);
        } catch (Throwable t) {
            LinearLayout errBox = new LinearLayout(this);
            errBox.setOrientation(LinearLayout.VERTICAL);
            errBox.setBackgroundColor(Color.parseColor("#0A0D1E"));
            errBox.setPadding(64, 120, 64, 64);
            TextView title = new TextView(this);
            title.setText("HourFlow Startup Issue");
            title.setTextColor(Color.WHITE);
            title.setTextSize(20f);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            TextView msg = new TextView(this);
            msg.setText(t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage()));
            msg.setTextColor(Color.parseColor("#CBD5E1"));
            msg.setTextSize(13f);
            msg.setPadding(0, 24, 0, 0);
            errBox.addView(title);
            errBox.addView(msg);
            setContentView(errBox);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (auroraBg == null || navBar == null || contentContainer == null) return;
        try {
            cfg = AppConfig.load(this);
            theme = ThemePalette.byId(cfg.themeId);
            applySystemBarAppearance();
            auroraBg.setTheme(theme);
            renderNavBar();
            renderActiveTab();
            handler.removeCallbacks(ticker);
            handler.post(ticker);
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        super.onPause();
    }

    private void setupWindow() {
        try {
            Window w = getWindow();
            if (w == null) return;
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false);
            } else {
                w.getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                );
            }
            applySystemBarAppearance();
        } catch (Throwable ignored) {}
    }

    private void applySystemBarAppearance() {
        try {
            Window w = getWindow();
            if (w == null) return;
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController ctrl = w.getInsetsController();
                if (ctrl != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    ctrl.setSystemBarsAppearance(theme.isLight ? mask : 0, mask);
                }
            }
        } catch (Throwable ignored) {}
    }

    private void buildRootShell() {
        rootFrame = new FrameLayout(this);

        auroraBg = new GlassViews.AuroraBackgroundView(this);
        auroraBg.setTheme(theme);
        rootFrame.addView(auroraBg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scrollView = new ScrollView(this);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setClipToPadding(false);

        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(contentContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rootFrame.addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams navLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(62));
        navLp.gravity = Gravity.BOTTOM;
        navLp.setMargins(dp(36), 0, dp(36), dp(16));
        rootFrame.addView(navBar, navLp);

        rootFrame.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                insetTop = sys.top;
                insetBottom = sys.bottom;
            } else {
                insetTop = insets.getSystemWindowInsetTop();
                insetBottom = insets.getSystemWindowInsetBottom();
            }
            applyInsets();
            return insets;
        });

        setContentView(rootFrame);
        applyInsets();
        renderNavBar();
    }

    private void applyInsets() {
        int topPad = Math.max(dp(14), insetTop + dp(10));
        int bottomPad = Math.max(dp(106), insetBottom + dp(96));
        contentContainer.setPadding(dp(18), topPad, dp(18), bottomPad);
        FrameLayout.LayoutParams navLp = (FrameLayout.LayoutParams) navBar.getLayoutParams();
        navLp.setMargins(dp(36), 0, dp(36), Math.max(dp(14), insetBottom + dp(10)));
        navBar.setLayoutParams(navLp);
    }

    private void renderNavBar() {
        navBar.removeAllViews();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(theme.navFill);
        bg.setCornerRadius(dpf(32));
        bg.setStroke(Math.max(1, dp(1.1f)), theme.glassBorder);
        navBar.setBackground(bg);
        navBar.setPadding(dp(8), dp(6), dp(8), dp(6));

        String[] labels = new String[] {"Home", "Settings"};
        String[] icons = new String[] {"◉", "✦"};

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean selected = (activeTab == i);
            LinearLayout item = row();
            item.setGravity(Gravity.CENTER);
            if (selected) {
                item.setBackground(GlassViews.tintedPill(this, theme.accent, 26, theme.isLight ? 42 : 52, 115));
            }
            item.setPadding(dp(12), dp(8), dp(12), dp(8));

            TextView ic = text(icons[i] + "  ", 15, selected ? theme.accent : theme.textMuted, selected);
            TextView lb = text(labels[i], 13.5f, selected ? theme.textPrimary : theme.textMuted, selected);
            item.addView(ic);
            item.addView(lb);

            item.setOnClickListener(v -> {
                if (activeTab != idx) {
                    activeTab = idx;
                    renderNavBar();
                    renderActiveTab();
                    scrollView.scrollTo(0, 0);
                }
            });

            navBar.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
    }

    private void renderActiveTab() {
        contentContainer.removeAllViews();
        liveRing = null;
        liveStatusPill = null;
        livePauseBtn = null;
        liveMessagePreview = null;

        if (activeTab == 0) buildHomeTab();
        else buildSettingsTab();
    }

    // ==================== TAB 0: HOME ====================

    private void buildHomeTab() {
        long now = System.currentTimeMillis();
        boolean paused = cfg.isPaused(now);

        LinearLayout header = row();
        LinearLayout titleCol = col();
        titleCol.addView(text(greetingText(), 13f, theme.textSecondary, false));
        titleCol.addView(text("HourFlow", 29f, theme.textPrimary, true));
        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        liveStatusPill = text(paused ? "● PAUSED" : "● ACTIVE", 11f,
                paused ? theme.warning : theme.success, true);
        liveStatusPill.setBackground(GlassViews.tintedPill(this,
                paused ? theme.warning : theme.success, 20, 42, 120));
        liveStatusPill.setPadding(dp(12), dp(6), dp(12), dp(6));
        liveStatusPill.setOnClickListener(v -> showPauseSheet());
        header.addView(liveStatusPill);
        contentContainer.addView(header);
        spacer(contentContainer, 16);

        // Hero Glass Card with Countdown Ring
        LinearLayout hero = glassCard(28, true);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(dp(18), dp(22), dp(18), dp(22));

        liveRing = new GlassViews.CountdownRingView(this);
        hero.addView(liveRing, new LinearLayout.LayoutParams(dp(248), dp(248)));
        refreshCountdownUI();

        spacer(hero, 14);

        // What it will say pill
        long nextMs = cfg.nextAlarmMs > now ? cfg.nextAlarmMs : AlarmScheduler.computeNextTriggerMs(cfg, now);
        LinearLayout quoteBox = col();
        quoteBox.setGravity(Gravity.CENTER_HORIZONTAL);
        quoteBox.setBackground(GlassViews.tintedPill(this, theme.accent, 18, theme.isLight ? 24 : 28, 70));
        quoteBox.setPadding(dp(16), dp(10), dp(16), dp(10));
        quoteBox.addView(text("SPOKEN ANNOUNCEMENT", 9.5f, theme.textMuted, true));
        spacer(quoteBox, 3);
        liveMessagePreview = text("\"" + cfg.buildSpeechText(nextMs) + "\"", 13.5f, theme.textPrimary, false);
        liveMessagePreview.setGravity(Gravity.CENTER);
        quoteBox.addView(liveMessagePreview);
        quoteBox.setOnClickListener(v -> {
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(System.currentTimeMillis()), true);
            toast("Playing preview…");
        });
        hero.addView(quoteBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spacer(hero, 16);

        // Action row
        LinearLayout actionRow = row();
        actionRow.setGravity(Gravity.CENTER);

        TextView speakBtn = text("▶ Speak Now", 14f, theme.onAccent, true);
        speakBtn.setGravity(Gravity.CENTER);
        speakBtn.setBackground(GlassViews.accentPill(this, theme, 24));
        speakBtn.setPadding(dp(20), dp(12), dp(20), dp(12));
        speakBtn.setOnClickListener(v -> {
            long cur = System.currentTimeMillis();
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(cur), true);
            toast("Announcing current time…");
        });
        actionRow.addView(speakBtn, marginRight(0, 8));

        livePauseBtn = text(paused ? "▶ Resume" : "⏸ Pause", 13f, theme.textPrimary, true);
        livePauseBtn.setGravity(Gravity.CENTER);
        livePauseBtn.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 24, theme.isLight ? 16 : 26, 55));
        livePauseBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
        livePauseBtn.setOnClickListener(v -> showPauseSheet());
        actionRow.addView(livePauseBtn, marginRight(0, 8));

        TextView testBtn = text("♪ Test", 13f, theme.textPrimary, true);
        testBtn.setGravity(Gravity.CENTER);
        testBtn.setBackground(GlassViews.tintedPill(this, theme.accent, 24, 30, 80));
        testBtn.setPadding(dp(14), dp(12), dp(14), dp(12));
        testBtn.setOnClickListener(v -> {
            long cur = System.currentTimeMillis();
            String msg = cfg.buildSpeechText(cur);
            ReminderReceiver.showReminderNotification(this, cfg, cur, msg, true);
            TtsHelper.playAlert(this, cfg, msg, true);
            toast("Test alert & voice sent");
        });
        actionRow.addView(testBtn);

        hero.addView(actionRow);
        contentContainer.addView(hero);
        spacer(contentContainer, 14);

        // Quick 3-stat summary
        LinearLayout statRow = row();
        statRow.addView(miniStatCard("FREQUENCY", cfg.formattedInterval(),
                cfg.alignToHour ? "clock-aligned" : "rolling", theme.accent), weightLp(1f, 0, 5));
        statRow.addView(miniStatCard("ACTIVE", cfg.formattedShortWindow(),
                activeDaysSummary(), theme.accentSecondary), weightLp(1f, 5, 5));
        statRow.addView(miniStatCard("VOICE", cfg.ttsEnabled ? "On" : "Off",
                cfg.chimeEnabled ? AppConfig.chimeLabel(cfg.chimeSound) : "No chime", theme.success), weightLp(1f, 5, 0));
        contentContainer.addView(statRow);
        spacer(contentContainer, 14);

        // Upcoming Announcements Card
        List<Long> upcoming = AlarmScheduler.computeUpcoming(cfg, now, 4);
        LinearLayout upCard = glassCard(24, false);
        upCard.setPadding(dp(16), dp(15), dp(16), dp(15));
        LinearLayout upHdr = row();
        upHdr.addView(text("Upcoming Announcements", 14.5f, theme.textPrimary, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView editLink = text("Customize ›", 12.5f, theme.accent, true);
        editLink.setOnClickListener(v -> {
            activeTab = 1;
            renderNavBar();
            renderActiveTab();
            scrollView.scrollTo(0, 0);
        });
        upHdr.addView(editLink);
        upCard.addView(upHdr);
        spacer(upCard, 10);

        if (upcoming.isEmpty()) {
            upCard.addView(text("Reminders are turned off. Tap Pause → Resume to activate.", 12.5f, theme.textSecondary, false));
        } else {
            SimpleDateFormat tf = new SimpleDateFormat("h:mm a", Locale.getDefault());
            SimpleDateFormat df = new SimpleDateFormat("EEE", Locale.getDefault());
            String todayKey = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(now));
            LinearLayout chipRow1 = row();
            LinearLayout chipRow2 = row();
            for (int i = 0; i < upcoming.size(); i++) {
                long ms = upcoming.get(i);
                String k = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(ms));
                String label = (todayKey.equals(k) ? "" : df.format(new Date(ms)) + " ") + tf.format(new Date(ms));
                TextView pill = text((i == 0 ? "● " : "") + label, 12.5f,
                        i == 0 ? theme.accent : theme.textPrimary, i == 0);
                pill.setGravity(Gravity.CENTER);
                pill.setBackground(i == 0
                        ? GlassViews.tintedPill(this, theme.accent, 16, 42, 125)
                        : GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 12 : 20, 38));
                pill.setPadding(dp(10), dp(10), dp(10), dp(10));
                if (i < 2) chipRow1.addView(pill, weightLp(1f, i == 0 ? 0 : 4, i == 0 ? 4 : 0));
                else chipRow2.addView(pill, weightLp(1f, i == 2 ? 0 : 4, i == 2 ? 4 : 0));
            }
            upCard.addView(chipRow1);
            if (upcoming.size() > 2) {
                spacer(upCard, 8);
                upCard.addView(chipRow2);
            }
        }
        contentContainer.addView(upCard);
    }

    private void refreshCountdownUI() {
        if (liveRing == null) return;
        long now = System.currentTimeMillis();
        boolean paused = cfg.isPaused(now);

        if (liveStatusPill != null) {
            liveStatusPill.setText(paused ? "● PAUSED" : "● ACTIVE");
            liveStatusPill.setTextColor(paused ? theme.warning : theme.success);
            liveStatusPill.setBackground(GlassViews.tintedPill(this,
                    paused ? theme.warning : theme.success, 20, 42, 120));
        }
        if (livePauseBtn != null) {
            livePauseBtn.setText(paused ? "▶ Resume" : "⏸ Pause");
        }

        if (paused) {
            if (!cfg.remindersEnabled) {
                liveRing.update(theme, 0.12f, "OFF", "REMINDERS OFF", "Tap Resume to enable", true);
            } else {
                long rem = Math.max(0L, cfg.pausedUntilMs - now);
                String until = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(cfg.pausedUntilMs));
                liveRing.update(theme, 0.2f, formatDuration(rem), "PAUSED UNTIL", until, true);
            }
            return;
        }

        long nextMs = cfg.nextAlarmMs;
        if (nextMs <= now) {
            nextMs = AlarmScheduler.computeNextTriggerMs(cfg, now);
            cfg.nextAlarmMs = nextMs;
        }
        long rem = Math.max(0L, nextMs - now);
        long window = Math.max(60_000L, cfg.intervalMinutes * 60_000L);
        float progress = 1f - Math.min(1f, rem / (float) window);
        String nextLabel = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(nextMs));
        liveRing.update(theme, progress, formatDuration(rem), "NEXT REMINDER", "at " + nextLabel, false);

        if (liveMessagePreview != null) {
            liveMessagePreview.setText("\"" + cfg.buildSpeechText(nextMs) + "\"");
        }
    }

    // ==================== TAB 1: SETTINGS ====================

    private void buildSettingsTab() {
        contentContainer.addView(text("Settings", 27f, theme.textPrimary, true));
        spacer(contentContainer, 14);

        // 1. CUSTOM SPOKEN MESSAGE CARD (Primary feature!)
        LinearLayout msgCard = glassCard(24, true);
        msgCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        msgCard.addView(text("What Should I Say?", 16f, theme.textPrimary, true));
        spacer(msgCard, 3);
        msgCard.addView(text("Type your reminder text. Use {time} where you want the time spoken (or it will be added at the start automatically).", 11.5f, theme.textSecondary, false));
        spacer(msgCard, 10);

        final EditText msgInput = new EditText(this);
        msgInput.setText(cfg.ttsTemplate);
        msgInput.setHint("e.g. It is {time}. Drink some water.");
        msgInput.setHintTextColor(theme.textMuted);
        msgInput.setTextColor(theme.textPrimary);
        msgInput.setTextSize(14f);
        msgInput.setMinLines(2);
        msgInput.setGravity(Gravity.TOP | Gravity.START);
        msgInput.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 160 : 24, 52));
        msgInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        msgCard.addView(msgInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spacer(msgCard, 8);

        final long previewMs = cfg.nextAlarmMs > System.currentTimeMillis()
                ? cfg.nextAlarmMs
                : AlarmScheduler.computeNextTriggerMs(cfg, System.currentTimeMillis());
        final TextView livePreview = text("Will say: \"" + cfg.buildSpeechText(previewMs) + "\"",
                12f, theme.accent, true);
        livePreview.setPadding(dp(2), dp(2), dp(2), dp(2));
        msgCard.addView(livePreview);

        msgInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                cfg.ttsTemplate = s.toString();
                cfg.save(MainActivity.this);
                livePreview.setText("Will say: \"" + cfg.buildSpeechText(previewMs) + "\"");
            }
        });
        spacer(msgCard, 10);

        // Token insert chips
        msgCard.addView(text("INSERT TOKEN", 9.5f, theme.textMuted, true));
        spacer(msgCard, 5);
        LinearLayout tokRow = row();
        String[] tokens = new String[] {"{time}", "{hour}", "{day}"};
        for (int i = 0; i < tokens.length; i++) {
            final String tok = tokens[i];
            TextView tc = text("+ " + tok, 12f, theme.accent, true);
            tc.setGravity(Gravity.CENTER);
            tc.setBackground(GlassViews.tintedPill(this, theme.accent, 14, 34, 95));
            tc.setPadding(dp(10), dp(7), dp(10), dp(7));
            tc.setOnClickListener(v -> {
                int pos = Math.max(0, msgInput.getSelectionStart());
                String cur = msgInput.getText().toString();
                String next = cur.substring(0, pos) + (pos > 0 && cur.charAt(pos - 1) != ' ' ? " " : "")
                        + tok + cur.substring(pos);
                msgInput.setText(next);
                msgInput.setSelection(Math.min(next.length(), pos + tok.length() + 1));
            });
            tokRow.addView(tc, weightLp(1f, i == 0 ? 0 : 4, i == tokens.length - 1 ? 0 : 4));
        }
        msgCard.addView(tokRow);
        spacer(msgCard, 10);

        // Quick preset phrases
        msgCard.addView(text("QUICK PRESETS", 9.5f, theme.textMuted, true));
        spacer(msgCard, 5);
        String[] presetLabels = new String[] {"Time only", "Drink water", "Quick stretch", "Stay focused"};
        LinearLayout pRow1 = row();
        LinearLayout pRow2 = row();
        for (int i = 0; i < AppConfig.MESSAGE_PRESETS.length; i++) {
            final String preset = AppConfig.MESSAGE_PRESETS[i];
            TextView pc = text(presetLabels[i], 11.5f, theme.textPrimary, false);
            pc.setGravity(Gravity.CENTER);
            pc.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 14, theme.isLight ? 14 : 20, 38));
            pc.setPadding(dp(10), dp(8), dp(10), dp(8));
            pc.setOnClickListener(v -> {
                msgInput.setText(preset);
                msgInput.setSelection(preset.length());
            });
            if (i < 2) pRow1.addView(pc, weightLp(1f, i == 0 ? 0 : 4, i == 0 ? 4 : 0));
            else pRow2.addView(pc, weightLp(1f, i == 2 ? 0 : 4, i == 2 ? 4 : 0));
        }
        msgCard.addView(pRow1);
        spacer(msgCard, 6);
        msgCard.addView(pRow2);
        spacer(msgCard, 12);

        TextView hearBtn = text("▶ Hear Preview", 13.5f, theme.onAccent, true);
        hearBtn.setGravity(Gravity.CENTER);
        hearBtn.setBackground(GlassViews.accentPill(this, theme, 20));
        hearBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
        hearBtn.setOnClickListener(v -> {
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(System.currentTimeMillis()), true);
            toast("Speaking preview…");
        });
        msgCard.addView(hearBtn);
        spacer(msgCard, 12);

        // Voice speed & pitch
        msgCard.addView(text("Voice Speed", 12f, theme.textSecondary, true));
        spacer(msgCard, 6);
        float[] speeds = new float[] {0.8f, 0.96f, 1.12f, 1.28f};
        String[] speedLabels = new String[] {"0.8×", "Normal", "1.1×", "1.3×"};
        LinearLayout spRow = row();
        for (int i = 0; i < speeds.length; i++) {
            final float r = speeds[i];
            boolean sel = Math.abs(cfg.ttsRate - r) < 0.05f;
            TextView pill = text(speedLabels[i], 12f, sel ? theme.onAccent : theme.textPrimary, true);
            pill.setGravity(Gravity.CENTER);
            pill.setBackground(sel ? GlassViews.accentPill(this, theme, 16)
                    : GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 14 : 22, 42));
            pill.setPadding(dp(6), dp(8), dp(6), dp(8));
            pill.setOnClickListener(v -> {
                cfg.ttsRate = r;
                cfg.save(this);
                renderActiveTab();
            });
            spRow.addView(pill, weightLp(1f, i == 0 ? 0 : 3, i == speeds.length - 1 ? 0 : 3));
        }
        msgCard.addView(spRow);
        spacer(msgCard, 10);

        msgCard.addView(text("Voice Pitch", 12f, theme.textSecondary, true));
        spacer(msgCard, 6);
        float[] pitches = new float[] {0.86f, 1.0f, 1.16f};
        String[] pitchLabels = new String[] {"Deep", "Natural", "Bright"};
        LinearLayout ptRow = row();
        for (int i = 0; i < pitches.length; i++) {
            final float pt = pitches[i];
            boolean sel = Math.abs(cfg.ttsPitch - pt) < 0.05f;
            TextView pill = text(pitchLabels[i], 12f, sel ? theme.onAccent : theme.textPrimary, true);
            pill.setGravity(Gravity.CENTER);
            pill.setBackground(sel ? GlassViews.accentPill(this, theme, 16)
                    : GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 14 : 22, 42));
            pill.setPadding(dp(6), dp(8), dp(6), dp(8));
            pill.setOnClickListener(v -> {
                cfg.ttsPitch = pt;
                cfg.save(this);
                renderActiveTab();
            });
            ptRow.addView(pill, weightLp(1f, i == 0 ? 0 : 4, i == pitches.length - 1 ? 0 : 4));
        }
        msgCard.addView(ptRow);

        contentContainer.addView(msgCard);
        spacer(contentContainer, 14);

        // 2. FREQUENCY & SCHEDULE CARD
        LinearLayout schedCard = glassCard(24, true);
        schedCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        schedCard.addView(text("Frequency & Active Hours", 15.5f, theme.textPrimary, true));
        spacer(schedCard, 12);

        schedCard.addView(text("Remind Me Every", 12f, theme.textSecondary, true));
        spacer(schedCard, 6);
        int[] intervals = new int[] {15, 30, 45, 60, 90, 120};
        LinearLayout ivRow = row();
        for (int i = 0; i < intervals.length; i++) {
            final int mins = intervals[i];
            boolean sel = (cfg.intervalMinutes == mins);
            TextView pill = text(mins >= 60 ? (mins % 60 == 0 ? (mins / 60) + "h" : "1.5h") : mins + "m",
                    12f, sel ? theme.onAccent : theme.textPrimary, true);
            pill.setGravity(Gravity.CENTER);
            pill.setBackground(sel ? GlassViews.accentPill(this, theme, 16)
                    : GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 14 : 22, 42));
            pill.setPadding(dp(4), dp(8), dp(4), dp(8));
            pill.setOnClickListener(v -> {
                cfg.intervalMinutes = mins;
                cfg.save(this);
                AlarmScheduler.scheduleNext(this);
                renderActiveTab();
            });
            ivRow.addView(pill, weightLp(1f, i == 0 ? 0 : 3, i == intervals.length - 1 ? 0 : 3));
        }
        schedCard.addView(ivRow);
        spacer(schedCard, 8);

        TextView customIv = text("⚙ Custom frequency (currently every " + cfg.formattedInterval() + ")", 12f, theme.accent, true);
        customIv.setGravity(Gravity.CENTER);
        customIv.setBackground(GlassViews.tintedPill(this, theme.accent, 14, 28, 80));
        customIv.setPadding(dp(10), dp(9), dp(10), dp(9));
        customIv.setOnClickListener(v -> showCustomIntervalDialog());
        schedCard.addView(customIv);
        spacer(schedCard, 12);

        schedCard.addView(toggleRow("Align to clock hour", "e.g. 9:00, 10:00, 11:00", cfg.alignToHour, val -> {
            cfg.alignToHour = val;
            cfg.save(this);
            AlarmScheduler.scheduleNext(this);
            renderActiveTab();
        }));
        spacer(schedCard, 10);

        LinearLayout timeRow = row();
        timeRow.addView(timePickerTile("START TIME", cfg.formattedStart(), () ->
                new TimePickerDialog(this, (view, h, m) -> {
                    cfg.startHour = h;
                    cfg.startMinute = m;
                    cfg.save(this);
                    AlarmScheduler.scheduleNext(this);
                    renderActiveTab();
                }, cfg.startHour, cfg.startMinute, false).show()), weightLp(1f, 0, 5));
        timeRow.addView(timePickerTile("QUIET HOURS START", cfg.formattedEnd(), () ->
                new TimePickerDialog(this, (view, h, m) -> {
                    cfg.endHour = h;
                    cfg.endMinute = m;
                    cfg.save(this);
                    AlarmScheduler.scheduleNext(this);
                    renderActiveTab();
                }, cfg.endHour, cfg.endMinute, false).show()), weightLp(1f, 5, 0));
        schedCard.addView(timeRow);
        spacer(schedCard, 12);

        schedCard.addView(text("Active Days", 12f, theme.textSecondary, true));
        spacer(schedCard, 6);
        String[] dayLetters = new String[] {"M", "T", "W", "T", "F", "S", "S"};
        LinearLayout dayRow = row();
        for (int b = 0; b < 7; b++) {
            final int bit = b;
            boolean active = (cfg.activeDaysMask & (1 << b)) != 0;
            TextView dBtn = text(dayLetters[b], 12.5f, active ? theme.onAccent : theme.textSecondary, true);
            dBtn.setGravity(Gravity.CENTER);
            dBtn.setBackground(active ? GlassViews.accentPill(this, theme, 18)
                    : GlassViews.tintedPill(this, theme.textPrimary, 18, theme.isLight ? 14 : 20, 42));
            dBtn.setPadding(0, dp(9), 0, dp(9));
            dBtn.setOnClickListener(v -> {
                cfg.toggleDayBit(bit);
                cfg.save(this);
                AlarmScheduler.scheduleNext(this);
                renderActiveTab();
            });
            dayRow.addView(dBtn, weightLp(1f, b == 0 ? 0 : 3, b == 6 ? 0 : 3));
        }
        schedCard.addView(dayRow);
        spacer(schedCard, 12);

        schedCard.addView(text("Snooze Duration", 12f, theme.textSecondary, true));
        spacer(schedCard, 6);
        int[] snoozes = new int[] {5, 10, 15, 20};
        LinearLayout snRow = row();
        for (int i = 0; i < snoozes.length; i++) {
            final int sm = snoozes[i];
            boolean sel = cfg.snoozeMinutes == sm;
            TextView sp = text(sm + " min", 12f, sel ? theme.onAccent : theme.textPrimary, true);
            sp.setGravity(Gravity.CENTER);
            sp.setBackground(sel ? GlassViews.accentPill(this, theme, 16)
                    : GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 14 : 22, 42));
            sp.setPadding(dp(6), dp(8), dp(6), dp(8));
            sp.setOnClickListener(v -> {
                cfg.snoozeMinutes = sm;
                cfg.save(this);
                renderActiveTab();
            });
            snRow.addView(sp, weightLp(1f, i == 0 ? 0 : 4, i == snoozes.length - 1 ? 0 : 4));
        }
        schedCard.addView(snRow);
        contentContainer.addView(schedCard);
        spacer(contentContainer, 14);

        // 3. SOUND, CHIME & SILENT MODE CARD
        LinearLayout alertCard = glassCard(24, true);
        alertCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        alertCard.addView(text("Sound, Chime & Silent Mode", 15.5f, theme.textPrimary, true));
        spacer(alertCard, 10);

        alertCard.addView(toggleRow("Spoken Voice (TTS)", "Reads your message aloud with the time", cfg.ttsEnabled, val -> {
            cfg.ttsEnabled = val;
            cfg.save(this);
            renderActiveTab();
        }));
        spacer(alertCard, 10);

        alertCard.addView(toggleRow("Gentle Chime", "Plays a tone right before speaking", cfg.chimeEnabled, val -> {
            cfg.chimeEnabled = val;
            cfg.save(this);
            renderActiveTab();
        }));
        spacer(alertCard, 8);

        LinearLayout chGrid1 = row();
        LinearLayout chGrid2 = row();
        for (int i = 0; i < AppConfig.CHIME_IDS.length; i++) {
            final String sid = AppConfig.CHIME_IDS[i];
            boolean sel = sid.equals(cfg.chimeSound);
            TextView chBtn = text((sel ? "♪ " : "") + AppConfig.CHIME_LABELS[i], 12f,
                    sel ? theme.textPrimary : theme.textSecondary, sel);
            chBtn.setGravity(Gravity.CENTER);
            chBtn.setBackground(sel
                    ? GlassViews.tintedPill(this, theme.accent, 16, 62, 165)
                    : GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 14 : 20, 40));
            chBtn.setPadding(dp(10), dp(10), dp(10), dp(10));
            chBtn.setOnClickListener(v -> {
                cfg.chimeSound = sid;
                cfg.chimeEnabled = true;
                cfg.save(this);
                TtsHelper.previewChime(this, sid);
                renderActiveTab();
            });
            if (i < 2) chGrid1.addView(chBtn, weightLp(1f, i == 0 ? 0 : 4, i == 0 ? 4 : 0));
            else chGrid2.addView(chBtn, weightLp(1f, i == 2 ? 0 : 4, i == 2 ? 4 : 0));
        }
        alertCard.addView(chGrid1);
        spacer(alertCard, 6);
        alertCard.addView(chGrid2);
        spacer(alertCard, 10);

        alertCard.addView(toggleRow("Vibration", "Gentle double-pulse feedback", cfg.vibrateEnabled, val -> {
            cfg.vibrateEnabled = val;
            cfg.save(this);
            if (val) TtsHelper.vibrate(this);
            renderActiveTab();
        }));
        spacer(alertCard, 12);

        alertCard.addView(text("Silent / Do Not Disturb Mode", 12f, theme.textSecondary, true));
        spacer(alertCard, 6);
        String[] policies = new String[] {
                AppConfig.POLICY_ADAPTIVE,
                AppConfig.POLICY_RESPECT_DND,
                AppConfig.POLICY_ALWAYS
        };
        for (String pol : policies) {
            boolean sel = pol.equals(cfg.silentPolicy);
            LinearLayout pRow = row();
            pRow.setGravity(Gravity.CENTER_VERTICAL);
            pRow.setBackground(sel
                    ? GlassViews.tintedPill(this, theme.accent, 16, 42, 130)
                    : GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 10 : 16, 32));
            pRow.setPadding(dp(12), dp(10), dp(12), dp(10));
            pRow.addView(text(sel ? "◉" : "○", 15f, sel ? theme.accent : theme.textMuted, true), marginRight(0, 10));
            LinearLayout pCol = col();
            pCol.addView(text(AppConfig.policyLabel(pol), 13f, theme.textPrimary, true));
            pCol.addView(text(AppConfig.policyDesc(pol), 11f, theme.textSecondary, false));
            pRow.addView(pCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            pRow.setOnClickListener(v -> {
                cfg.silentPolicy = pol;
                cfg.save(this);
                renderActiveTab();
            });
            alertCard.addView(pRow);
            spacer(alertCard, 6);
        }
        contentContainer.addView(alertCard);
        spacer(contentContainer, 14);

        // 4. GLASSMORPHISM THEMES
        LinearLayout themeCard = glassCard(24, true);
        themeCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        themeCard.addView(text("Glassmorphism Themes", 15.5f, theme.textPrimary, true));
        spacer(themeCard, 3);
        themeCard.addView(text("Switch themes live anytime.", 12f, theme.textSecondary, false));
        spacer(themeCard, 12);

        for (int i = 0; i < ThemePalette.ALL.length; i += 2) {
            LinearLayout gridRow = row();
            for (int j = 0; j < 2 && (i + j) < ThemePalette.ALL.length; j++) {
                final ThemePalette p = ThemePalette.ALL[i + j];
                boolean selected = p.id.equals(theme.id);
                LinearLayout cell = col();
                cell.addView(new GlassViews.ThemeCardPreviewView(this, p, selected),
                        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(68)));
                spacer(cell, 5);
                cell.addView(text((selected ? "✓ " : "") + p.name, 12.5f, selected ? theme.accent : theme.textPrimary, true));
                cell.addView(text(p.tagline, 10.5f, theme.textMuted, false));
                cell.setOnClickListener(v -> {
                    cfg.themeId = p.id;
                    cfg.save(this);
                    theme = p;
                    applySystemBarAppearance();
                    auroraBg.setTheme(theme);
                    renderNavBar();
                    renderActiveTab();
                    toast("Theme: " + p.name);
                });
                gridRow.addView(cell, weightLp(1f, j == 0 ? 0 : 6, j == 0 ? 6 : 0));
            }
            themeCard.addView(gridRow);
            spacer(themeCard, 12);
        }
        contentContainer.addView(themeCard);
        spacer(contentContainer, 14);

        // 5. WIDGET & PERMISSIONS
        LinearLayout sysCard = glassCard(24, true);
        sysCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        sysCard.addView(text("Widget & Permissions", 15.5f, theme.textPrimary, true));
        spacer(sysCard, 10);

        LinearLayout wRow = row();
        wRow.addView(actionChip("Pin Home Widget", theme.accent, this::pinHomeWidget), weightLp(1f, 0, 5));
        wRow.addView(actionChip("Test Full Alert", theme.accentSecondary, () -> {
            long cur = System.currentTimeMillis();
            String msg = cfg.buildSpeechText(cur);
            ReminderReceiver.showReminderNotification(this, cfg, cur, msg, true);
            TtsHelper.playAlert(this, cfg, msg, true);
            toast("Playing preview alert");
        }), weightLp(1f, 5, 0));
        sysCard.addView(wRow);
        spacer(sysCard, 12);

        sysCard.addView(permRow("Notifications", areNotificationsEnabled(), this::openAppNotifSettings));
        spacer(sysCard, 6);
        sysCard.addView(permRow("Exact Reminders", AlarmScheduler.canScheduleExact(this), this::openExactAlarmSettings));

        contentContainer.addView(sysCard);
        spacer(contentContainer, 12);

        TextView foot = text("HourFlow v2.0.0 • Spoken Time Reminders", 11f, theme.textMuted, false);
        foot.setGravity(Gravity.CENTER);
        contentContainer.addView(foot);
    }

    // ==================== DIALOGS ====================

    private void showCustomIntervalDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(cfg.intervalMinutes));
        input.setPadding(dp(18), dp(14), dp(18), dp(14));
        new AlertDialog.Builder(this)
                .setTitle("Custom Frequency (Minutes)")
                .setMessage("Enter any interval from 5 to 720 minutes.")
                .setView(input)
                .setPositiveButton("Set", (d, w) -> {
                    try {
                        int val = Integer.parseInt(input.getText().toString().trim());
                        val = Math.max(5, Math.min(720, val));
                        cfg.intervalMinutes = val;
                        cfg.save(this);
                        AlarmScheduler.scheduleNext(this);
                        renderActiveTab();
                        toast("Repeating every " + cfg.formattedInterval());
                    } catch (NumberFormatException ignored) {
                        toast("Please enter a valid number");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPauseSheet() {
        long now = System.currentTimeMillis();
        boolean paused = cfg.isPaused(now);
        String[] options = paused
                ? new String[] {"Resume Reminders Now", "Pause 1 More Hour", "Pause Until Tomorrow"}
                : new String[] {"Pause for 1 Hour", "Pause for 2 Hours", "Pause Rest of Today", "Turn Off Reminders"};

        new AlertDialog.Builder(this)
                .setTitle(paused ? "Reminders Are Paused" : "Pause HourFlow")
                .setItems(options, (dialog, which) -> {
                    long cur = System.currentTimeMillis();
                    if (paused) {
                        if (which == 0) { cfg.remindersEnabled = true; cfg.pausedUntilMs = 0L; }
                        else if (which == 1) { cfg.remindersEnabled = true; cfg.pausedUntilMs = cur + 3600_000L; }
                        else { cfg.remindersEnabled = true; cfg.pausedUntilMs = endOfTodayMs(); }
                    } else {
                        if (which == 0) { cfg.remindersEnabled = true; cfg.pausedUntilMs = cur + 3600_000L; }
                        else if (which == 1) { cfg.remindersEnabled = true; cfg.pausedUntilMs = cur + 2 * 3600_000L; }
                        else if (which == 2) { cfg.remindersEnabled = true; cfg.pausedUntilMs = endOfTodayMs(); }
                        else { cfg.remindersEnabled = false; cfg.pausedUntilMs = 0L; }
                    }
                    cfg.save(this);
                    AlarmScheduler.scheduleNext(this);
                    renderActiveTab();
                })
                .show();
    }

    private void pinHomeWidget() {
        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        ComponentName cn = new ComponentName(this, HourFlowWidgetProvider.class);
        if (Build.VERSION.SDK_INT >= 26 && mgr.isRequestPinAppWidgetSupported()) {
            mgr.requestPinAppWidget(cn, null, null);
        } else {
            toast("Long-press your home screen → Widgets → HourFlow");
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERM);
        }
    }

    private boolean areNotificationsEnabled() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        return nm != null && nm.areNotificationsEnabled();
    }

    private void openAppNotifSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        } catch (Throwable ignored) {}
    }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Throwable e) {
                toast("Exact alarms enabled by system");
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (activeTab == 1) renderActiveTab();
    }

    // ==================== UI HELPERS ====================

    private LinearLayout miniStatCard(String label, String value, String sub, int accentColor) {
        LinearLayout c = glassCard(20, false);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        c.addView(text(label, 9.5f, theme.textMuted, true));
        spacer(c, 3);
        c.addView(text(value, 17.5f, accentColor, true));
        c.addView(text(sub, 10.5f, theme.textSecondary, false));
        return c;
    }

    private LinearLayout timePickerTile(String label, String value, Runnable onClick) {
        LinearLayout box = col();
        box.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 14 : 20, 40));
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.addView(text(label, 9.5f, theme.textMuted, true));
        spacer(box, 2);
        box.addView(text(value, 14f, theme.textPrimary, true));
        box.setOnClickListener(v -> onClick.run());
        return box;
    }

    private View toggleRow(String title, String subtitle, final boolean checked, final BoolCallback onChange) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout col = col();
        col.addView(text(title, 13.5f, theme.textPrimary, true));
        col.addView(text(subtitle, 11f, theme.textSecondary, false));
        r.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView pill = text(checked ? "ON" : "OFF", 11f, checked ? theme.onAccent : theme.textSecondary, true);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(checked ? GlassViews.accentPill(this, theme, 16)
                : GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 14 : 22, 46));
        pill.setPadding(dp(14), dp(6), dp(14), dp(6));
        r.addView(pill);
        r.setOnClickListener(v -> onChange.onChanged(!checked));
        return r;
    }

    private View permRow(String label, boolean granted, Runnable onFix) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 14, theme.isLight ? 10 : 16, 30));
        r.setPadding(dp(12), dp(10), dp(12), dp(10));
        r.addView(text(label, 13f, theme.textPrimary, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(text(granted ? "● Ready" : "Fix ›", 12f, granted ? theme.success : theme.warning, true));
        if (!granted) r.setOnClickListener(v -> onFix.run());
        return r;
    }

    private TextView actionChip(String label, int color, Runnable onClick) {
        TextView tv = text(label, 12.5f, theme.textPrimary, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(GlassViews.tintedPill(this, color, 18, 52, 145));
        tv.setPadding(dp(10), dp(11), dp(10), dp(11));
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private LinearLayout glassCard(float radiusDp, boolean strong) {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setBackground(GlassViews.glassCard(this, theme, radiusDp, strong));
        return ll;
    }

    private LinearLayout row() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.HORIZONTAL);
        return ll;
    }

    private LinearLayout col() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        return ll;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return tv;
    }

    private void spacer(ViewGroup parent, float hDp) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(hDp)));
    }

    private LinearLayout.LayoutParams weightLp(float w, float leftDp, float rightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.leftMargin = dp(leftDp);
        lp.rightMargin = dp(rightDp);
        return lp;
    }

    private LinearLayout.LayoutParams marginRight(float leftDp, float rightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(leftDp);
        lp.rightMargin = dp(rightDp);
        return lp;
    }

    private String activeDaysSummary() {
        int m = cfg.activeDaysMask;
        if (m == 0x7F) return "Every day";
        if (m == 0x1F) return "Weekdays";
        if (m == 0x60) return "Weekends";
        int cnt = Integer.bitCount(m);
        return cnt + " days/wk";
    }

    private int dp(float v) { return GlassViews.dp(this, v); }
    private float dpf(float v) { return GlassViews.dpf(this, v); }
    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }

    private static String formatDuration(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long h = totalSec / 3600L;
        long m = (totalSec % 3600L) / 60L;
        long s = totalSec % 60L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private static String greetingText() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (h < 12) return "Good morning";
        if (h < 17) return "Good afternoon";
        return "Good evening";
    }

    private static long endOfTodayMs() {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, 1);
        c.set(Calendar.HOUR_OF_DAY, 8);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        return c.getTimeInMillis();
    }

    private interface BoolCallback {
        void onChanged(boolean value);
    }
}
