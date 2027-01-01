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
import android.text.TextUtils;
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
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    public static final String ACTION_NEW_NOTE = "com.hourflow.app.NEW_NOTE";
    public static final String ACTION_START_RECORD = "com.hourflow.app.START_RECORD";
    public static final String ACTION_OPEN_NOTE_ID = "com.hourflow.app.OPEN_NOTE_ID";

    private static final int REQ_NOTIF_PERM = 501;
    private static final int REQ_AUDIO_PERM = 502;
    private static final int REQ_PICK_FOLDER = 503;

    private AppConfig cfg;
    private ThemePalette theme;

    private FrameLayout rootFrame;
    private GlassViews.AuroraBackgroundView auroraBg;
    private LinearLayout contentContainer;
    private ScrollView scrollView;
    private LinearLayout navBar;

    private int activeTab = 0; // 0 = Home, 1 = Notes, 2 = Settings
    private int insetTop = 0;
    private int insetBottom = 0;

    // Live Home references
    private GlassViews.CountdownRingView liveRing;
    private TextView liveStatusPill;
    private TextView livePauseBtn;
    private TextView liveMessagePreview;

    // Notes tab state
    private String searchQuery = "";
    private String activeFilter = "All";
    private int sortMode = 0; // 0=Recent, 1=Due Soon, 2=Priority
    private LinearLayout notesListContainer;
    private NoteItem lastTrashed;

    private Runnable pendingMicCallback;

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
                if (cfg.remindersEnabled) AlarmScheduler.scheduleNext(this);
                AlarmScheduler.rescheduleAllTaskAlarms(this);
            } catch (Throwable ignored) {}

            handler.postDelayed(() -> {
                try { requestNotificationPermissionIfNeeded(); } catch (Throwable ignored) {}
            }, 450L);

            handleIntent(getIntent());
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
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        if (ACTION_NEW_NOTE.equals(action)) {
            intent.setAction(Intent.ACTION_MAIN);
            handler.postDelayed(() -> openNoteEditor(null, false), 220L);
        } else if (ACTION_START_RECORD.equals(action)) {
            intent.setAction(Intent.ACTION_MAIN);
            handler.postDelayed(() -> openNoteEditor(null, true), 220L);
        } else if (ACTION_OPEN_NOTE_ID.equals(action)) {
            String id = intent.getStringExtra(TaskAlarmReceiver.EXTRA_NOTE_ID);
            intent.setAction(Intent.ACTION_MAIN);
            NoteItem found = NoteStore.getById(this, id);
            if (found != null) {
                activeTab = 1;
                renderNavBar();
                renderActiveTab();
                handler.postDelayed(() -> openNoteEditor(found, false), 220L);
            }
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
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
        navLp.gravity = Gravity.BOTTOM;
        navLp.setMargins(dp(22), 0, dp(22), dp(16));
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
        navLp.setMargins(dp(22), 0, dp(22), Math.max(dp(14), insetBottom + dp(10)));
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

        String[] labels = new String[] {"Home", "Notes", "Settings"};
        String[] icons = new String[] {"◉", "☰", "✦"};

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean selected = (activeTab == i);
            LinearLayout item = col();
            item.setGravity(Gravity.CENTER);
            if (selected) {
                item.setBackground(GlassViews.tintedPill(this, theme.accent, 24, theme.isLight ? 42 : 52, 115));
            }
            item.setPadding(dp(8), dp(5), dp(8), dp(5));
            TextView ic = text(icons[i], 15.5f, selected ? theme.accent : theme.textMuted, selected);
            ic.setGravity(Gravity.CENTER);
            TextView lb = text(labels[i], 11f, selected ? theme.textPrimary : theme.textMuted, selected);
            lb.setGravity(Gravity.CENTER);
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
        notesListContainer = null;

        if (activeTab == 0) buildHomeTab();
        else if (activeTab == 1) buildNotesTab();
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
        spacer(contentContainer, 14);

        LinearLayout hero = glassCard(28, true);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(dp(18), dp(20), dp(18), dp(20));

        liveRing = new GlassViews.CountdownRingView(this);
        hero.addView(liveRing, new LinearLayout.LayoutParams(dp(236), dp(236)));
        refreshCountdownUI();
        spacer(hero, 12);

        long nextMs = cfg.nextAlarmMs > now ? cfg.nextAlarmMs : AlarmScheduler.computeNextTriggerMs(cfg, now);
        LinearLayout quoteBox = col();
        quoteBox.setGravity(Gravity.CENTER_HORIZONTAL);
        quoteBox.setBackground(GlassViews.tintedPill(this, theme.accent, 18, theme.isLight ? 24 : 28, 70));
        quoteBox.setPadding(dp(14), dp(9), dp(14), dp(9));
        quoteBox.addView(text("SPOKEN ANNOUNCEMENT", 9.5f, theme.textMuted, true));
        spacer(quoteBox, 2);
        liveMessagePreview = text("\"" + cfg.buildSpeechText(nextMs, this) + "\"", 13f, theme.textPrimary, false);
        liveMessagePreview.setGravity(Gravity.CENTER);
        quoteBox.addView(liveMessagePreview);
        quoteBox.setOnClickListener(v -> {
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(System.currentTimeMillis(), this), true);
            toast("Playing preview…");
        });
        hero.addView(quoteBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spacer(hero, 14);

        LinearLayout actionRow = row();
        actionRow.setGravity(Gravity.CENTER);
        TextView speakBtn = text("▶ Speak", 13.5f, theme.onAccent, true);
        speakBtn.setGravity(Gravity.CENTER);
        speakBtn.setBackground(GlassViews.accentPill(this, theme, 22));
        speakBtn.setPadding(dp(18), dp(11), dp(18), dp(11));
        speakBtn.setOnClickListener(v -> {
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(System.currentTimeMillis(), this), true);
            toast("Announcing current time…");
        });
        actionRow.addView(speakBtn, marginRight(0, 7));

        livePauseBtn = text(paused ? "▶ Resume" : "⏸ Pause", 13f, theme.textPrimary, true);
        livePauseBtn.setGravity(Gravity.CENTER);
        livePauseBtn.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 22, theme.isLight ? 16 : 26, 55));
        livePauseBtn.setPadding(dp(15), dp(11), dp(15), dp(11));
        livePauseBtn.setOnClickListener(v -> showPauseSheet());
        actionRow.addView(livePauseBtn, marginRight(0, 7));

        TextView testBtn = text("♪ Test", 13f, theme.textPrimary, true);
        testBtn.setGravity(Gravity.CENTER);
        testBtn.setBackground(GlassViews.tintedPill(this, theme.accent, 22, 30, 80));
        testBtn.setPadding(dp(13), dp(11), dp(13), dp(11));
        testBtn.setOnClickListener(v -> {
            long cur = System.currentTimeMillis();
            String msg = cfg.buildSpeechText(cur, this);
            ReminderReceiver.showReminderNotification(this, cfg, cur, msg, true);
            TtsHelper.playAlert(this, cfg, msg, true);
            toast("Test alert & voice sent");
        });
        actionRow.addView(testBtn);
        hero.addView(actionRow);
        contentContainer.addView(hero);
        spacer(contentContainer, 12);

        // Quick Capture Row (+ Note & Record Voice)
        LinearLayout capRow = row();
        capRow.addView(actionChip("+ Quick Note", theme.accent, () -> openNoteEditor(null, false)), weightLp(1f, 0, 5));
        capRow.addView(actionChip("● Record Voice", theme.danger, () -> openNoteEditor(null, true)), weightLp(1f, 5, 0));
        contentContainer.addView(capRow);
        spacer(contentContainer, 12);

        // 3-stat strip
        int openTasks = NoteStore.openTaskCount(this);
        LinearLayout statRow = row();
        statRow.addView(miniStatCard("FREQUENCY", cfg.formattedInterval(),
                cfg.alignToHour ? "clock-aligned" : "rolling", theme.accent), weightLp(1f, 0, 5));
        LinearLayout taskStat = miniStatCard("OPEN TASKS", String.valueOf(openTasks),
                openTasks == 1 ? "pending" : "pending", openTasks > 0 ? theme.warning : theme.success);
        taskStat.setOnClickListener(v -> {
            activeFilter = "Open Tasks";
            activeTab = 1;
            renderNavBar();
            renderActiveTab();
            scrollView.scrollTo(0, 0);
        });
        statRow.addView(taskStat, weightLp(1f, 5, 5));
        statRow.addView(miniStatCard("VOICE", cfg.ttsEnabled ? "On" : "Off",
                cfg.chimeEnabled ? AppConfig.chimeLabel(cfg.chimeSound) : "No chime", theme.accentSecondary), weightLp(1f, 5, 0));
        contentContainer.addView(statRow);
        spacer(contentContainer, 12);

        // Upcoming schedule
        List<Long> upcoming = AlarmScheduler.computeUpcoming(cfg, now, 4);
        LinearLayout upCard = glassCard(22, false);
        upCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        upCard.addView(text("Upcoming Announcements", 14f, theme.textPrimary, true));
        spacer(upCard, 8);
        if (upcoming.isEmpty()) {
            upCard.addView(text("Reminders paused or off.", 12f, theme.textSecondary, false));
        } else {
            SimpleDateFormat tf = new SimpleDateFormat("h:mm a", Locale.getDefault());
            LinearLayout cr = row();
            for (int i = 0; i < Math.min(4, upcoming.size()); i++) {
                TextView p = text(tf.format(new Date(upcoming.get(i))), 11f,
                        i == 0 ? theme.accent : theme.textPrimary, i == 0);
                p.setGravity(Gravity.CENTER);
                p.setBackground(i == 0 ? GlassViews.tintedPill(this, theme.accent, 14, 42, 125)
                        : GlassViews.tintedPill(this, theme.textPrimary, 14, theme.isLight ? 12 : 20, 38));
                p.setPadding(dp(4), dp(8), dp(4), dp(8));
                cr.addView(p, weightLp(1f, i == 0 ? 0 : 3, i == 3 ? 0 : 3));
            }
            upCard.addView(cr);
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
        if (livePauseBtn != null) livePauseBtn.setText(paused ? "▶ Resume" : "⏸ Pause");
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
            liveMessagePreview.setText("\"" + cfg.buildSpeechText(nextMs, this) + "\"");
        }
    }

    // ==================== TAB 1: NOTES & TASKS ====================

    private void buildNotesTab() {
        LinearLayout hdr = row();
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(text("Notes & Tasks", 26f, theme.textPrimary, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String[] sortNames = new String[] {"Recent", "Due Soon", "Priority"};
        TextView sortBtn = text("⇅ " + sortNames[sortMode], 11.5f, theme.accent, true);
        sortBtn.setBackground(GlassViews.tintedPill(this, theme.accent, 16, 34, 95));
        sortBtn.setPadding(dp(11), dp(6), dp(11), dp(6));
        sortBtn.setOnClickListener(v -> {
            sortMode = (sortMode + 1) % 3;
            renderActiveTab();
        });
        hdr.addView(sortBtn);
        contentContainer.addView(hdr);
        spacer(contentContainer, 10);

        // Quick Capture Row
        LinearLayout capRow = row();
        capRow.addView(actionChip("+ New Note / Task", theme.accent, () -> openNoteEditor(null, false)), weightLp(1.25f, 0, 5));
        capRow.addView(actionChip("● Record Voice", theme.danger, () -> openNoteEditor(null, true)), weightLp(1f, 5, 0));
        contentContainer.addView(capRow);
        spacer(contentContainer, 10);

        // Search bar
        final EditText search = new EditText(this);
        search.setHint("Search notes, transcripts, projects, owners…");
        search.setText(searchQuery);
        search.setHintTextColor(theme.textMuted);
        search.setTextColor(theme.textPrimary);
        search.setTextSize(13.5f);
        search.setSingleLine(true);
        search.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 18, theme.isLight ? 165 : 24, 48));
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s.toString();
                refreshNotesList();
            }
        });
        contentContainer.addView(search);
        spacer(contentContainer, 10);

        // Filter chips
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = row();
        String[] filters = new String[] {"All", "Open Tasks", "Overdue", "High", "Audio", "Today", "Done", "Archived"};
        for (String f : filters) {
            boolean sel = f.equals(activeFilter);
            TextView c = text(f, 11.5f, sel ? theme.onAccent : theme.textSecondary, sel);
            c.setBackground(sel ? GlassViews.accentPill(this, theme, 18)
                    : GlassViews.tintedPill(this, theme.textPrimary, 18, theme.isLight ? 14 : 20, 38));
            c.setPadding(dp(13), dp(7), dp(13), dp(7));
            c.setOnClickListener(v -> {
                activeFilter = f;
                renderActiveTab();
            });
            chips.addView(c, marginRight(0, 7));
        }
        hsv.addView(chips);
        contentContainer.addView(hsv);
        spacer(contentContainer, 12);

        // Undo Trash Banner if available
        if (lastTrashed != null) {
            LinearLayout undoBar = row();
            undoBar.setGravity(Gravity.CENTER_VERTICAL);
            undoBar.setBackground(GlassViews.tintedPill(this, theme.warning, 16, 48, 130));
            undoBar.setPadding(dp(12), dp(9), dp(12), dp(9));
            undoBar.addView(text("Moved to Trash: " + lastTrashed.displayTitle(), 12f, theme.textPrimary, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView undoBtn = text("UNDO", 12f, theme.accent, true);
            undoBtn.setOnClickListener(v -> {
                NoteStore.restore(this, lastTrashed.id);
                AlarmScheduler.scheduleTaskAlarm(this, lastTrashed);
                lastTrashed = null;
                HourFlowWidgetProvider.updateAll(this);
                renderActiveTab();
                toast("Restored");
            });
            undoBar.addView(undoBtn);
            contentContainer.addView(undoBar);
            spacer(contentContainer, 10);
        }

        notesListContainer = col();
        contentContainer.addView(notesListContainer);
        refreshNotesList();
    }

    private void refreshNotesList() {
        if (notesListContainer == null) return;
        notesListContainer.removeAllViews();
        List<NoteItem> items = NoteStore.filterAndSort(this, searchQuery, activeFilter, sortMode);

        if (items.isEmpty()) {
            LinearLayout empty = glassCard(22, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(26), dp(20), dp(26));
            empty.addView(text("No items here yet", 15f, theme.textPrimary, true));
            spacer(empty, 4);
            TextView sub = text("Tap \"+ New Note / Task\" or \"● Record Voice\" to capture ideas, voice memos, or action items.",
                    12.5f, theme.textSecondary, false);
            sub.setGravity(Gravity.CENTER);
            empty.addView(sub);
            notesListContainer.addView(empty);
            return;
        }

        long now = System.currentTimeMillis();
        for (NoteItem n : items) {
            notesListContainer.addView(noteCard(n, now));
            spacer(notesListContainer, 9);
        }
    }

    private LinearLayout noteCard(final NoteItem n, long now) {
        int stripeColor = n.isTask ? NoteItem.priorityColor(n.priority) : NoteItem.categoryColor(n.category);
        LinearLayout card = glassCard(18, false);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));

        View bar = new View(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(stripeColor);
        bg.setCornerRadius(dpf(4));
        bar.setBackground(bg);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(4), dp(48));
        bLp.rightMargin = dp(10);
        card.addView(bar, bLp);

        if (n.isTask) {
            boolean done = NoteItem.STATUS_DONE.equals(n.status);
            TextView chk = text(done ? "☑" : "☐", 19f, done ? theme.success : theme.textSecondary, true);
            chk.setPadding(dp(2), dp(4), dp(10), dp(4));
            chk.setOnClickListener(v -> {
                n.status = done ? NoteItem.STATUS_TODO : NoteItem.STATUS_DONE;
                if (!done) n.reminderAtMs = 0L;
                NoteStore.upsert(this, n);
                AlarmScheduler.scheduleTaskAlarm(this, n);
                HourFlowWidgetProvider.updateAll(this);
                refreshNotesList();
                toast(done ? "Reopened task" : "Task marked Done");
            });
            card.addView(chk);
        }

        LinearLayout mid = col();
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        if (n.isPinned) top.addView(text("★ ", 12f, theme.warning, true));
        TextView title = text(n.displayTitle(), 14f,
                (n.isTask && NoteItem.STATUS_DONE.equals(n.status)) ? theme.textMuted : theme.textPrimary, true);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (n.hasAudio()) {
            TextView ac = text("♪ " + NoteItem.formatDuration(n.audioDurationMs), 10.5f, theme.danger, true);
            ac.setBackground(GlassViews.tintedPill(this, theme.danger, 10, 32, 95));
            ac.setPadding(dp(7), dp(2), dp(7), dp(2));
            top.addView(ac);
        }
        mid.addView(top);

        String preview = !n.body.isEmpty() ? n.body : n.transcript;
        if (preview != null && !preview.trim().isEmpty()) {
            spacer(mid, 2);
            TextView pv = text(preview.trim(), 12f, theme.textSecondary, false);
            pv.setMaxLines(2);
            pv.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(pv);
        }

        spacer(mid, 5);
        LinearLayout meta = row();
        meta.setGravity(Gravity.CENTER_VERTICAL);
        meta.addView(text(n.category, 10.5f, NoteItem.categoryColor(n.category), true), marginRight(0, 8));
        if (!n.project.isEmpty()) meta.addView(text("• " + n.project, 10.5f, theme.textMuted, false), marginRight(0, 8));
        if (!n.delegateTo.isEmpty()) meta.addView(text("• @" + n.delegateTo, 10.5f, theme.accent, false), marginRight(0, 8));
        if (!n.checklist.isEmpty()) {
            meta.addView(text("• " + n.checklistDoneCount() + "/" + n.checklist.size() + " items",
                    10.5f, theme.textSecondary, false), marginRight(0, 8));
        }
        if (n.dueAtMs > 0L) {
            boolean over = n.isOverdue(now);
            meta.addView(text((over ? "⚠ " : "") + NoteItem.formatShortDue(n.dueAtMs),
                    10.5f, over ? theme.danger : theme.textMuted, over));
        }
        mid.addView(meta);
        card.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        card.setOnClickListener(v -> openNoteEditor(n, false));
        return card;
    }

    private void openNoteEditor(NoteItem existing, boolean autoRecord) {
        NoteEditorDialog dlg = new NoteEditorDialog(this, theme, existing, autoRecord,
                new NoteEditorDialog.Callbacks() {
                    @Override public void onSaved(NoteItem item) {
                        if (activeTab == 1) refreshNotesList();
                        else renderActiveTab();
                    }
                    @Override public void onDeleted(NoteItem item) {
                        lastTrashed = item;
                        HourFlowWidgetProvider.updateAll(MainActivity.this);
                        renderActiveTab();
                        handler.postDelayed(() -> {
                            lastTrashed = null;
                        }, 8000L);
                    }
                    @Override public void onRequestMicPermission(Runnable onGranted) {
                        pendingMicCallback = onGranted;
                        requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM);
                    }
                    @Override public boolean hasMicPermission() {
                        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
                    }
                });
        dlg.show();
    }

    // ==================== TAB 2: SETTINGS ====================

    private void buildSettingsTab() {
        contentContainer.addView(text("Settings", 27f, theme.textPrimary, true));
        spacer(contentContainer, 14);

        // 1. CUSTOM SPOKEN MESSAGE
        LinearLayout msgCard = glassCard(24, true);
        msgCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        msgCard.addView(text("What Should I Say?", 16f, theme.textPrimary, true));
        spacer(msgCard, 3);
        msgCard.addView(text("Use {time}, {hour}, {day}, or opt-in task tokens {task_count} & {top_task}.", 11.5f, theme.textSecondary, false));
        spacer(msgCard, 10);

        final EditText msgInput = new EditText(this);
        msgInput.setText(cfg.ttsTemplate);
        msgInput.setHint("e.g. It is {time}. {task_count}.");
        msgInput.setHintTextColor(theme.textMuted);
        msgInput.setTextColor(theme.textPrimary);
        msgInput.setTextSize(14f);
        msgInput.setMinLines(2);
        msgInput.setGravity(Gravity.TOP | Gravity.START);
        msgInput.setBackground(GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 160 : 24, 52));
        msgInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        msgCard.addView(msgInput);
        spacer(msgCard, 8);

        final long previewMs = cfg.nextAlarmMs > System.currentTimeMillis()
                ? cfg.nextAlarmMs
                : AlarmScheduler.computeNextTriggerMs(cfg, System.currentTimeMillis());
        final TextView livePreview = text("Will say: \"" + cfg.buildSpeechText(previewMs, this) + "\"",
                12f, theme.accent, true);
        msgCard.addView(livePreview);

        msgInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                cfg.ttsTemplate = s.toString();
                cfg.save(MainActivity.this);
                livePreview.setText("Will say: \"" + cfg.buildSpeechText(previewMs, MainActivity.this) + "\"");
            }
        });
        spacer(msgCard, 10);

        msgCard.addView(text("INSERT TOKEN", 9.5f, theme.textMuted, true));
        spacer(msgCard, 5);
        HorizontalScrollView thsv = new HorizontalScrollView(this);
        thsv.setHorizontalScrollBarEnabled(false);
        LinearLayout tokRow = row();
        String[] tokens = new String[] {"{time}", "{hour}", "{day}", "{task_count}", "{top_task}"};
        for (String tok : tokens) {
            TextView tc = text("+ " + tok, 11.5f, theme.accent, true);
            tc.setBackground(GlassViews.tintedPill(this, theme.accent, 14, 34, 95));
            tc.setPadding(dp(11), dp(7), dp(11), dp(7));
            tc.setOnClickListener(v -> {
                int pos = Math.max(0, msgInput.getSelectionStart());
                String cur = msgInput.getText().toString();
                String next = cur.substring(0, pos) + (pos > 0 && cur.charAt(pos - 1) != ' ' ? " " : "")
                        + tok + cur.substring(pos);
                msgInput.setText(next);
                msgInput.setSelection(Math.min(next.length(), pos + tok.length() + 1));
            });
            tokRow.addView(tc, marginRight(0, 6));
        }
        thsv.addView(tokRow);
        msgCard.addView(thsv);
        spacer(msgCard, 10);

        TextView hearBtn = text("▶ Hear Preview", 13.5f, theme.onAccent, true);
        hearBtn.setGravity(Gravity.CENTER);
        hearBtn.setBackground(GlassViews.accentPill(this, theme, 20));
        hearBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
        hearBtn.setOnClickListener(v -> {
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(System.currentTimeMillis(), this), true);
            toast("Speaking preview…");
        });
        msgCard.addView(hearBtn);
        spacer(msgCard, 12);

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
            pill.setOnClickListener(v -> { cfg.ttsRate = r; cfg.save(this); renderActiveTab(); });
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
            pill.setOnClickListener(v -> { cfg.ttsPitch = pt; cfg.save(this); renderActiveTab(); });
            ptRow.addView(pill, weightLp(1f, i == 0 ? 0 : 4, i == pitches.length - 1 ? 0 : 4));
        }
        msgCard.addView(ptRow);
        contentContainer.addView(msgCard);
        spacer(contentContainer, 14);

        // 2. FREQUENCY & SCHEDULE
        LinearLayout schedCard = glassCard(24, true);
        schedCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        schedCard.addView(text("Frequency & Active Hours", 15.5f, theme.textPrimary, true));
        spacer(schedCard, 10);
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
        schedCard.addView(actionChip("⚙ Custom frequency (" + cfg.formattedInterval() + ")", theme.accent, this::showCustomIntervalDialog));
        spacer(schedCard, 10);
        schedCard.addView(toggleRow("Align to clock hour", "e.g. 9:00, 10:00, 11:00", cfg.alignToHour, val -> {
            cfg.alignToHour = val; cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab();
        }));
        spacer(schedCard, 10);
        LinearLayout timeRow = row();
        timeRow.addView(timePickerTile("START TIME", cfg.formattedStart(), () ->
                new TimePickerDialog(this, (view, h, m) -> {
                    cfg.startHour = h; cfg.startMinute = m; cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab();
                }, cfg.startHour, cfg.startMinute, false).show()), weightLp(1f, 0, 5));
        timeRow.addView(timePickerTile("QUIET HOURS START", cfg.formattedEnd(), () ->
                new TimePickerDialog(this, (view, h, m) -> {
                    cfg.endHour = h; cfg.endMinute = m; cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab();
                }, cfg.endHour, cfg.endMinute, false).show()), weightLp(1f, 5, 0));
        schedCard.addView(timeRow);
        spacer(schedCard, 10);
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
                cfg.toggleDayBit(bit); cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab();
            });
            dayRow.addView(dBtn, weightLp(1f, b == 0 ? 0 : 3, b == 6 ? 0 : 3));
        }
        schedCard.addView(dayRow);
        contentContainer.addView(schedCard);
        spacer(contentContainer, 14);

        // 3. SOUND, CHIME & SILENT MODE
        LinearLayout alertCard = glassCard(24, true);
        alertCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        alertCard.addView(text("Sound, Chime & Silent Mode", 15.5f, theme.textPrimary, true));
        spacer(alertCard, 10);
        alertCard.addView(toggleRow("Spoken Voice (TTS)", "Reads your message aloud", cfg.ttsEnabled, val -> {
            cfg.ttsEnabled = val; cfg.save(this); renderActiveTab();
        }));
        spacer(alertCard, 8);
        alertCard.addView(toggleRow("Gentle Chime", "Plays tone before speaking", cfg.chimeEnabled, val -> {
            cfg.chimeEnabled = val; cfg.save(this); renderActiveTab();
        }));
        spacer(alertCard, 8);
        LinearLayout ch1 = row(), ch2 = row();
        for (int i = 0; i < AppConfig.CHIME_IDS.length; i++) {
            final String sid = AppConfig.CHIME_IDS[i];
            boolean sel = sid.equals(cfg.chimeSound);
            TextView cb = text((sel ? "♪ " : "") + AppConfig.CHIME_LABELS[i], 12f,
                    sel ? theme.textPrimary : theme.textSecondary, sel);
            cb.setGravity(Gravity.CENTER);
            cb.setBackground(sel ? GlassViews.tintedPill(this, theme.accent, 16, 62, 165)
                    : GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 14 : 20, 40));
            cb.setPadding(dp(10), dp(10), dp(10), dp(10));
            cb.setOnClickListener(v -> {
                cfg.chimeSound = sid; cfg.chimeEnabled = true; cfg.save(this);
                TtsHelper.previewChime(this, sid); renderActiveTab();
            });
            if (i < 2) ch1.addView(cb, weightLp(1f, i == 0 ? 0 : 4, i == 0 ? 4 : 0));
            else ch2.addView(cb, weightLp(1f, i == 2 ? 0 : 4, i == 2 ? 4 : 0));
        }
        alertCard.addView(ch1);
        spacer(alertCard, 6);
        alertCard.addView(ch2);
        spacer(alertCard, 8);
        alertCard.addView(toggleRow("Vibration", "Gentle double-pulse feedback", cfg.vibrateEnabled, val -> {
            cfg.vibrateEnabled = val; cfg.save(this); if (val) TtsHelper.vibrate(this); renderActiveTab();
        }));
        spacer(alertCard, 10);
        String[] policies = new String[] {AppConfig.POLICY_ADAPTIVE, AppConfig.POLICY_RESPECT_DND, AppConfig.POLICY_ALWAYS};
        for (String pol : policies) {
            boolean sel = pol.equals(cfg.silentPolicy);
            LinearLayout pRow = row();
            pRow.setGravity(Gravity.CENTER_VERTICAL);
            pRow.setBackground(sel ? GlassViews.tintedPill(this, theme.accent, 16, 42, 130)
                    : GlassViews.tintedPill(this, theme.textPrimary, 16, theme.isLight ? 10 : 16, 32));
            pRow.setPadding(dp(12), dp(9), dp(12), dp(9));
            pRow.addView(text(sel ? "◉" : "○", 15f, sel ? theme.accent : theme.textMuted, true), marginRight(0, 10));
            LinearLayout pc = col();
            pc.addView(text(AppConfig.policyLabel(pol), 13f, theme.textPrimary, true));
            pc.addView(text(AppConfig.policyDesc(pol), 11f, theme.textSecondary, false));
            pRow.addView(pc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            pRow.setOnClickListener(v -> { cfg.silentPolicy = pol; cfg.save(this); renderActiveTab(); });
            alertCard.addView(pRow);
            spacer(alertCard, 6);
        }
        contentContainer.addView(alertCard);
        spacer(contentContainer, 14);

        // 4. STORAGE LOCATION (Custom Save Path for Notes & Recordings)
        LinearLayout locCard = glassCard(24, true);
        locCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        locCard.addView(text("Storage Location", 15.5f, theme.textPrimary, true));
        spacer(locCard, 3);
        locCard.addView(text("Mirror notes (notes_v1.json, HourFlow_Notes.md) and voice recordings (audio/*.m4a) to any folder on your phone.", 11.5f, theme.textSecondary, false));
        spacer(locCard, 9);

        LinearLayout pathBox = col();
        pathBox.setBackground(GlassViews.tintedPill(this, theme.accent, 14, theme.isLight ? 22 : 28, 72));
        pathBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        pathBox.addView(text(cfg.hasCustomStorage() ? "ACTIVE SAVE FOLDER" : "DEFAULT LOCATION", 9.5f, theme.textMuted, true));
        spacer(pathBox, 2);
        pathBox.addView(text(cfg.storageSummaryLabel(), 12.5f, theme.textPrimary, true));
        if (cfg.hasCustomStorage() && cfg.storageLastSyncMs > 0L) {
            String syncedAt = new SimpleDateFormat("MMM d • h:mm a", Locale.getDefault()).format(new Date(cfg.storageLastSyncMs));
            pathBox.addView(text("Last synced: " + syncedAt, 10.5f, theme.success, false));
        }
        locCard.addView(pathBox);
        spacer(locCard, 9);

        LinearLayout pickRow = row();
        pickRow.addView(actionChip("Choose Folder", theme.accent, this::launchFolderPicker), weightLp(1.1f, 0, 4));
        pickRow.addView(actionChip("Enter Path", theme.accentSecondary, this::showManualPathDialog), weightLp(1f, 4, 0));
        locCard.addView(pickRow);

        if (cfg.hasCustomStorage()) {
            spacer(locCard, 7);
            LinearLayout syncRow = row();
            syncRow.addView(actionChip("↻ Sync Now", theme.success, () -> {
                toast("Syncing notes & recordings…");
                StorageMirror.syncAllAsync(this, (ok, msg) -> handler.post(() -> {
                    cfg = AppConfig.load(MainActivity.this);
                    toast(msg);
                    if (activeTab == 2) renderActiveTab();
                }));
            }), weightLp(1f, 0, 4));
            syncRow.addView(actionChip("Reset Default", theme.textMuted, () -> {
                cfg.storageTreeUri = "";
                cfg.storageCustomPath = "";
                cfg.storageDisplayPath = "";
                cfg.storageLastSyncMs = 0L;
                cfg.save(this);
                renderActiveTab();
                toast("Switched back to app-private storage");
            }), weightLp(1f, 4, 0));
            locCard.addView(syncRow);
        }
        contentContainer.addView(locCard);
        spacer(contentContainer, 14);

        // 5. NOTES EXPORT & TRASH
        LinearLayout dataCard = glassCard(24, true);
        dataCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        dataCard.addView(text("Notes Export & Trash", 15.5f, theme.textPrimary, true));
        spacer(dataCard, 10);
        LinearLayout exRow = row();
        exRow.addView(actionChip("Export Markdown", theme.accent, () -> shareNotesExport("md")), weightLp(1f, 0, 4));
        exRow.addView(actionChip("Export CSV", theme.accentSecondary, () -> shareNotesExport("csv")), weightLp(1f, 4, 0));
        dataCard.addView(exRow);
        spacer(dataCard, 8);
        int trashCnt = NoteStore.trashCount(this);
        dataCard.addView(actionChip("🗑 Trash (" + trashCnt + " items)", theme.danger, this::showTrashDialog));
        contentContainer.addView(dataCard);
        spacer(contentContainer, 14);

        // 6. GLASSMORPHISM THEMES
        LinearLayout themeCard = glassCard(24, true);
        themeCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        themeCard.addView(text("Glassmorphism Themes", 15.5f, theme.textPrimary, true));
        spacer(themeCard, 10);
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
                    cfg.themeId = p.id; cfg.save(this); theme = p;
                    applySystemBarAppearance(); auroraBg.setTheme(theme);
                    renderNavBar(); renderActiveTab(); toast("Theme: " + p.name);
                });
                gridRow.addView(cell, weightLp(1f, j == 0 ? 0 : 6, j == 0 ? 6 : 0));
            }
            themeCard.addView(gridRow);
            spacer(themeCard, 10);
        }
        contentContainer.addView(themeCard);
        spacer(contentContainer, 14);

        // 7. WIDGET & PERMISSIONS
        LinearLayout sysCard = glassCard(24, true);
        sysCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        sysCard.addView(text("Widget & Permissions", 15.5f, theme.textPrimary, true));
        spacer(sysCard, 10);
        sysCard.addView(actionChip("Pin Home Widget", theme.accent, this::pinHomeWidget));
        spacer(sysCard, 10);
        sysCard.addView(permRow("Notifications", areNotificationsEnabled(), this::openAppNotifSettings));
        spacer(sysCard, 6);
        sysCard.addView(permRow("Exact Reminders", AlarmScheduler.canScheduleExact(this), this::openExactAlarmSettings));
        spacer(sysCard, 6);
        boolean micOk = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        sysCard.addView(permRow("Microphone (Voice Notes)", micOk, () ->
                requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM)));
        contentContainer.addView(sysCard);
        spacer(contentContainer, 12);

        TextView foot = text("HourFlow v3.1.0 • Time Reminders, Voice Notes & Tasks", 11f, theme.textMuted, false);
        foot.setGravity(Gravity.CENTER);
        contentContainer.addView(foot);
    }

    // ==================== DIALOGS & HELPERS ====================

    private void launchFolderPicker() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
            startActivityForResult(i, REQ_PICK_FOLDER);
        } catch (Throwable e) {
            toast("Folder picker unavailable on this device");
        }
    }

    private void showManualPathDialog() {
        final EditText input = new EditText(this);
        String hintPath = !cfg.storageCustomPath.isEmpty()
                ? cfg.storageCustomPath
                : "/storage/emulated/0/Documents/HourFlow";
        input.setText(hintPath);
        input.setHint("/storage/emulated/0/Documents/HourFlow");
        input.setPadding(dp(18), dp(14), dp(18), dp(14));
        new AlertDialog.Builder(this)
                .setTitle("Custom Save Path")
                .setMessage("Enter a folder path. On Android 10+, Scoped Storage usually requires selecting the folder once via 'Choose Folder'.")
                .setView(input)
                .setPositiveButton("Use Path", (d, w) -> {
                    String raw = input.getText().toString().trim();
                    if (raw.isEmpty()) {
                        toast("Enter a valid path");
                        return;
                    }
                    if (StorageMirror.testWritableDirectory(raw)) {
                        cfg.storageTreeUri = "";
                        cfg.storageCustomPath = raw;
                        cfg.storageDisplayPath = raw;
                        cfg.save(this);
                        toast("Folder saved — syncing notes…");
                        StorageMirror.syncAllAsync(this, (ok, msg) -> handler.post(() -> {
                            cfg = AppConfig.load(MainActivity.this);
                            toast(msg);
                            if (activeTab == 2) renderActiveTab();
                        }));
                        renderActiveTab();
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("Folder Access Required")
                                .setMessage("Android restricts direct writes to:\n" + raw + "\n\nTap 'Choose Folder' to grant persistent access through Android's folder picker.")
                                .setPositiveButton("Choose Folder", (dd, ww) -> launchFolderPicker())
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                })
                .setNeutralButton("Choose Folder", (d, w) -> launchFolderPicker())
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_FOLDER && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri treeUri = data.getData();
            try {
                int takeFlags = data.getFlags()
                        & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                if (takeFlags == 0) {
                    takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                }
                getContentResolver().takePersistableUriPermission(treeUri, takeFlags);
            } catch (Throwable ignored) {}

            cfg.storageTreeUri = treeUri.toString();
            cfg.storageCustomPath = "";
            cfg.storageDisplayPath = StorageMirror.readablePathFromTreeUri(treeUri);
            cfg.save(this);
            toast("Folder set! Syncing existing notes & audio…");
            StorageMirror.syncAllAsync(this, (ok, msg) -> handler.post(() -> {
                cfg = AppConfig.load(MainActivity.this);
                toast(msg);
                if (activeTab == 2) renderActiveTab();
            }));
            if (activeTab == 2) renderActiveTab();
        }
    }

    private void showTrashDialog() {
        List<NoteItem> all = NoteStore.loadAll(this);
        java.util.ArrayList<NoteItem> trashed = new java.util.ArrayList<>();
        for (NoteItem n : all) if (n.isDeleted) trashed.add(n);
        if (trashed.isEmpty()) {
            toast("Trash is empty");
            return;
        }
        String[] labels = new String[trashed.size()];
        for (int i = 0; i < trashed.size(); i++) labels[i] = trashed.get(i).displayTitle();
        new AlertDialog.Builder(this)
                .setTitle("Trash (tap to restore)")
                .setItems(labels, (d, which) -> {
                    NoteItem picked = trashed.get(which);
                    NoteStore.restore(this, picked.id);
                    AlarmScheduler.scheduleTaskAlarm(this, picked);
                    HourFlowWidgetProvider.updateAll(this);
                    renderActiveTab();
                    toast("Restored: " + picked.displayTitle());
                })
                .setPositiveButton("Empty Trash", (d, w) -> {
                    NoteStore.emptyTrash(this);
                    renderActiveTab();
                    toast("Trash emptied");
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void shareNotesExport(String ext) {
        String content = "csv".equals(ext) ? NoteStore.exportAllCsv(this) : NoteStore.exportAllMarkdown(this);
        String name = "hourflow_notes_" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + "." + ext;
        File f = NoteStore.writeExportFile(this, name, content);
        if (f == null) { toast("Export failed"); return; }
        Uri uri = ExportProvider.uriForExport(name);
        Intent s = new Intent(Intent.ACTION_SEND);
        s.setType("csv".equals(ext) ? "text/csv" : "text/markdown");
        s.putExtra(Intent.EXTRA_STREAM, uri);
        s.putExtra(Intent.EXTRA_SUBJECT, "HourFlow Notes Export");
        s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(s, "Share " + ext.toUpperCase(Locale.US)));
    }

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
                        int val = Math.max(5, Math.min(720, Integer.parseInt(input.getText().toString().trim())));
                        cfg.intervalMinutes = val;
                        cfg.save(this);
                        AlarmScheduler.scheduleNext(this);
                        renderActiveTab();
                    } catch (NumberFormatException ignored) {
                        toast("Enter a valid number");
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
                }).show();
    }

    private void pinHomeWidget() {
        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        ComponentName cn = new ComponentName(this, HourFlowWidgetProvider.class);
        if (Build.VERSION.SDK_INT >= 26 && mgr.isRequestPinAppWidgetSupported()) {
            mgr.requestPinAppWidget(cn, null, null);
        } else {
            toast("Long-press home screen → Widgets → HourFlow");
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
        if (requestCode == REQ_AUDIO_PERM && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (pendingMicCallback != null) {
                Runnable r = pendingMicCallback;
                pendingMicCallback = null;
                r.run();
            }
        } else if (requestCode == REQ_AUDIO_PERM) {
            pendingMicCallback = null;
            toast("Microphone denied — you can still type text notes & checklists");
        }
        if (activeTab == 2) renderActiveTab();
    }

    private LinearLayout miniStatCard(String label, String value, String sub, int accentColor) {
        LinearLayout c = glassCard(20, false);
        c.setPadding(dp(12), dp(11), dp(12), dp(11));
        c.addView(text(label, 9.5f, theme.textMuted, true));
        spacer(c, 2);
        c.addView(text(value, 17f, accentColor, true));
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
        tv.setBackground(GlassViews.tintedPill(this, color, 18, 50, 145));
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

    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); return l; }
    private LinearLayout col() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return tv;
    }

    private void spacer(ViewGroup p, float hDp) { p.addView(new View(this), new LinearLayout.LayoutParams(1, dp(hDp))); }
    private LinearLayout.LayoutParams weightLp(float w, float l, float r) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.leftMargin = dp(l); lp.rightMargin = dp(r); return lp;
    }
    private LinearLayout.LayoutParams marginRight(float l, float r) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(l); lp.rightMargin = dp(r); return lp;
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

    private interface BoolCallback { void onChanged(boolean value); }
}
