package com.hourflow.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.appwidget.AppWidgetManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public class MainActivity extends Activity {
    public static final String ACTION_OPEN_CHECKIN = "com.hourflow.app.OPEN_CHECKIN";
    private static final int REQ_NOTIF_PERM = 501;
    private static final int REQ_AUDIO_PERM = 502;

    private AppConfig cfg;
    private ThemePalette theme;

    private FrameLayout rootFrame;
    private GlassViews.AuroraBackgroundView auroraBg;
    private LinearLayout contentContainer;
    private ScrollView scrollView;
    private LinearLayout navBar;

    private int activeTab = 0; // 0=Flow, 1=Timeline, 2=Insights, 3=Studio
    private int insetTop = 0;
    private int insetBottom = 0;

    // Live Home ring view reference
    private GlassViews.CountdownRingView liveRing;
    private TextView liveStatusPill;
    private TextView livePauseBtn;

    // Timeline filter state
    private Calendar timelineDay = Calendar.getInstance();
    private String timelineCategoryFilter = "All";

    // Speech recognition inside active modal
    private SpeechRecognizer speechRecognizer;
    private Runnable pendingVoiceStart;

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
            handleLaunchIntent(getIntent());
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
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent != null && ACTION_OPEN_CHECKIN.equals(intent.getAction())) {
            intent.setAction(Intent.ACTION_MAIN);
            handler.postDelayed(() -> showCheckInDialog(null, System.currentTimeMillis()), 250L);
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
        stopSpeechRecognizer();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopSpeechRecognizer();
        super.onDestroy();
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
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
        navLp.gravity = Gravity.BOTTOM;
        navLp.setMargins(dp(18), 0, dp(18), dp(16));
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
        int bottomPad = Math.max(dp(106), insetBottom + dp(98));
        contentContainer.setPadding(dp(18), topPad, dp(18), bottomPad);
        FrameLayout.LayoutParams navLp = (FrameLayout.LayoutParams) navBar.getLayoutParams();
        navLp.setMargins(dp(18), 0, dp(18), Math.max(dp(14), insetBottom + dp(10)));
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

        String[] labels = new String[] {"Flow", "Timeline", "Insights", "Studio"};
        String[] icons = new String[] {"◉", "☰", "◔", "✦"};

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean selected = (activeTab == i);
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            if (selected) {
                item.setBackground(GlassViews.tintedPill(this, theme.accent, 24, theme.isLight ? 42 : 52, 110));
            }
            item.setPadding(dp(6), dp(5), dp(6), dp(5));

            TextView ic = text(icons[i], 16, selected ? theme.accent : theme.textMuted, selected);
            ic.setGravity(Gravity.CENTER);
            item.addView(ic);

            TextView lb = text(labels[i], 10.5f, selected ? theme.textPrimary : theme.textMuted, selected);
            lb.setGravity(Gravity.CENTER);
            item.addView(lb);

            item.setOnClickListener(v -> {
                if (activeTab != idx) {
                    activeTab = idx;
                    renderNavBar();
                    renderActiveTab();
                    scrollView.scrollTo(0, 0);
                }
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            navBar.addView(item, lp);
        }
    }

    private void renderActiveTab() {
        contentContainer.removeAllViews();
        liveRing = null;
        liveStatusPill = null;
        livePauseBtn = null;

        switch (activeTab) {
            case 0: buildFlowTab(); break;
            case 1: buildTimelineTab(); break;
            case 2: buildInsightsTab(); break;
            case 3: buildStudioTab(); break;
        }
    }

    // ==================== TAB 0: FLOW (HOME) ====================

    private void buildFlowTab() {
        long now = System.currentTimeMillis();
        boolean paused = cfg.isPaused(now);

        // Header
        LinearLayout header = row();
        LinearLayout titleCol = col();
        titleCol.addView(text(greetingText(), 13f, theme.textSecondary, false));
        titleCol.addView(text("HourFlow", 28f, theme.textPrimary, true));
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

        // Hero Glass Card with animated glowing Countdown Ring
        LinearLayout hero = glassCard(28, true);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(dp(18), dp(20), dp(18), dp(20));

        liveRing = new GlassViews.CountdownRingView(this);
        hero.addView(liveRing, new LinearLayout.LayoutParams(dp(236), dp(236)));
        refreshCountdownUI();

        spacer(hero, 16);

        // Primary CTA + Pause + Test row
        LinearLayout actionRow = row();
        actionRow.setGravity(Gravity.CENTER);

        TextView checkInBtn = text("+ Check In", 14f, theme.onAccent, true);
        checkInBtn.setGravity(Gravity.CENTER);
        checkInBtn.setBackground(GlassViews.accentPill(this, theme, 24));
        checkInBtn.setPadding(dp(22), dp(12), dp(22), dp(12));
        checkInBtn.setOnClickListener(v -> showCheckInDialog(null, System.currentTimeMillis()));
        actionRow.addView(checkInBtn, marginRight(0, 8));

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
            ReminderReceiver.showReminderNotification(this, cfg, System.currentTimeMillis(), true);
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(System.currentTimeMillis()), true);
            toast("Test chime & notification sent");
        });
        actionRow.addView(testBtn);

        hero.addView(actionRow);
        contentContainer.addView(hero);
        spacer(contentContainer, 14);

        // Quick 3-stat row
        List<CheckInEntry> all = DataStore.loadAll(this);
        int todayCount = DataStore.countToday(this);
        int streak = DataStore.computeStreak(all);

        LinearLayout statRow = row();
        statRow.addView(miniStatCard("TODAY", String.valueOf(todayCount), "check-ins", theme.accent), weightLp(1f, 0, 5));
        statRow.addView(miniStatCard("STREAK", streak + "d", "active days", theme.success), weightLp(1f, 5, 5));
        statRow.addView(miniStatCard("EVERY", cfg.intervalMinutes + "m", cfg.alignToHour ? "aligned" : "rolling", theme.accentSecondary), weightLp(1f, 5, 0));
        contentContainer.addView(statRow);
        spacer(contentContainer, 14);

        // Schedule summary pill card
        LinearLayout schedCard = glassCard(20, false);
        schedCard.setOrientation(LinearLayout.HORIZONTAL);
        schedCard.setGravity(Gravity.CENTER_VERTICAL);
        schedCard.setPadding(dp(16), dp(13), dp(16), dp(13));
        LinearLayout schedText = col();
        schedText.addView(text("Active " + cfg.formattedStart() + " – " + cfg.formattedEnd(), 13.5f, theme.textPrimary, true));
        schedText.addView(text(AppConfig.chimeLabel(cfg.chimeSound)
                + (cfg.ttsEnabled ? " • Voice TTS on" : " • Voice off")
                + " • " + AppConfig.policyLabel(cfg.silentPolicy), 11.5f, theme.textSecondary, false));
        schedCard.addView(schedText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView editLbl = text("Edit ›", 12.5f, theme.accent, true);
        schedCard.addView(editLbl);
        schedCard.setOnClickListener(v -> {
            activeTab = 3;
            renderNavBar();
            renderActiveTab();
            scrollView.scrollTo(0, 0);
        });
        contentContainer.addView(schedCard);
        spacer(contentContainer, 18);

        // Recent check-ins section
        LinearLayout recHdr = row();
        recHdr.addView(text("Recent Check-Ins", 16f, theme.textPrimary, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView viewAll = text("Timeline ›", 12.5f, theme.accent, true);
        viewAll.setOnClickListener(v -> {
            activeTab = 1;
            renderNavBar();
            renderActiveTab();
            scrollView.scrollTo(0, 0);
        });
        recHdr.addView(viewAll);
        contentContainer.addView(recHdr);
        spacer(contentContainer, 10);

        if (all.isEmpty()) {
            LinearLayout empty = glassCard(22, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(26), dp(20), dp(26));
            empty.addView(text("✨", 28f, theme.textPrimary, false));
            spacer(empty, 6);
            empty.addView(text("Your day starts here", 15f, theme.textPrimary, true));
            spacer(empty, 4);
            TextView sub = text("Tap \"+ Check In\" above or reply directly from any hourly notification to log your focus.", 12.5f, theme.textSecondary, false);
            sub.setGravity(Gravity.CENTER);
            empty.addView(sub);
            empty.setOnClickListener(v -> showCheckInDialog(null, System.currentTimeMillis()));
            contentContainer.addView(empty);
        } else {
            int limit = Math.min(5, all.size());
            for (int i = 0; i < limit; i++) {
                contentContainer.addView(entryCard(all.get(i), true));
                spacer(contentContainer, 9);
            }
        }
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
                String t = formatDuration(rem);
                String until = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(cfg.pausedUntilMs));
                liveRing.update(theme, 0.2f, t, "PAUSED UNTIL", until, true);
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
        liveRing.update(theme, progress, formatDuration(rem), "NEXT CHECK-IN", "at " + nextLabel, false);
    }

    // ==================== TAB 1: TIMELINE ====================

    private void buildTimelineTab() {
        contentContainer.addView(text("Daily Timeline", 26f, theme.textPrimary, true));
        spacer(contentContainer, 12);

        // Date selector glass bar
        LinearLayout dateBar = glassCard(20, true);
        dateBar.setOrientation(LinearLayout.HORIZONTAL);
        dateBar.setGravity(Gravity.CENTER_VERTICAL);
        dateBar.setPadding(dp(10), dp(8), dp(10), dp(8));

        TextView prevBtn = iconCircleBtn("‹", 36);
        prevBtn.setOnClickListener(v -> {
            timelineDay.add(Calendar.DAY_OF_YEAR, -1);
            renderActiveTab();
        });
        dateBar.addView(prevBtn);

        String dateLabel = new SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(timelineDay.getTime());
        boolean isToday = DataStore.dayKey(timelineDay.getTimeInMillis()).equals(DataStore.dayKey(System.currentTimeMillis()));
        LinearLayout midCol = col();
        midCol.setGravity(Gravity.CENTER);
        midCol.addView(text(isToday ? "Today" : dateLabel, 15.5f, theme.textPrimary, true));
        if (isToday) midCol.addView(text(dateLabel, 11.5f, theme.textSecondary, false));
        midCol.setOnClickListener(v -> {
            timelineDay = Calendar.getInstance();
            renderActiveTab();
        });
        dateBar.addView(midCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView nextBtn = iconCircleBtn("›", 36);
        nextBtn.setOnClickListener(v -> {
            timelineDay.add(Calendar.DAY_OF_YEAR, 1);
            renderActiveTab();
        });
        dateBar.addView(nextBtn);
        contentContainer.addView(dateBar);
        spacer(contentContainer, 12);

        // Category filter chips
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = row();
        String[] allCats = new String[CheckInEntry.CATEGORIES.length + 1];
        allCats[0] = "All";
        System.arraycopy(CheckInEntry.CATEGORIES, 0, allCats, 1, CheckInEntry.CATEGORIES.length);
        for (String cat : allCats) {
            boolean sel = cat.equals(timelineCategoryFilter);
            int cColor = "All".equals(cat) ? theme.accent : ThemePalette.categoryColor(cat);
            TextView chip = text(("All".equals(cat) ? "All" : ThemePalette.categoryEmoji(cat) + " " + cat),
                    12f, sel ? theme.textPrimary : theme.textSecondary, sel);
            chip.setBackground(sel
                    ? GlassViews.tintedPill(this, cColor, 20, 62, 160)
                    : GlassViews.tintedPill(this, theme.textPrimary, 20, theme.isLight ? 14 : 20, 40));
            chip.setPadding(dp(14), dp(7), dp(14), dp(7));
            chip.setOnClickListener(v -> {
                timelineCategoryFilter = cat;
                renderActiveTab();
            });
            chips.addView(chip, marginRight(0, 8));
        }
        hsv.addView(chips);
        contentContainer.addView(hsv);
        spacer(contentContainer, 14);

        List<CheckInEntry> dayEntries = DataStore.forDate(this, timelineDay);
        Map<Integer, List<CheckInEntry>> byHour = new HashMap<>();
        TreeSet<Integer> hours = new TreeSet<>();
        for (int h = cfg.startHour; h <= cfg.endHour; h++) hours.add(h);
        for (CheckInEntry e : dayEntries) {
            if (!"All".equals(timelineCategoryFilter) && !timelineCategoryFilter.equals(e.category)) continue;
            int hr = e.hourOfDay();
            hours.add(hr);
            byHour.computeIfAbsent(hr, k -> new ArrayList<>()).add(e);
        }

        if (!"All".equals(timelineCategoryFilter) && byHour.isEmpty()) {
            LinearLayout empty = glassCard(20, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(24), dp(20), dp(24));
            empty.addView(text("No \"" + timelineCategoryFilter + "\" entries on this day", 13.5f, theme.textSecondary, false));
            contentContainer.addView(empty);
            return;
        }

        for (int hr : hours) {
            List<CheckInEntry> slotEntries = byHour.get(hr);
            if (!"All".equals(timelineCategoryFilter) && (slotEntries == null || slotEntries.isEmpty())) continue;

            LinearLayout slotRow = row();
            slotRow.setGravity(Gravity.TOP);

            // Hour rail
            TextView hourLbl = text(AppConfig.formatHourMinute(hr, 0).replace(":00 ", " "), 11.5f, theme.textMuted, true);
            hourLbl.setGravity(Gravity.END);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(dp(50), ViewGroup.LayoutParams.WRAP_CONTENT);
            hLp.topMargin = dp(12);
            hLp.rightMargin = dp(10);
            slotRow.addView(hourLbl, hLp);

            LinearLayout rightCol = col();
            if (slotEntries == null || slotEntries.isEmpty()) {
                LinearLayout emptySlot = glassCard(16, false);
                emptySlot.setOrientation(LinearLayout.HORIZONTAL);
                emptySlot.setGravity(Gravity.CENTER_VERTICAL);
                emptySlot.setPadding(dp(14), dp(11), dp(14), dp(11));
                emptySlot.addView(text("+ Tap to log this hour", 12f, theme.textMuted, false),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                final int targetHr = hr;
                emptySlot.setOnClickListener(v -> {
                    Calendar c = (Calendar) timelineDay.clone();
                    c.set(Calendar.HOUR_OF_DAY, targetHr);
                    c.set(Calendar.MINUTE, 0);
                    c.set(Calendar.SECOND, 0);
                    showCheckInDialog(null, c.getTimeInMillis());
                });
                rightCol.addView(emptySlot);
            } else {
                for (int i = 0; i < slotEntries.size(); i++) {
                    rightCol.addView(entryCard(slotEntries.get(i), false));
                    if (i < slotEntries.size() - 1) spacer(rightCol, 6);
                }
            }
            slotRow.addView(rightCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            contentContainer.addView(slotRow);
            spacer(contentContainer, 8);
        }
    }

    // ==================== TAB 2: INSIGHTS & EXPORT ====================

    private void buildInsightsTab() {
        List<CheckInEntry> all = DataStore.loadAll(this);
        long sevenDaysAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000L;
        List<CheckInEntry> week = new ArrayList<>();
        for (CheckInEntry e : all) {
            if (e.timestampMs >= sevenDaysAgo) week.add(e);
        }

        contentContainer.addView(text("Insights & Export", 26f, theme.textPrimary, true));
        spacer(contentContainer, 12);

        // 2x2 Summary grid
        LinearLayout r1 = row();
        r1.addView(miniStatCard("TOTAL LOGS", String.valueOf(all.size()), "all time", theme.accent), weightLp(1f, 0, 5));
        r1.addView(miniStatCard("LAST 7 DAYS", String.valueOf(week.size()), "check-ins", theme.accentSecondary), weightLp(1f, 5, 0));
        contentContainer.addView(r1);
        spacer(contentContainer, 10);

        String top = DataStore.topCategory(week.isEmpty() ? all : week);
        LinearLayout r2 = row();
        r2.addView(miniStatCard("STREAK", DataStore.computeStreak(all) + " days", "keep going", theme.success), weightLp(1f, 0, 5));
        r2.addView(miniStatCard("TOP FOCUS", "None".equals(top) ? "—" : top, "most logged", ThemePalette.categoryColor(top)), weightLp(1f, 5, 0));
        contentContainer.addView(r2);
        spacer(contentContainer, 14);

        // Weekly Stacked Bar Chart card
        LinearLayout barCard = glassCard(24, true);
        barCard.setPadding(dp(16), dp(16), dp(16), dp(14));
        barCard.addView(text("Last 7 Days Activity", 15.5f, theme.textPrimary, true));
        spacer(barCard, 2);
        barCard.addView(text("Stacked by focus category", 11.5f, theme.textSecondary, false));
        spacer(barCard, 12);
        GlassViews.WeeklyBarChartView barChart = new GlassViews.WeeklyBarChartView(this);
        barChart.setData(theme, all);
        barCard.addView(barChart, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(170)));
        contentContainer.addView(barCard);
        spacer(contentContainer, 14);

        // Category Breakdown Donut card
        LinearLayout donutCard = glassCard(24, true);
        donutCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        donutCard.addView(text("Category Breakdown", 15.5f, theme.textPrimary, true));
        spacer(donutCard, 12);

        List<CheckInEntry> basis = week.isEmpty() ? all : week;
        Map<String, Integer> totals = DataStore.categoryTotals(basis);
        int sum = Math.max(1, basis.size());

        LinearLayout donutRow = row();
        donutRow.setGravity(Gravity.CENTER_VERTICAL);
        GlassViews.CategoryDonutView donut = new GlassViews.CategoryDonutView(this);
        donut.setData(theme, totals);
        donutRow.addView(donut, new LinearLayout.LayoutParams(dp(128), dp(128)));

        LinearLayout legend = col();
        LinearLayout.LayoutParams legLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        legLp.leftMargin = dp(16);
        for (String cat : CheckInEntry.CATEGORIES) {
            int cnt = totals.getOrDefault(cat, 0);
            int pct = basis.isEmpty() ? 0 : Math.round(cnt * 100f / sum);
            LinearLayout lr = row();
            lr.setGravity(Gravity.CENTER_VERTICAL);
            View dot = new View(this);
            dot.setBackground(GlassViews.circleSurface(this, ThemePalette.categoryColor(cat), Color.TRANSPARENT));
            lr.addView(dot, new LinearLayout.LayoutParams(dp(9), dp(9)));
            TextView lbl = text(" " + cat, 12f, theme.textPrimary, false);
            lr.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            lr.addView(text(cnt + " (" + pct + "%)", 11.5f, theme.textSecondary, true));
            legend.addView(lr);
            spacer(legend, 6);
        }
        donutRow.addView(legend, legLp);
        donutCard.addView(donutRow);
        contentContainer.addView(donutCard);
        spacer(contentContainer, 14);

        // Peak hour insight
        if (!all.isEmpty()) {
            int[] hrCounts = new int[24];
            for (CheckInEntry e : all) hrCounts[e.hourOfDay()]++;
            int bestH = 9;
            for (int h = 0; h < 24; h++) if (hrCounts[h] > hrCounts[bestH]) bestH = h;
            LinearLayout peakCard = glassCard(20, false);
            peakCard.setPadding(dp(16), dp(14), dp(16), dp(14));
            peakCard.addView(text("⚡ Peak Check-In Hour: " + AppConfig.formatHourMinute(bestH, 0), 14f, theme.textPrimary, true));
            spacer(peakCard, 3);
            peakCard.addView(text("You've logged " + hrCounts[bestH] + " check-ins during this hour — great consistency!", 12f, theme.textSecondary, false));
            contentContainer.addView(peakCard);
            spacer(contentContainer, 14);
        }

        // Export Studio Card
        LinearLayout exportCard = glassCard(24, true);
        exportCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        exportCard.addView(text("Export Your Logs", 15.5f, theme.textPrimary, true));
        spacer(exportCard, 4);
        exportCard.addView(text("Share as spreadsheet, JSON backup, or Markdown summary.", 12f, theme.textSecondary, false));
        spacer(exportCard, 12);

        LinearLayout exRow = row();
        exRow.addView(actionChip("CSV", theme.accent, () -> shareExport(all, "csv")), weightLp(1f, 0, 4));
        exRow.addView(actionChip("JSON", theme.accentSecondary, () -> shareExport(all, "json")), weightLp(1f, 4, 4));
        exRow.addView(actionChip("Copy Summary", theme.success, () -> copySummary(all)), weightLp(1.2f, 4, 0));
        exportCard.addView(exRow);
        spacer(exportCard, 10);

        LinearLayout utilRow = row();
        utilRow.addView(subtleActionBtn("Load Sample Week", () -> {
            DataStore.addDemoEntriesIfRequested(this);
            HourFlowWidgetProvider.updateAll(this);
            toast("Added sample week of check-ins");
            renderActiveTab();
        }), weightLp(1f, 0, 4));
        utilRow.addView(subtleActionBtn("Clear All Logs", () -> confirmClearAll()), weightLp(1f, 4, 0));
        exportCard.addView(utilRow);

        contentContainer.addView(exportCard);
    }

    // ==================== TAB 3: STUDIO (SETTINGS & THEMES) ====================

    private void buildStudioTab() {
        contentContainer.addView(text("Theme & Studio", 26f, theme.textPrimary, true));
        spacer(contentContainer, 14);

        // 1. LIVE GLASSMORPHISM THEME STUDIO
        LinearLayout themeCard = glassCard(24, true);
        themeCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        themeCard.addView(text("Glassmorphism Themes", 15.5f, theme.textPrimary, true));
        spacer(themeCard, 3);
        themeCard.addView(text("Tap any theme to preview & apply live across HourFlow.", 12f, theme.textSecondary, false));
        spacer(themeCard, 12);

        for (int i = 0; i < ThemePalette.ALL.length; i += 2) {
            LinearLayout gridRow = row();
            for (int j = 0; j < 2 && (i + j) < ThemePalette.ALL.length; j++) {
                final ThemePalette p = ThemePalette.ALL[i + j];
                boolean selected = p.id.equals(theme.id);
                LinearLayout cell = col();
                GlassViews.ThemeCardPreviewView prev = new GlassViews.ThemeCardPreviewView(this, p, selected);
                cell.addView(prev, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(68)));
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

        // 2. SCHEDULE CARD
        LinearLayout schedCard = glassCard(24, true);
        schedCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        schedCard.addView(text("Schedule & Intervals", 15.5f, theme.textPrimary, true));
        spacer(schedCard, 12);

        schedCard.addView(text("Reminder Interval", 12f, theme.textSecondary, true));
        spacer(schedCard, 6);
        int[] intervals = new int[] {15, 30, 45, 60, 90, 120};
        LinearLayout ivRow = row();
        for (int i = 0; i < intervals.length; i++) {
            final int mins = intervals[i];
            boolean sel = (cfg.intervalMinutes == mins);
            TextView pill = text(mins >= 60 ? (mins / 60f == mins / 60 ? (mins / 60) + "h" : "1.5h") : mins + "m",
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
        spacer(schedCard, 12);

        // Align to hour toggle
        schedCard.addView(toggleRow("Align to top of the hour", "e.g. 9:00, 10:00, 11:00", cfg.alignToHour, val -> {
            cfg.alignToHour = val;
            cfg.save(this);
            AlarmScheduler.scheduleNext(this);
            renderActiveTab();
        }));
        spacer(schedCard, 10);

        // Start / End Time pickers
        LinearLayout timeRow = row();
        timeRow.addView(timePickerTile("START TIME", cfg.formattedStart(), () -> {
            new TimePickerDialog(this, (view, h, m) -> {
                cfg.startHour = h;
                cfg.startMinute = m;
                cfg.save(this);
                AlarmScheduler.scheduleNext(this);
                renderActiveTab();
            }, cfg.startHour, cfg.startMinute, false).show();
        }), weightLp(1f, 0, 5));
        timeRow.addView(timePickerTile("QUIET HOURS START", cfg.formattedEnd(), () -> {
            new TimePickerDialog(this, (view, h, m) -> {
                cfg.endHour = h;
                cfg.endMinute = m;
                cfg.save(this);
                AlarmScheduler.scheduleNext(this);
                renderActiveTab();
            }, cfg.endHour, cfg.endMinute, false).show();
        }), weightLp(1f, 5, 0));
        schedCard.addView(timeRow);
        spacer(schedCard, 12);

        // Active days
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

        // Snooze selector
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

        // 3. ALERTS, CHIME, VOICE TTS & SILENT POLICY
        LinearLayout alertCard = glassCard(24, true);
        alertCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        alertCard.addView(text("Alerts, Sound & Voice", 15.5f, theme.textPrimary, true));
        spacer(alertCard, 10);

        alertCard.addView(toggleRow("Gentle Chime", "Play tone before announcement", cfg.chimeEnabled, val -> {
            cfg.chimeEnabled = val;
            cfg.save(this);
            renderActiveTab();
        }));
        spacer(alertCard, 8);

        // Chime sound chips with live preview!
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
        spacer(alertCard, 12);

        alertCard.addView(toggleRow("Spoken Voice (TTS)", "Announces the hour & check-in prompt", cfg.ttsEnabled, val -> {
            cfg.ttsEnabled = val;
            cfg.save(this);
            renderActiveTab();
        }));
        spacer(alertCard, 6);
        LinearLayout tplBtn = row();
        tplBtn.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 14, theme.isLight ? 14 : 18, 36));
        tplBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        tplBtn.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tplCol = col();
        tplCol.addView(text("VOICE MESSAGE TEMPLATE", 9.5f, theme.textMuted, true));
        tplCol.addView(text(cfg.ttsTemplate, 12f, theme.textPrimary, false));
        tplBtn.addView(tplCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tplBtn.addView(text("Edit", 12f, theme.accent, true));
        tplBtn.setOnClickListener(v -> showVoiceTemplateDialog());
        alertCard.addView(tplBtn);
        spacer(alertCard, 10);

        alertCard.addView(toggleRow("Vibration", "Gentle double-pulse feedback", cfg.vibrateEnabled, val -> {
            cfg.vibrateEnabled = val;
            cfg.save(this);
            if (val) TtsHelper.vibrate(this);
            renderActiveTab();
        }));
        spacer(alertCard, 12);

        // Silent / DND Behavior selector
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
            TextView radio = text(sel ? "◉" : "○", 15f, sel ? theme.accent : theme.textMuted, true);
            pRow.addView(radio, marginRight(0, 10));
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

        // 4. SYSTEM, WIDGET & PERMISSIONS
        LinearLayout sysCard = glassCard(24, true);
        sysCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        sysCard.addView(text("Widget & Permissions", 15.5f, theme.textPrimary, true));
        spacer(sysCard, 10);

        LinearLayout wRow = row();
        wRow.addView(actionChip("Pin Home Widget", theme.accent, this::pinHomeWidget), weightLp(1f, 0, 5));
        wRow.addView(actionChip("Test Voice + Chime", theme.accentSecondary, () -> {
            ReminderReceiver.showReminderNotification(this, cfg, System.currentTimeMillis(), true);
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(System.currentTimeMillis()), true);
            toast("Playing preview alert");
        }), weightLp(1f, 5, 0));
        sysCard.addView(wRow);
        spacer(sysCard, 12);

        boolean notifOk = areNotificationsEnabled();
        boolean exactOk = AlarmScheduler.canScheduleExact(this);
        boolean micOk = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;

        sysCard.addView(permRow("Notifications", notifOk, () -> openAppNotifSettings()));
        spacer(sysCard, 6);
        sysCard.addView(permRow("Exact Hourly Alarms", exactOk, () -> openExactAlarmSettings()));
        spacer(sysCard, 6);
        sysCard.addView(permRow("Microphone (Voice Note)", micOk, () ->
                requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM)));

        contentContainer.addView(sysCard);
        spacer(contentContainer, 12);

        TextView foot = text("HourFlow v1.0.0 • Glassmorphic Focus Companion", 11f, theme.textMuted, false);
        foot.setGravity(Gravity.CENTER);
        contentContainer.addView(foot);
    }

    // ==================== MODALS & INTERACTIONS ====================

    private void showCheckInDialog(final CheckInEntry editing, long defaultTimestampMs) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = glassCard(26, true);
        sheet.setPadding(dp(20), dp(20), dp(20), dp(20));

        final long[] chosenTime = new long[] {editing != null ? editing.timestampMs : defaultTimestampMs};
        final String[] chosenCat = new String[] {editing != null ? editing.category : cfg.defaultCategory};
        final boolean[] usedVoice = new boolean[] {editing != null && "voice".equals(editing.source)};

        // Background tint ensures crisp readability even over bright content
        GradientDrawable dlgBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {
                        ThemePalette.withAlpha(theme.bgBase, 244),
                        ThemePalette.withAlpha(theme.orb2, theme.isLight ? 235 : 225)
                }
        );
        dlgBg.setCornerRadius(dpf(26));
        dlgBg.setStroke(Math.max(1, dp(1.2f)), theme.glassBorder);
        sheet.setBackground(dlgBg);

        LinearLayout hdr = row();
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(text(editing != null ? "Edit Check-In" : "Hourly Check-In", 20f, theme.textPrimary, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView closeX = text("✕", 18f, theme.textSecondary, true);
        closeX.setPadding(dp(8), dp(4), dp(4), dp(4));
        closeX.setOnClickListener(v -> {
            stopSpeechRecognizer();
            d.dismiss();
        });
        hdr.addView(closeX);
        sheet.addView(hdr);
        spacer(sheet, 10);

        // Timestamp pill
        final TextView timeChip = text("🕒 " + new SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(new Date(chosenTime[0])),
                12f, theme.accent, true);
        timeChip.setBackground(GlassViews.tintedPill(this, theme.accent, 16, 36, 90));
        timeChip.setPadding(dp(12), dp(7), dp(12), dp(7));
        timeChip.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(chosenTime[0]);
            new TimePickerDialog(this, (view, hr, mn) -> {
                c.set(Calendar.HOUR_OF_DAY, hr);
                c.set(Calendar.MINUTE, mn);
                chosenTime[0] = c.getTimeInMillis();
                timeChip.setText("🕒 " + new SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(new Date(chosenTime[0])));
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show();
        });
        sheet.addView(timeChip);
        spacer(sheet, 14);

        // Category pills
        sheet.addView(text("CATEGORY", 10f, theme.textMuted, true));
        spacer(sheet, 6);
        HorizontalScrollView chsv = new HorizontalScrollView(this);
        chsv.setHorizontalScrollBarEnabled(false);
        final LinearLayout catRow = row();
        final Runnable[] refreshCats = new Runnable[1];
        refreshCats[0] = () -> {
            catRow.removeAllViews();
            for (String cat : CheckInEntry.CATEGORIES) {
                boolean sel = cat.equals(chosenCat[0]);
                int col = ThemePalette.categoryColor(cat);
                TextView pill = text(ThemePalette.categoryEmoji(cat) + " " + cat, 12f,
                        sel ? theme.textPrimary : theme.textSecondary, sel);
                pill.setBackground(sel
                        ? GlassViews.tintedPill(this, col, 18, 80, 200)
                        : GlassViews.tintedPill(this, theme.textPrimary, 18, 22, 42));
                pill.setPadding(dp(12), dp(8), dp(12), dp(8));
                pill.setOnClickListener(v -> {
                    chosenCat[0] = cat;
                    refreshCats[0].run();
                });
                catRow.addView(pill, marginRight(0, 7));
            }
        };
        refreshCats[0].run();
        chsv.addView(catRow);
        sheet.addView(chsv);
        spacer(sheet, 14);

        // Note input + Voice-to-Text mic button
        sheet.addView(text("WHAT DID YOU WORK ON?", 10f, theme.textMuted, true));
        spacer(sheet, 6);
        final EditText noteInput = new EditText(this);
        noteInput.setHint("Type or tap the mic to speak your note...");
        noteInput.setHintTextColor(theme.textMuted);
        noteInput.setTextColor(theme.textPrimary);
        noteInput.setTextSize(14f);
        noteInput.setMinLines(3);
        noteInput.setGravity(Gravity.TOP | Gravity.START);
        noteInput.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 160 : 24, 52));
        noteInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        if (editing != null) noteInput.setText(editing.note);
        sheet.addView(noteInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spacer(sheet, 10);

        // Voice button + status
        final TextView micBtn = text("🎤 Voice-to-Text", 12.5f, theme.accent, true);
        micBtn.setGravity(Gravity.CENTER);
        micBtn.setBackground(GlassViews.tintedPill(this, theme.accent, 18, 40, 120));
        micBtn.setPadding(dp(14), dp(10), dp(14), dp(10));
        micBtn.setOnClickListener(v -> {
            Runnable startVoice = () -> startVoiceCapture(noteInput, micBtn, usedVoice);
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                pendingVoiceStart = startVoice;
                requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM);
            } else {
                startVoice.run();
            }
        });
        sheet.addView(micBtn);
        spacer(sheet, 10);

        // Quick suggestion chips
        HorizontalScrollView shsv = new HorizontalScrollView(this);
        shsv.setHorizontalScrollBarEnabled(false);
        LinearLayout suggRow = row();
        String[] suggestions = new String[] {"Focused coding", "Team sync", "Quick break", "Email & admin", "Planning"};
        for (String sg : suggestions) {
            TextView sc = text(sg, 11.5f, theme.textSecondary, false);
            sc.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 14, 18, 36));
            sc.setPadding(dp(10), dp(6), dp(10), dp(6));
            sc.setOnClickListener(v -> noteInput.setText(sg));
            suggRow.addView(sc, marginRight(0, 6));
        }
        shsv.addView(suggRow);
        sheet.addView(shsv);
        spacer(sheet, 16);

        // Save / Delete row
        LinearLayout btnRow = row();
        if (editing != null) {
            TextView delBtn = text("Delete", 13.5f, theme.danger, true);
            delBtn.setGravity(Gravity.CENTER);
            delBtn.setBackground(GlassViews.tintedPill(this, theme.danger, 20, 36, 120));
            delBtn.setPadding(dp(16), dp(13), dp(16), dp(13));
            delBtn.setOnClickListener(v -> {
                stopSpeechRecognizer();
                DataStore.delete(this, editing.id);
                HourFlowWidgetProvider.updateAll(this);
                d.dismiss();
                renderActiveTab();
                toast("Entry deleted");
            });
            btnRow.addView(delBtn, marginRight(0, 10));
        }

        TextView saveBtn = text(editing != null ? "Update Check-In" : "Save Check-In", 14.5f, theme.onAccent, true);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setBackground(GlassViews.accentPill(this, theme, 22));
        saveBtn.setPadding(dp(18), dp(13), dp(18), dp(13));
        saveBtn.setOnClickListener(v -> {
            stopSpeechRecognizer();
            String note = noteInput.getText().toString().trim();
            if (note.isEmpty()) note = "Focused on " + chosenCat[0];
            String src = usedVoice[0] ? "voice" : (editing != null ? editing.source : "app");
            CheckInEntry entry = new CheckInEntry(
                    editing != null ? editing.id : null,
                    chosenTime[0], note, chosenCat[0], src
            );
            DataStore.upsert(this, entry);
            cfg.defaultCategory = chosenCat[0];
            cfg.save(this);
            HourFlowWidgetProvider.updateAll(this);
            d.dismiss();
            renderActiveTab();
            toast("Saved to " + chosenCat[0]);
        });
        btnRow.addView(saveBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sheet.addView(btnRow);

        d.setContentView(sheet);
        d.setOnDismissListener(dialog -> stopSpeechRecognizer());
        Window dw = d.getWindow();
        if (dw != null) {
            dw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dw.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    private void startVoiceCapture(final EditText target, final TextView micBtn, final boolean[] usedVoice) {
        stopSpeechRecognizer();
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("Voice recognition isn't available on this device");
            return;
        }
        try {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    micBtn.setText("● Listening... tap when done");
                    micBtn.setTextColor(theme.danger);
                    micBtn.setBackground(GlassViews.tintedPill(MainActivity.this, theme.danger, 18, 42, 130));
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {
                    micBtn.setText("Processing voice...");
                }
                @Override public void onError(int error) {
                    resetMicBtn(micBtn);
                    toast("Couldn't catch that — try again");
                }
                @Override public void onResults(Bundle results) {
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        String existing = target.getText().toString().trim();
                        String spoken = matches.get(0);
                        target.setText(existing.isEmpty() ? spoken : existing + " " + spoken);
                        target.setSelection(target.getText().length());
                        usedVoice[0] = true;
                    }
                    resetMicBtn(micBtn);
                }
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });

            Intent ri = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            ri.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            ri.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
            ri.putExtra(RecognizerIntent.EXTRA_PROMPT, "What did you work on?");
            speechRecognizer.startListening(ri);
        } catch (Exception e) {
            resetMicBtn(micBtn);
            toast("Unable to start microphone");
        }
    }

    private void resetMicBtn(TextView micBtn) {
        micBtn.setText("🎤 Voice-to-Text");
        micBtn.setTextColor(theme.accent);
        micBtn.setBackground(GlassViews.tintedPill(this, theme.accent, 18, 40, 120));
    }

    private void stopSpeechRecognizer() {
        if (speechRecognizer != null) {
            try {
                speechRecognizer.stopListening();
                speechRecognizer.cancel();
                speechRecognizer.destroy();
            } catch (Exception ignored) {}
            speechRecognizer = null;
        }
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

    private void showVoiceTemplateDialog() {
        final EditText input = new EditText(this);
        input.setText(cfg.ttsTemplate);
        input.setPadding(dp(18), dp(14), dp(18), dp(14));
        new AlertDialog.Builder(this)
                .setTitle("Voice Announcement Template")
                .setMessage("Use {time} to insert the current time automatically.")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String val = input.getText().toString().trim();
                    if (!val.isEmpty()) {
                        cfg.ttsTemplate = val;
                        cfg.save(this);
                        renderActiveTab();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void shareExport(List<CheckInEntry> entries, String format) {
        if (entries.isEmpty()) {
            toast("No check-ins to export yet");
            return;
        }
        String fileName = "hourflow_logs_" + DataStore.dayKey(System.currentTimeMillis()) + "." + format;
        String content = "csv".equals(format) ? DataStore.toCsv(entries) : DataStore.toPrettyJson(entries);
        File f = DataStore.writeExportFile(this, fileName, content);
        if (f == null) {
            toast("Failed to create export file");
            return;
        }
        Uri uri = ExportProvider.uriForFile(fileName);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("csv".equals(format) ? "text/csv" : "application/json");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, "HourFlow Export (" + format.toUpperCase(Locale.US) + ")");
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "Share " + format.toUpperCase(Locale.US) + " Export"));
    }

    private void copySummary(List<CheckInEntry> entries) {
        String md = DataStore.toMarkdownSummary(entries, "Productivity Log");
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("HourFlow Summary", md));
            toast("Markdown summary copied to clipboard!");
        }
    }

    private void confirmClearAll() {
        new AlertDialog.Builder(this)
                .setTitle("Clear All Check-Ins?")
                .setMessage("This removes all saved productivity entries from your device.")
                .setPositiveButton("Clear All", (d, w) -> {
                    DataStore.saveAll(this, new ArrayList<>());
                    HourFlowWidgetProvider.updateAll(this);
                    renderActiveTab();
                    toast("All entries cleared");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pinHomeWidget() {
        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        ComponentName cn = new ComponentName(this, HourFlowWidgetProvider.class);
        if (mgr.isRequestPinAppWidgetSupported()) {
            mgr.requestPinAppWidget(cn, null, null);
        } else {
            toast("Long-press your home screen → Widgets → HourFlow");
        }
    }

    // ==================== PERMISSIONS ====================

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
        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        startActivity(i);
    }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Exception e) {
                toast("Exact alarms enabled by system");
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO_PERM && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (pendingVoiceStart != null) {
                Runnable r = pendingVoiceStart;
                pendingVoiceStart = null;
                r.run();
            }
        }
        if (activeTab == 3) renderActiveTab();
    }

    // ==================== UI COMPONENT HELPERS ====================

    private LinearLayout entryCard(final CheckInEntry e, boolean showDate) {
        int catColor = ThemePalette.categoryColor(e.category);
        LinearLayout card = glassCard(18, false);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        View bar = new View(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(catColor);
        bg.setCornerRadius(dpf(4));
        bar.setBackground(bg);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(4), dp(42));
        bLp.rightMargin = dp(12);
        card.addView(bar, bLp);

        LinearLayout mid = col();
        LinearLayout topLine = row();
        topLine.setGravity(Gravity.CENTER_VERTICAL);
        topLine.addView(text(ThemePalette.categoryEmoji(e.category) + " " + e.category, 11.5f, catColor, true));
        TextView meta = text("  •  " + (showDate ? e.formattedDate() + " " : "") + e.formattedTime(),
                11f, theme.textMuted, false);
        topLine.addView(meta);
        mid.addView(topLine);
        spacer(mid, 3);
        TextView noteTv = text(e.note.isEmpty() ? "(checked in)" : e.note, 13.5f, theme.textPrimary, false);
        noteTv.setMaxLines(2);
        noteTv.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(noteTv);
        card.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!"app".equals(e.source)) {
            TextView badge = text("quick_reply".equals(e.source) ? "↩" : ("voice".equals(e.source) ? "🎤" : "✓"),
                    12f, theme.textSecondary, true);
            badge.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 12, 20, 36));
            badge.setPadding(dp(7), dp(4), dp(7), dp(4));
            card.addView(badge);
        }

        card.setOnClickListener(v -> showCheckInDialog(e, e.timestampMs));
        return card;
    }

    private LinearLayout miniStatCard(String label, String value, String sub, int accentColor) {
        LinearLayout c = glassCard(20, false);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        c.addView(text(label, 9.5f, theme.textMuted, true));
        spacer(c, 3);
        c.addView(text(value, 20f, accentColor, true));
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
        TextView st = text(granted ? "● Ready" : "Fix ›", 12f, granted ? theme.success : theme.warning, true);
        r.addView(st);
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

    private TextView subtleActionBtn(String label, Runnable onClick) {
        TextView tv = text(label, 12f, theme.textSecondary, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 12 : 16, 36));
        tv.setPadding(dp(10), dp(9), dp(10), dp(9));
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private TextView iconCircleBtn(String symbol, int sizeDp) {
        TextView tv = text(symbol, 20f, theme.textPrimary, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(GlassViews.circleSurface(this,
                ThemePalette.withAlpha(theme.textPrimary, theme.isLight ? 16 : 26), theme.glassBorder));
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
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
        View v = new View(this);
        parent.addView(v, new LinearLayout.LayoutParams(1, dp(hDp)));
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
