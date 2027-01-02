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
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.RingtoneManager;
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
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    public static final String ACTION_NEW_NOTE = "com.hourflow.app.NEW_NOTE";
    public static final String ACTION_START_RECORD = "com.hourflow.app.START_RECORD";
    public static final String ACTION_OPEN_NOTE_ID = "com.hourflow.app.OPEN_NOTE_ID";
    public static final String ACTION_OPEN_DIARY = "com.hourflow.app.OPEN_DIARY";
    public static final String EXTRA_DIARY_DATE = "extra_diary_date";
    public static final String EXTRA_DIARY_SLOT = "extra_diary_slot";

    private static final int REQ_NOTIF_PERM = 501;
    private static final int REQ_AUDIO_PERM = 502;
    private static final int REQ_PICK_FOLDER = 503;
    private static final int REQ_IMPORT_VOICE_CLIP = 504;
    private static final int REQ_PICK_CUSTOM_CHIME_FILE = 505;
    private static final int REQ_PICK_CUSTOM_CHIME_TONE = 506;

    private AppConfig cfg;
    private ThemePalette theme;

    private FrameLayout rootFrame;
    private ImageView bgImageView;
    private View bgScrimView;
    private ScrollView scrollView;
    private LinearLayout contentContainer;
    private FrameLayout navContainer;
    private View navIndicator;
    private LinearLayout navBar;

    private int activeTab = 0; // 0 = Home, 1 = Diary, 2 = Notes, 3 = Settings
    private final DiaryTabHelper.State diaryState = new DiaryTabHelper.State();
    private NoteEditorDialog activeNoteEditor;
    private DiaryEditorDialog activeDiaryEditor;
    private android.speech.SpeechRecognizer msgSpeechRecognizer;
    private int insetTop = 0;
    private int insetBottom = 0;
    private int insetIme = 0;
    private boolean navHiddenForIme = false;

    private GlassViews.CountdownRingView liveRing;
    private TextView liveStatusPill;
    private TextView livePauseLabel;
    private ImageView livePauseIcon;
    private TextView liveMessagePreview;

    private String searchQuery = "";
    private String activeFilter = "All";
    private int sortMode = 0;
    private LinearLayout notesListContainer;
    private NoteItem lastTrashed;

    private Runnable pendingMicCallback;
    private String pendingImportSlot;
    private Runnable pendingImportCallback;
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
            diaryState.fullDay = cfg.diaryDefaultFullDay;

            buildRootShell();
            setupWindow();
            applyThemeBackdrop(false);
            renderActiveTab(true);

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
            errBox.setBackgroundColor(Color.parseColor("#0B1020"));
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
                switchToTab(2);
                handler.postDelayed(() -> openNoteEditor(found, false), 240L);
            }
        } else if (ACTION_OPEN_DIARY.equals(action)) {
            String dk = intent.getStringExtra(EXTRA_DIARY_DATE);
            int slot = intent.getIntExtra(EXTRA_DIARY_SLOT, -1);
            intent.setAction(Intent.ACTION_MAIN);
            if (dk != null && dk.length() == 10) {
                diaryState.selectedDateKey = dk;
                diaryState.selectedYear = DiaryBlock.yearFromKey(dk);
            }
            diaryState.yearMode = false;
            diaryState.focusSlot = slot;
            switchToTab(1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (bgImageView == null || navContainer == null || contentContainer == null) return;
        try {
            cfg = AppConfig.load(this);
            theme = ThemePalette.byId(cfg.themeId);
            applySystemBarAppearance();
            applyThemeBackdrop(false);
            renderNavBar();
            renderActiveTab(false);
            handler.removeCallbacks(ticker);
            handler.post(ticker);
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        try { if (activeNoteEditor != null) activeNoteEditor.flushAutoSave(); } catch (Throwable ignored) {}
        try { if (activeDiaryEditor != null) activeDiaryEditor.flushAutoSave(); } catch (Throwable ignored) {}
        DiaryLockHelper.markAppPaused();
        if (msgSpeechRecognizer != null) {
            BilingualVoiceHelper.stopDictation(msgSpeechRecognizer);
            msgSpeechRecognizer = null;
        }
        super.onPause();
    }

    private void setupWindow() {
        try {
            Window w = getWindow();
            if (w == null) return;
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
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

    private void applyThemeBackdrop(boolean animate) {
        if (bgImageView == null || bgScrimView == null) return;
        if (animate) {
            bgImageView.animate().alpha(0.35f).setDuration(140L).withEndAction(() -> {
                bgImageView.setImageResource(theme.bgResId);
                bgScrimView.setBackgroundColor(theme.scrimColor);
                bgImageView.animate().alpha(1f).setDuration(260L).start();
            }).start();
        } else {
            bgImageView.setImageResource(theme.bgResId);
            bgScrimView.setBackgroundColor(theme.scrimColor);
        }
        // Subtle GPU optical blur on Android 12+ for silky Liquid Glass depth
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                bgImageView.setRenderEffect(RenderEffect.createBlurEffect(10f, 10f, Shader.TileMode.CLAMP));
            } catch (Throwable ignored) {}
        }
    }

    private void buildRootShell() {
        rootFrame = new FrameLayout(this);

        // Layer 0: High-resolution Liquid Glass Wallpaper
        bgImageView = new ImageView(this);
        bgImageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        rootFrame.addView(bgImageView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Layer 0.5: Subtle calibrated scrim ensuring crisp WCAG contrast across bright highlights
        bgScrimView = new View(this);
        rootFrame.addView(bgScrimView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Layer 1: Responsive centered scrollable content column
        scrollView = new ScrollView(this);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setClipToPadding(false);

        FrameLayout centerWrap = new FrameLayout(this);
        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        int maxColW = Math.min(getResources().getDisplayMetrics().widthPixels, dp(580));
        FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(maxColW, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.gravity = Gravity.CENTER_HORIZONTAL;
        centerWrap.addView(contentContainer, cLp);

        scrollView.addView(centerWrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rootFrame.addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Layer 2: Floating Liquid Glass Bottom Navigation Pill (with sliding active capsule)
        navContainer = new FrameLayout(this);
        int navW = Math.min(getResources().getDisplayMetrics().widthPixels - dp(40), dp(420));
        FrameLayout.LayoutParams navLp = new FrameLayout.LayoutParams(navW, dp(64));
        navLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        navLp.bottomMargin = dp(16);

        navIndicator = new View(this);
        navContainer.addView(navIndicator, new FrameLayout.LayoutParams(0, dp(50)));

        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setGravity(Gravity.CENTER_VERTICAL);
        navContainer.addView(navBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        rootFrame.addView(navContainer, navLp);

        // Full System Bars + Keyboard (IME) Inset Handling — ZERO OVERLAP!
        rootFrame.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                insetTop = sys.top;
                insetBottom = sys.bottom;
                insetIme = ime.bottom;
            } else {
                insetTop = insets.getSystemWindowInsetTop();
                insetBottom = insets.getSystemWindowInsetBottom();
                insetIme = 0;
            }
            applyInsets();
            return insets;
        });

        setContentView(rootFrame);
        applyInsets();
        renderNavBar();
    }

    private void applyInsets() {
        boolean imeOpen = insetIme > dp(80);
        int topPad = Math.max(dp(16), insetTop + dp(10));
        int bottomPad = imeOpen
                ? insetIme + dp(28)
                : Math.max(dp(106), insetBottom + dp(98));
        contentContainer.setPadding(dp(16), topPad, dp(16), bottomPad);

        FrameLayout.LayoutParams navLp = (FrameLayout.LayoutParams) navContainer.getLayoutParams();
        navLp.bottomMargin = Math.max(dp(14), insetBottom + dp(10));
        navContainer.setLayoutParams(navLp);

        // Smoothly dissolve floating nav bar when keyboard is visible so it NEVER covers inputs!
        if (imeOpen && !navHiddenForIme) {
            navHiddenForIme = true;
            navContainer.animate().alpha(0f).translationY(dp(90)).setDuration(180L)
                    .withEndAction(() -> {
                        if (navHiddenForIme) navContainer.setVisibility(View.GONE);
                    }).start();
        } else if (!imeOpen && navHiddenForIme) {
            navHiddenForIme = false;
            navContainer.setVisibility(View.VISIBLE);
            navContainer.animate().alpha(1f).translationY(0f).setDuration(240L)
                    .setInterpolator(new OvershootInterpolator(1.2f)).start();
        }
    }

    private void renderNavBar() {
        navBar.removeAllViews();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(theme.navFill);
        bg.setCornerRadius(dpf(32));
        bg.setStroke(Math.max(1, dp(1.1f)), theme.glassBorder);
        navContainer.setBackground(bg);
        navContainer.setElevation(dpf(10));
        navBar.setPadding(dp(7), dp(7), dp(7), dp(7));

        navIndicator.setBackground(GlassViews.tintedPill(this, theme.accent, 25,
                theme.isLight ? 44 : 56, 130));

        final String[] labels = new String[] {"Home", "Diary", "Notes", "Settings"};
        final int[] iconRes = new int[] {
                R.drawable.ic_nav_home,
                R.drawable.ic_nav_diary,
                R.drawable.ic_nav_notes,
                R.drawable.ic_nav_settings
        };

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean selected = (activeTab == i);
            LinearLayout item = col();
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(2), dp(4), dp(2), dp(4));

            ImageView iv = GlassViews.icon(this, iconRes[i],
                    selected ? theme.accent : theme.textMuted, 19);
            item.addView(iv);

            TextView lb = text(labels[i], 10f,
                    selected ? theme.textPrimary : theme.textMuted, selected);
            lb.setGravity(Gravity.CENTER);
            lb.setMaxLines(1);
            lb.setPadding(0, dp(2), 0, 0);
            item.addView(lb);

            item.setOnClickListener(v -> {
                if (activeTab != idx) switchToTab(idx);
            });
            GlassViews.attachPressScale(item);
            navBar.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }

        // Glide indicator pill smoothly to active tab
        navContainer.post(() -> {
            int innerW = navContainer.getWidth() - dp(14);
            if (innerW <= 0) return;
            int tabW = innerW / 4;
            FrameLayout.LayoutParams ilp = (FrameLayout.LayoutParams) navIndicator.getLayoutParams();
            ilp.width = tabW;
            ilp.height = dp(50);
            ilp.topMargin = dp(7);
            ilp.leftMargin = dp(7);
            navIndicator.setLayoutParams(ilp);
            navIndicator.animate()
                    .translationX(tabW * activeTab)
                    .setDuration(260L)
                    .setInterpolator(new OvershootInterpolator(1.05f))
                    .start();
        });
    }

    private void switchToTab(int idx) {
        activeTab = idx;
        renderNavBar();
        contentContainer.animate().alpha(0f).translationY(dp(10)).setDuration(110L).withEndAction(() -> {
            renderActiveTab(true);
            scrollView.scrollTo(0, 0);
            contentContainer.setAlpha(1f);
            contentContainer.setTranslationY(0f);
        }).start();
    }

    private void renderActiveTab(boolean animate) {
        contentContainer.removeAllViews();
        liveRing = null;
        liveStatusPill = null;
        livePauseLabel = null;
        livePauseIcon = null;
        liveMessagePreview = null;
        notesListContainer = null;

        if (activeTab == 0) {
            buildHomeTab(animate);
        } else if (activeTab == 1) {
            DiaryTabHelper.render(this, contentContainer, cfg, theme, diaryState, animate,
                    new DiaryTabHelper.Host() {
                        @Override public void onRefreshDiary() { renderActiveTab(false); }
                        @Override public boolean hasMicPermission() {
                            return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
                        }
                        @Override public void onRequestMicPermission(Runnable onGranted) {
                            pendingMicCallback = onGranted;
                            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM);
                        }
                        @Override public ScrollView getScrollView() { return scrollView; }
                        @Override public void onDiaryEditorOpened(DiaryEditorDialog ed) { activeDiaryEditor = ed; }
                    });
        } else if (activeTab == 2) {
            buildNotesTab(animate);
        } else {
            buildSettingsTab(animate);
        }
    }

    // ==================== TAB 0: HOME ====================

    private void buildHomeTab(boolean animate) {
        long now = System.currentTimeMillis();
        boolean paused = cfg.isPaused(now);
        int animIdx = 0;

        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = col();
        titleCol.addView(text(greetingText(), 13f, theme.textSecondary, false));
        TextView brand = text("HourFlow", 29f, theme.textPrimary, true);
        brand.setLetterSpacing(-0.02f);
        titleCol.addView(brand);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        liveStatusPill = text(paused ? "PAUSED" : "ACTIVE", 11f,
                paused ? theme.warning : theme.success, true);
        liveStatusPill.setBackground(GlassViews.tintedPill(this,
                paused ? theme.warning : theme.success, 20, 46, 140));
        liveStatusPill.setPadding(dp(13), dp(7), dp(13), dp(7));
        liveStatusPill.setOnClickListener(v -> showPauseSheet());
        GlassViews.attachPressScale(liveStatusPill);
        header.addView(liveStatusPill);
        contentContainer.addView(header);
        if (animate) GlassViews.animateEntrance(header, animIdx++);
        spacer(contentContainer, 14);

        // Hero Liquid Glass Card
        LinearLayout hero = glassCard(28, true);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(dp(16), dp(18), dp(16), dp(18));

        liveRing = new GlassViews.CountdownRingView(this);
        int ringPx = GlassViews.responsiveRingSizePx(this);
        hero.addView(liveRing, new LinearLayout.LayoutParams(ringPx, ringPx));
        refreshCountdownUI();
        spacer(hero, 14);

        // Spoken Quote Preview
        long nextMs = cfg.nextAlarmMs > now ? cfg.nextAlarmMs : AlarmScheduler.computeNextTriggerMs(cfg, now);
        LinearLayout quoteBox = col();
        quoteBox.setGravity(Gravity.CENTER_HORIZONTAL);
        quoteBox.setBackground(GlassViews.inputSurface(this, theme, 18));
        quoteBox.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout qHdr = row();
        qHdr.setGravity(Gravity.CENTER_VERTICAL);
        qHdr.addView(GlassViews.icon(this, R.drawable.ic_volume, theme.accent, 14), marginRight(0, 6));
        String qLabelText = AppConfig.VOICE_MODE_CLOCK_PACK.equals(cfg.voiceMode) ? "VOICE • MY HOURLY CLIPS"
                : AppConfig.VOICE_MODE_PHRASE_TIME.equals(cfg.voiceMode) ? "VOICE • MY CLIP + TIME"
                : "SPOKEN ANNOUNCEMENT";
        TextView qLbl = text(qLabelText, 9.5f, theme.textMuted, true);
        qLbl.setLetterSpacing(0.10f);
        qHdr.addView(qLbl);
        quoteBox.addView(qHdr);
        spacer(quoteBox, 4);
        liveMessagePreview = text("\"" + cfg.buildSpeechText(nextMs, this) + "\"", 13.5f, theme.textPrimary, false);
        liveMessagePreview.setGravity(Gravity.CENTER);
        quoteBox.addView(liveMessagePreview);
        quoteBox.setOnClickListener(v -> {
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(System.currentTimeMillis(), this), true);
            toast("Playing preview…");
        });
        GlassViews.attachPressScale(quoteBox);
        hero.addView(quoteBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spacer(hero, 14);

        // Primary Action Row (vector icons + single-line labels, balanced spacing)
        LinearLayout actionRow = row();
        LinearLayout speakBtn = solidIconBtn(R.drawable.ic_play, "Speak");
        speakBtn.setOnClickListener(v -> {
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(System.currentTimeMillis(), this), true);
            toast("Announcing current time…");
        });
        actionRow.addView(speakBtn, weightLp(1.1f, 0, 4));

        LinearLayout pauseBtn = row();
        pauseBtn.setGravity(Gravity.CENTER);
        pauseBtn.setBackground(GlassViews.inputSurface(this, theme, 20));
        pauseBtn.setPadding(dp(10), dp(12), dp(10), dp(12));
        livePauseIcon = GlassViews.icon(this, paused ? R.drawable.ic_play : R.drawable.ic_pause, theme.textPrimary, 16);
        pauseBtn.addView(livePauseIcon, marginRight(0, 6));
        livePauseLabel = text(paused ? "Resume" : "Pause", 13f, theme.textPrimary, true);
        livePauseLabel.setMaxLines(1);
        pauseBtn.addView(livePauseLabel);
        pauseBtn.setOnClickListener(v -> showPauseSheet());
        GlassViews.attachPressScale(pauseBtn);
        actionRow.addView(pauseBtn, weightLp(1f, 4, 4));

        LinearLayout testBtn = glassIconBtn(R.drawable.ic_bell, "Test", theme.accent);
        testBtn.setOnClickListener(v -> {
            long cur = System.currentTimeMillis();
            String msg = cfg.buildSpeechText(cur, this);
            ReminderReceiver.showReminderNotification(this, cfg, cur, msg, true);
            TtsHelper.playAlert(this, cfg, msg, true);
            toast("Test alert & voice sent");
        });
        actionRow.addView(testBtn, weightLp(0.95f, 4, 0));

        hero.addView(actionRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        contentContainer.addView(hero);
        if (animate) GlassViews.animateEntrance(hero, animIdx++);
        spacer(contentContainer, 12);

        // Quick Capture Row
        LinearLayout capRow = row();
        LinearLayout qNote = glassIconBtn(R.drawable.ic_plus, "Quick Note", theme.accent);
        qNote.setOnClickListener(v -> openNoteEditor(null, false));
        capRow.addView(qNote, weightLp(1f, 0, 5));

        LinearLayout qRec = glassIconBtn(R.drawable.ic_mic, "Record Voice", theme.danger);
        qRec.setOnClickListener(v -> openNoteEditor(null, true));
        capRow.addView(qRec, weightLp(1f, 5, 0));
        contentContainer.addView(capRow);
        if (animate) GlassViews.animateEntrance(capRow, animIdx++);
        spacer(contentContainer, 12);

        // 3-Stat Strip
        int openTasks = NoteStore.openTaskCount(this);
        LinearLayout statRow = row();
        statRow.addView(miniStatCard("FREQUENCY", cfg.formattedInterval(),
                cfg.alignToHour ? "clock-aligned" : "rolling", theme.accent), weightLp(1f, 0, 4));
        LinearLayout taskStat = miniStatCard("OPEN TASKS", String.valueOf(openTasks),
                "tap to view", openTasks > 0 ? theme.warning : theme.success);
        taskStat.setOnClickListener(v -> {
            activeFilter = "Open Tasks";
            switchToTab(2);
        });
        GlassViews.attachPressScale(taskStat);
        statRow.addView(taskStat, weightLp(1f, 4, 4));
        statRow.addView(miniStatCard("VOICE", cfg.ttsEnabled ? "On" : "Off",
                cfg.chimeEnabled ? AppConfig.activeChimeLabel(cfg) : "No chime", theme.accentSecondary), weightLp(1f, 4, 0));
        contentContainer.addView(statRow);
        if (animate) GlassViews.animateEntrance(statRow, animIdx++);
        spacer(contentContainer, 12);

        // Upcoming Schedule Card
        List<Long> upcoming = AlarmScheduler.computeUpcoming(cfg, now, 4);
        LinearLayout upCard = glassCard(22, false);
        upCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        upCard.addView(text("Upcoming Announcements", 14f, theme.textPrimary, true));
        spacer(upCard, 10);
        if (upcoming.isEmpty()) {
            upCard.addView(text("Reminders paused or off.", 12.5f, theme.textSecondary, false));
        } else {
            SimpleDateFormat tf = new SimpleDateFormat("h:mm a", Locale.getDefault());
            LinearLayout cr = row();
            for (int i = 0; i < Math.min(4, upcoming.size()); i++) {
                TextView p = text(tf.format(new Date(upcoming.get(i))), 11f,
                        i == 0 ? theme.accent : theme.textPrimary, i == 0);
                p.setGravity(Gravity.CENTER);
                p.setMaxLines(1);
                p.setBackground(i == 0 ? GlassViews.tintedPill(this, theme.accent, 14, 46, 135)
                        : GlassViews.inputSurface(this, theme, 14));
                p.setPadding(dp(4), dp(9), dp(4), dp(9));
                cr.addView(p, weightLp(1f, i == 0 ? 0 : 3, i == 3 ? 0 : 3));
            }
            upCard.addView(cr);
        }
        contentContainer.addView(upCard);
        if (animate) GlassViews.animateEntrance(upCard, animIdx);
    }

    private void refreshCountdownUI() {
        if (liveRing == null) return;
        long now = System.currentTimeMillis();
        boolean paused = cfg.isPaused(now);
        if (liveStatusPill != null) {
            liveStatusPill.setText(paused ? "PAUSED" : "ACTIVE");
            liveStatusPill.setTextColor(paused ? theme.warning : theme.success);
            liveStatusPill.setBackground(GlassViews.tintedPill(this,
                    paused ? theme.warning : theme.success, 20, 46, 140));
        }
        if (livePauseLabel != null) livePauseLabel.setText(paused ? "Resume" : "Pause");
        if (livePauseIcon != null) livePauseIcon.setImageResource(paused ? R.drawable.ic_play : R.drawable.ic_pause);

        if (paused) {
            if (!cfg.remindersEnabled) {
                liveRing.update(theme, 0.10f, "OFF", "REMINDERS OFF", "Tap Resume", true);
            } else {
                long rem = Math.max(0L, cfg.pausedUntilMs - now);
                String until = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(cfg.pausedUntilMs));
                liveRing.update(theme, 0.20f, formatDuration(rem), "PAUSED UNTIL", until, true);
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

    private void buildNotesTab(boolean animate) {
        int animIdx = 0;
        LinearLayout hdr = row();
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = text("Notes & Tasks", 27f, theme.textPrimary, true);
        t.setLetterSpacing(-0.02f);
        hdr.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String[] sortNames = new String[] {"Recent", "Due Soon", "Priority"};
        LinearLayout sortBtn = glassIconBtn(R.drawable.ic_sort, sortNames[sortMode], theme.accent);
        sortBtn.setPadding(dp(11), dp(8), dp(11), dp(8));
        sortBtn.setOnClickListener(v -> {
            sortMode = (sortMode + 1) % 3;
            renderActiveTab(false);
        });
        hdr.addView(sortBtn);
        contentContainer.addView(hdr);
        if (animate) GlassViews.animateEntrance(hdr, animIdx++);
        spacer(contentContainer, 12);

        LinearLayout capRow = row();
        LinearLayout newNoteBtn = solidIconBtn(R.drawable.ic_plus, "New Note / Task");
        newNoteBtn.setOnClickListener(v -> openNoteEditor(null, false));
        capRow.addView(newNoteBtn, weightLp(1.2f, 0, 5));

        LinearLayout recBtn = glassIconBtn(R.drawable.ic_mic, "Record", theme.danger);
        recBtn.setOnClickListener(v -> openNoteEditor(null, true));
        capRow.addView(recBtn, weightLp(0.95f, 5, 0));
        contentContainer.addView(capRow);
        if (animate) GlassViews.animateEntrance(capRow, animIdx++);
        spacer(contentContainer, 12);

        // Search input with vector icon
        LinearLayout searchWrap = row();
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setBackground(GlassViews.inputSurface(this, theme, 18));
        searchWrap.setPadding(dp(12), dp(2), dp(12), dp(2));
        searchWrap.addView(GlassViews.icon(this, R.drawable.ic_search, theme.textMuted, 18), marginRight(0, 8));
        final EditText search = new EditText(this);
        search.setHint("Search notes, transcripts, projects…");
        search.setText(searchQuery);
        search.setHintTextColor(theme.textMuted);
        search.setTextColor(theme.textPrimary);
        search.setTextSize(14f);
        search.setSingleLine(true);
        search.setBackground(null);
        search.setPadding(0, dp(10), 0, dp(10));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s.toString();
                refreshNotesList();
            }
        });
        searchWrap.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        contentContainer.addView(searchWrap);
        if (animate) GlassViews.animateEntrance(searchWrap, animIdx++);
        spacer(contentContainer, 10);

        // Filter Chips
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = row();
        String[] filters = new String[] {"All", "Open Tasks", "Overdue", "High", "Audio", "Today", "Done", "Archived"};
        for (String f : filters) {
            boolean sel = f.equals(activeFilter);
            TextView c = text(f, 12f, sel ? theme.onAccent : theme.textSecondary, sel);
            c.setMaxLines(1);
            c.setBackground(sel ? GlassViews.accentPill(this, theme, 18) : GlassViews.inputSurface(this, theme, 18));
            c.setPadding(dp(14), dp(8), dp(14), dp(8));
            c.setOnClickListener(v -> { activeFilter = f; renderActiveTab(false); });
            GlassViews.attachPressScale(c);
            chips.addView(c, marginRight(0, 7));
        }
        hsv.addView(chips);
        contentContainer.addView(hsv);
        spacer(contentContainer, 12);

        if (lastTrashed != null) {
            LinearLayout undoBar = row();
            undoBar.setGravity(Gravity.CENTER_VERTICAL);
            undoBar.setBackground(GlassViews.tintedPill(this, theme.warning, 16, 48, 140));
            undoBar.setPadding(dp(14), dp(10), dp(14), dp(10));
            TextView msg = text("Moved to Trash: " + lastTrashed.displayTitle(), 12.5f, theme.textPrimary, false);
            msg.setMaxLines(1);
            msg.setEllipsize(TextUtils.TruncateAt.END);
            undoBar.addView(msg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView undoBtn = text("UNDO", 12.5f, theme.accent, true);
            undoBtn.setPadding(dp(10), 0, 0, 0);
            undoBtn.setOnClickListener(v -> {
                NoteStore.restore(this, lastTrashed.id);
                AlarmScheduler.scheduleTaskAlarm(this, lastTrashed);
                lastTrashed = null;
                HourFlowWidgetProvider.updateAll(this);
                renderActiveTab(false);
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
            empty.setPadding(dp(22), dp(28), dp(22), dp(28));
            empty.addView(GlassViews.icon(this, R.drawable.ic_nav_notes, theme.accent, 34));
            spacer(empty, 10);
            empty.addView(text("No notes or tasks yet", 15.5f, theme.textPrimary, true));
            spacer(empty, 4);
            TextView sub = text("Tap New Note / Task or Record above to capture ideas, voice memos, or action items.",
                    12.5f, theme.textSecondary, false);
            sub.setGravity(Gravity.CENTER);
            empty.addView(sub);
            notesListContainer.addView(empty);
            return;
        }

        long now = System.currentTimeMillis();
        for (int i = 0; i < items.size(); i++) {
            LinearLayout c = noteCard(items.get(i), now);
            notesListContainer.addView(c);
            GlassViews.animateEntrance(c, Math.min(i, 6));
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
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(4), dp(46));
        bLp.rightMargin = dp(10);
        card.addView(bar, bLp);

        if (n.isTask) {
            boolean done = NoteItem.STATUS_DONE.equals(n.status);
            ImageView chk = GlassViews.icon(this,
                    done ? R.drawable.ic_check_circle : R.drawable.ic_circle_empty,
                    done ? theme.success : theme.textSecondary, 22);
            chk.setPadding(dp(4), dp(8), dp(10), dp(8));
            chk.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(38)));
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
        if (n.isPinned) {
            top.addView(GlassViews.icon(this, R.drawable.ic_pin_filled, theme.warning, 14), marginRight(0, 5));
        }
        TextView title = text(n.displayTitle(), 14.5f,
                (n.isTask && NoteItem.STATUS_DONE.equals(n.status)) ? theme.textMuted : theme.textPrimary, true);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (n.hasAudio()) {
            LinearLayout ac = row();
            ac.setGravity(Gravity.CENTER_VERTICAL);
            ac.setBackground(GlassViews.tintedPill(this, theme.danger, 12, 36, 110));
            ac.setPadding(dp(7), dp(3), dp(7), dp(3));
            ac.addView(GlassViews.icon(this, R.drawable.ic_music, theme.danger, 11), marginRight(0, 4));
            ac.addView(text(NoteItem.formatDuration(n.audioDurationMs), 10.5f, theme.danger, true));
            LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            acLp.leftMargin = dp(6);
            top.addView(ac, acLp);
        }
        mid.addView(top);

        String preview = !n.body.isEmpty() ? n.body : n.transcript;
        if (preview != null && !preview.trim().isEmpty()) {
            spacer(mid, 3);
            TextView pv = text(preview.trim(), 12.5f, theme.textSecondary, false);
            pv.setMaxLines(2);
            pv.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(pv);
        }
        if (n.originalTeluguText != null && !n.originalTeluguText.trim().isEmpty()) {
            spacer(mid, 2);
            TextView tePv = text("TE: " + n.originalTeluguText.trim(), 10.5f, theme.textMuted, false);
            tePv.setTypeface(Typeface.create("sans-serif", Typeface.ITALIC));
            tePv.setMaxLines(1);
            tePv.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(tePv);
        }

        spacer(mid, 5);
        LinearLayout meta = row();
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView cat = text(n.category, 11f, NoteItem.categoryColor(n.category), true);
        cat.setMaxLines(1);
        meta.addView(cat, marginRight(0, 8));
        if (!n.project.isEmpty()) {
            TextView pr = text("• " + n.project, 11f, theme.textMuted, false);
            pr.setMaxLines(1);
            pr.setEllipsize(TextUtils.TruncateAt.END);
            meta.addView(pr, marginRight(0, 8));
        }
        if (n.dueAtMs > 0L) {
            boolean over = n.isOverdue(now);
            TextView dv = text(NoteItem.formatShortDue(n.dueAtMs), 11f,
                    over ? theme.danger : theme.textMuted, over);
            dv.setMaxLines(1);
            meta.addView(dv);
        }
        mid.addView(meta);
        card.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        card.setOnClickListener(v -> openNoteEditor(n, false));
        GlassViews.attachPressScale(card);
        return card;
    }

    private void openNoteEditor(NoteItem existing, boolean autoRecord) {
        NoteEditorDialog ed = new NoteEditorDialog(this, theme, existing, autoRecord, new NoteEditorDialog.Callbacks() {
            @Override public void onSaved(NoteItem item) {
                activeNoteEditor = null;
                if (activeTab == 2) refreshNotesList();
                else renderActiveTab(false);
            }
            @Override public void onDeleted(NoteItem item) {
                activeNoteEditor = null;
                lastTrashed = item;
                HourFlowWidgetProvider.updateAll(MainActivity.this);
                renderActiveTab(false);
                handler.postDelayed(() -> lastTrashed = null, 8000L);
            }
            @Override public void onRequestMicPermission(Runnable onGranted) {
                pendingMicCallback = onGranted;
                requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM);
            }
            @Override public boolean hasMicPermission() {
                return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            }
        });
        activeNoteEditor = ed;
        ed.show();
    }

    // ==================== TAB 2: SETTINGS ====================

    private void buildSettingsTab(boolean animate) {
        int animIdx = 0;
        TextView h = text("Settings", 27f, theme.textPrimary, true);
        h.setLetterSpacing(-0.02f);
        contentContainer.addView(h);
        spacer(contentContainer, 14);

        // 1. THEME STUDIO (FRONT & CENTER — actual Liquid Glass wallpaper previews!)
        LinearLayout themeCard = glassCard(24, true);
        themeCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        themeCard.addView(text("Liquid Glass Themes", 16f, theme.textPrimary, true));
        spacer(themeCard, 3);
        themeCard.addView(text("Tap any wallpaper theme to transform HourFlow live.", 12f, theme.textSecondary, false));
        spacer(themeCard, 12);

        for (int i = 0; i < ThemePalette.ALL.length; i += 2) {
            LinearLayout gridRow = row();
            for (int j = 0; j < 2 && (i + j) < ThemePalette.ALL.length; j++) {
                final ThemePalette p = ThemePalette.ALL[i + j];
                boolean selected = p.id.equals(theme.id);
                FrameLayout swatch = new FrameLayout(this);
                GradientDrawable border = new GradientDrawable();
                border.setCornerRadius(dpf(18));
                border.setColor(p.bgBase);
                border.setStroke(dp(selected ? 2.5f : 1.0f), selected ? p.accent : theme.glassBorder);
                swatch.setBackground(border);
                swatch.setClipToOutline(true);

                ImageView img = new ImageView(this);
                img.setImageResource(p.bgResId);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                swatch.addView(img, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(88)));

                View sc = new View(this);
                sc.setBackgroundColor(p.isLight ? 0x38FFFFFF : 0x52000000);
                swatch.addView(sc, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(88)));

                LinearLayout overlay = col();
                overlay.setGravity(Gravity.BOTTOM);
                overlay.setPadding(dp(10), dp(10), dp(10), dp(9));
                TextView nm = text(p.name, 12.5f, p.textPrimary, true);
                nm.setMaxLines(1);
                overlay.addView(nm);
                TextView tg = text(p.tagline, 10f, p.textSecondary, false);
                tg.setMaxLines(1);
                overlay.addView(tg);
                swatch.addView(overlay, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(88)));

                if (selected) {
                    ImageView check = GlassViews.icon(this, R.drawable.ic_check_circle, p.accent, 20);
                    FrameLayout.LayoutParams chLp = new FrameLayout.LayoutParams(dp(20), dp(20));
                    chLp.gravity = Gravity.TOP | Gravity.END;
                    chLp.setMargins(0, dp(8), dp(8), 0);
                    swatch.addView(check, chLp);
                }

                swatch.setOnClickListener(v -> {
                    cfg.themeId = p.id;
                    cfg.save(this);
                    theme = p;
                    applySystemBarAppearance();
                    applyThemeBackdrop(true);
                    renderNavBar();
                    renderActiveTab(false);
                    toast("Theme: " + p.name);
                });
                GlassViews.attachPressScale(swatch);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(88), 1f);
                slp.leftMargin = dp(j == 0 ? 0 : 5);
                slp.rightMargin = dp(j == 0 ? 5 : 0);
                gridRow.addView(swatch, slp);
            }
            themeCard.addView(gridRow);
            if (i + 2 < ThemePalette.ALL.length) spacer(themeCard, 10);
        }
        contentContainer.addView(themeCard);
        if (animate) GlassViews.animateEntrance(themeCard, animIdx++);
        spacer(contentContainer, 14);

        // 2. CUSTOM SPOKEN MESSAGE
        LinearLayout msgCard = glassCard(24, true);
        msgCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        msgCard.addView(text("What Should I Say?", 16f, theme.textPrimary, true));
        spacer(msgCard, 3);
        msgCard.addView(text("Use {time}, {hour}, {day}, {task_count}, or {top_task}.", 12f, theme.textSecondary, false));
        spacer(msgCard, 10);

        final EditText msgInput = new EditText(this);
        msgInput.setText(cfg.ttsTemplate);
        msgInput.setHint("e.g. It is {time}. {task_count}.");
        msgInput.setHintTextColor(theme.textMuted);
        msgInput.setTextColor(theme.textPrimary);
        msgInput.setTextSize(14f);
        msgInput.setMinLines(2);
        msgInput.setGravity(Gravity.TOP | Gravity.START);
        msgInput.setBackground(GlassViews.inputSurface(this, theme, 16));
        msgInput.setPadding(dp(14), dp(12), dp(14), dp(12));
        msgCard.addView(msgInput);
        spacer(msgCard, 8);

        final long previewMs = cfg.nextAlarmMs > System.currentTimeMillis()
                ? cfg.nextAlarmMs
                : AlarmScheduler.computeNextTriggerMs(cfg, System.currentTimeMillis());
        final TextView livePreview = text("Will say: \"" + cfg.buildSpeechText(previewMs, this) + "\"",
                12.5f, theme.accent, true);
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

        HorizontalScrollView thsv = new HorizontalScrollView(this);
        thsv.setHorizontalScrollBarEnabled(false);
        LinearLayout tokRow = row();
        String[] tokens = new String[] {"{time}", "{hour}", "{day}", "{task_count}", "{top_task}"};
        for (String tok : tokens) {
            TextView tc = text("+ " + tok, 11.5f, theme.accent, true);
            tc.setMaxLines(1);
            tc.setBackground(GlassViews.tintedPill(this, theme.accent, 14, 38, 105));
            tc.setPadding(dp(12), dp(7), dp(12), dp(7));
            tc.setOnClickListener(v -> {
                int pos = Math.max(0, msgInput.getSelectionStart());
                String cur = msgInput.getText().toString();
                String next = cur.substring(0, pos) + (pos > 0 && cur.charAt(pos - 1) != ' ' ? " " : "")
                        + tok + cur.substring(pos);
                msgInput.setText(next);
                msgInput.setSelection(Math.min(next.length(), pos + tok.length() + 1));
            });
            GlassViews.attachPressScale(tc);
            tokRow.addView(tc, marginRight(0, 6));
        }
        thsv.addView(tokRow);
        msgCard.addView(thsv);
        spacer(msgCard, 8);
        LinearLayout dictMsgBtn = glassIconBtn(R.drawable.ic_mic, "Dictate Message (EN / TE → English)", theme.accent);
        dictMsgBtn.setOnClickListener(v -> {
            Runnable go = () -> {
                if (msgSpeechRecognizer != null) {
                    BilingualVoiceHelper.stopDictation(msgSpeechRecognizer);
                    msgSpeechRecognizer = null;
                    ((TextView) dictMsgBtn.getChildAt(1)).setText("Dictate Message (EN / TE → English)");
                    return;
                }
                msgSpeechRecognizer = BilingualVoiceHelper.startLiveDictation(
                        this, cfg, cfg.dictationLangDefault,
                        status -> ((TextView) dictMsgBtn.getChildAt(1)).setText(status),
                        res -> {
                            msgSpeechRecognizer = null;
                            ((TextView) dictMsgBtn.getChildAt(1)).setText("Dictate Message (EN / TE → English)");
                            if (!res.ok) {
                                toast(res.errorMessage.isEmpty() ? "Voice input unavailable" : res.errorMessage);
                                return;
                            }
                            msgInput.setText(res.englishText);
                            msgInput.setSelection(res.englishText.length());
                            toast("Updated message in English");
                        });
            };
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                pendingMicCallback = go;
                requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM);
            } else {
                go.run();
            }
        });
        msgCard.addView(dictMsgBtn);
        spacer(msgCard, 10);

        LinearLayout hearBtn = solidIconBtn(R.drawable.ic_play, "Hear Preview");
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
            pill.setMaxLines(1);
            pill.setBackground(sel ? GlassViews.accentPill(this, theme, 16) : GlassViews.inputSurface(this, theme, 16));
            pill.setPadding(dp(6), dp(9), dp(6), dp(9));
            pill.setOnClickListener(v -> { cfg.ttsRate = r; cfg.save(this); renderActiveTab(false); });
            GlassViews.attachPressScale(pill);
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
            pill.setMaxLines(1);
            pill.setBackground(sel ? GlassViews.accentPill(this, theme, 16) : GlassViews.inputSurface(this, theme, 16));
            pill.setPadding(dp(6), dp(9), dp(6), dp(9));
            pill.setOnClickListener(v -> { cfg.ttsPitch = pt; cfg.save(this); renderActiveTab(false); });
            GlassViews.attachPressScale(pill);
            ptRow.addView(pill, weightLp(1f, i == 0 ? 0 : 4, i == pitches.length - 1 ? 0 : 4));
        }
        msgCard.addView(ptRow);
        contentContainer.addView(msgCard);
        if (animate) GlassViews.animateEntrance(msgCard, animIdx++);
        spacer(contentContainer, 14);

        // 3. FREQUENCY & ACTIVE HOURS
        LinearLayout schedCard = glassCard(24, true);
        schedCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        schedCard.addView(text("Frequency & Active Hours", 16f, theme.textPrimary, true));
        spacer(schedCard, 10);
        int[] intervals = new int[] {15, 30, 45, 60, 90, 120};
        LinearLayout ivRow = row();
        for (int i = 0; i < intervals.length; i++) {
            final int mins = intervals[i];
            boolean sel = (cfg.intervalMinutes == mins);
            TextView pill = text(mins >= 60 ? (mins % 60 == 0 ? (mins / 60) + "h" : "1.5h") : mins + "m",
                    12f, sel ? theme.onAccent : theme.textPrimary, true);
            pill.setGravity(Gravity.CENTER);
            pill.setMaxLines(1);
            pill.setBackground(sel ? GlassViews.accentPill(this, theme, 16) : GlassViews.inputSurface(this, theme, 16));
            pill.setPadding(dp(4), dp(9), dp(4), dp(9));
            pill.setOnClickListener(v -> {
                cfg.intervalMinutes = mins; cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab(false);
            });
            GlassViews.attachPressScale(pill);
            ivRow.addView(pill, weightLp(1f, i == 0 ? 0 : 3, i == intervals.length - 1 ? 0 : 3));
        }
        schedCard.addView(ivRow);
        spacer(schedCard, 8);
        LinearLayout customBtn = glassIconBtn(R.drawable.ic_nav_settings, "Custom (" + cfg.formattedInterval() + ")", theme.accent);
        customBtn.setOnClickListener(v -> showCustomIntervalDialog());
        schedCard.addView(customBtn);
        spacer(schedCard, 10);
        schedCard.addView(toggleRow("Align to clock hour", "e.g. 9:00, 10:00, 11:00", cfg.alignToHour, val -> {
            cfg.alignToHour = val; cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab(false);
        }));
        spacer(schedCard, 10);
        LinearLayout timeRow = row();
        timeRow.addView(timePickerTile("START TIME", cfg.formattedStart(), () ->
                new TimePickerDialog(this, (view, hr, m) -> {
                    cfg.startHour = hr; cfg.startMinute = m; cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab(false);
                }, cfg.startHour, cfg.startMinute, false).show()), weightLp(1f, 0, 5));
        timeRow.addView(timePickerTile("QUIET HOURS START", cfg.formattedEnd(), () ->
                new TimePickerDialog(this, (view, hr, m) -> {
                    cfg.endHour = hr; cfg.endMinute = m; cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab(false);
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
            dBtn.setBackground(active ? GlassViews.accentPill(this, theme, 18) : GlassViews.inputSurface(this, theme, 18));
            dBtn.setPadding(0, dp(10), 0, dp(10));
            dBtn.setOnClickListener(v -> {
                cfg.toggleDayBit(bit); cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab(false);
            });
            GlassViews.attachPressScale(dBtn);
            dayRow.addView(dBtn, weightLp(1f, b == 0 ? 0 : 3, b == 6 ? 0 : 3));
        }
        schedCard.addView(dayRow);
        contentContainer.addView(schedCard);
        if (animate) GlassViews.animateEntrance(schedCard, animIdx++);
        spacer(contentContainer, 14);

        // 3.5 PERSONAL VOICE STUDIO (Proposal 4 — Record your real voice!)
        LinearLayout vsCard = glassCard(24, true);
        vsCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        vsCard.addView(text("Personal Voice Studio", 16f, theme.textPrimary, true));
        spacer(vsCard, 3);
        vsCard.addView(text("Use your own real voice (or import audio clips) for warm, natural reminders — 100% offline.", 12f, theme.textSecondary, false));
        spacer(vsCard, 10);

        String[] vModes = new String[] {
                AppConfig.VOICE_MODE_TTS,
                AppConfig.VOICE_MODE_PHRASE_TIME,
                AppConfig.VOICE_MODE_CLOCK_PACK
        };
        for (String vm : vModes) {
            boolean sel = vm.equals(cfg.voiceMode);
            LinearLayout vmRow = row();
            vmRow.setGravity(Gravity.CENTER_VERTICAL);
            vmRow.setBackground(sel ? GlassViews.tintedPill(this, theme.accent, 16, 46, 140)
                    : GlassViews.inputSurface(this, theme, 16));
            vmRow.setPadding(dp(12), dp(10), dp(12), dp(10));
            vmRow.addView(GlassViews.icon(this, sel ? R.drawable.ic_check_circle : R.drawable.ic_circle_empty,
                    sel ? theme.accent : theme.textMuted, 20), marginRight(0, 10));
            LinearLayout vc = col();
            vc.addView(text(AppConfig.voiceModeLabel(vm), 13f, theme.textPrimary, true));
            vc.addView(text(AppConfig.voiceModeDesc(vm), 11.5f, theme.textSecondary, false));
            vmRow.addView(vc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            vmRow.setOnClickListener(v -> {
                cfg.voiceMode = vm;
                cfg.save(this);
                renderActiveTab(false);
            });
            GlassViews.attachPressScale(vmRow);
            vsCard.addView(vmRow);
            spacer(vsCard, 6);
        }
        spacer(vsCard, 6);

        int recCount = VoiceStudioStore.countRecordedInWindow(this, cfg);
        int totHrs = VoiceStudioStore.totalWindowHours(cfg);
        boolean hasDef = VoiceStudioStore.hasPhrase(this);
        String packStatus = recCount + "/" + totHrs + " hourly clips"
                + (hasDef ? "  •  Default clip ready" : "  •  No default clip yet");
        vsCard.addView(text(packStatus, 11.5f, theme.accent, true));
        spacer(vsCard, 8);

        LinearLayout vsBtns = row();
        LinearLayout openStudio = solidIconBtn(R.drawable.ic_mic, "Open Voice Studio");
        openStudio.setOnClickListener(v -> openVoiceStudio());
        vsBtns.addView(openStudio, weightLp(1.25f, 0, 4));
        LinearLayout prevStudio = glassIconBtn(R.drawable.ic_play, "Preview", theme.accent);
        prevStudio.setOnClickListener(v -> {
            long cur = System.currentTimeMillis();
            TtsHelper.playAlert(this, cfg, cfg.buildSpeechText(cur, this), cur, true);
            toast("Playing " + AppConfig.voiceModeLabel(cfg.voiceMode) + "…");
        });
        vsBtns.addView(prevStudio, weightLp(0.85f, 4, 0));
        vsCard.addView(vsBtns);

        contentContainer.addView(vsCard);
        if (animate) GlassViews.animateEntrance(vsCard, animIdx++);
        spacer(contentContainer, 14);

        // 4. SOUND, CHIME & SILENT MODE
        LinearLayout alertCard = glassCard(24, true);
        alertCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        alertCard.addView(text("Sound, Chime & Silent Mode", 16f, theme.textPrimary, true));
        spacer(alertCard, 10);
        alertCard.addView(toggleRow("Spoken Voice (TTS)", "Reads your message aloud", cfg.ttsEnabled, val -> {
            cfg.ttsEnabled = val; cfg.save(this); renderActiveTab(false);
        }));
        spacer(alertCard, 8);
        alertCard.addView(toggleRow("Gentle Chime", "Plays tone before speaking", cfg.chimeEnabled, val -> {
            cfg.chimeEnabled = val; cfg.save(this); renderActiveTab(false);
        }));
        spacer(alertCard, 8);
        LinearLayout ch1 = row(), ch2 = row();
        for (int i = 0; i < AppConfig.CHIME_IDS.length; i++) {
            final String sid = AppConfig.CHIME_IDS[i];
            boolean sel = sid.equals(cfg.chimeSound);
            LinearLayout cb = sel ? glassIconBtn(R.drawable.ic_music, AppConfig.CHIME_LABELS[i], theme.accent)
                    : glassIconBtn(R.drawable.ic_music, AppConfig.CHIME_LABELS[i], theme.textSecondary);
            if (!sel) cb.setBackground(GlassViews.inputSurface(this, theme, 16));
            cb.setOnClickListener(v -> {
                cfg.chimeSound = sid; cfg.chimeEnabled = true; cfg.save(this);
                TtsHelper.previewChime(this, sid); renderActiveTab(false);
            });
            if (i < 2) ch1.addView(cb, weightLp(1f, i == 0 ? 0 : 4, i == 0 ? 4 : 0));
            else ch2.addView(cb, weightLp(1f, i == 2 ? 0 : 4, i == 2 ? 4 : 0));
        }
        alertCard.addView(ch1);
        spacer(alertCard, 6);
        alertCard.addView(ch2);
        spacer(alertCard, 10);

        // Custom Chime from Phone (Audio file or Android system tone)
        boolean hasCustom = CustomChimeHelper.hasCustomChime(this, cfg);
        boolean customSel = AppConfig.CHIME_CUSTOM.equals(cfg.chimeSound) && hasCustom;
        LinearLayout customBox = col();
        customBox.setBackground(customSel
                ? GlassViews.tintedPill(this, theme.accent, 18, 44, 150)
                : GlassViews.inputSurface(this, theme, 18));
        customBox.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout cTop = row();
        cTop.setGravity(Gravity.CENTER_VERTICAL);
        cTop.addView(GlassViews.icon(this, R.drawable.ic_music, customSel ? theme.accent : theme.textSecondary, 18), marginRight(0, 8));
        LinearLayout cText = col();
        String cTitle = hasCustom
                ? (cfg.customChimeName != null && !cfg.customChimeName.isEmpty() ? cfg.customChimeName : "Custom Chime")
                : "Custom Chime from Phone";
        String cSub = hasCustom
                ? ((cfg.customChimeUri != null && !cfg.customChimeUri.isEmpty())
                    ? (customSel ? "Active • Phone tone (max 12s)" : "Phone tone • Tap to use")
                    : (customSel ? "Active • Saved offline (max 12s)" : "Saved audio file • Tap to use"))
                : "Choose an MP3/WAV/M4A file or a built-in phone tone";
        cText.addView(text(cTitle, 13f, theme.textPrimary, true));
        cText.addView(text(cSub, 11f, theme.textSecondary, false));
        cTop.addView(cText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (hasCustom) {
            LinearLayout playC = glassIconBtn(R.drawable.ic_play, "Play", customSel ? theme.accent : theme.textPrimary);
            playC.setPadding(dp(10), dp(6), dp(10), dp(6));
            playC.setOnClickListener(v -> {
                AppConfig prev = new AppConfig();
                prev.chimeSound = AppConfig.CHIME_CUSTOM;
                prev.customChimeUri = cfg.customChimeUri;
                TtsHelper.previewChime(this, prev);
            });
            cTop.addView(playC, marginRight(4, 4));
            LinearLayout delC = glassIconBtn(R.drawable.ic_trash, "", theme.danger);
            delC.setPadding(dp(8), dp(6), dp(8), dp(6));
            delC.setOnClickListener(v -> {
                CustomChimeHelper.deleteSavedFile(this);
                cfg.customChimeName = "";
                cfg.customChimeUri = "";
                if (AppConfig.CHIME_CUSTOM.equals(cfg.chimeSound)) cfg.chimeSound = "crystal";
                cfg.save(this);
                toast("Custom chime removed");
                renderActiveTab(false);
            });
            cTop.addView(delC);
            cTop.setOnClickListener(v -> {
                cfg.chimeSound = AppConfig.CHIME_CUSTOM;
                cfg.chimeEnabled = true;
                cfg.save(this);
                TtsHelper.previewChime(this, cfg);
                renderActiveTab(false);
            });
        }
        customBox.addView(cTop);
        spacer(customBox, 8);
        LinearLayout cBtns = row();
        LinearLayout pickFileBtn = glassIconBtn(R.drawable.ic_folder, "Audio File", theme.accent);
        pickFileBtn.setOnClickListener(v -> launchCustomChimeFilePicker());
        LinearLayout pickToneBtn = glassIconBtn(R.drawable.ic_bell, "Phone Tone", theme.accentSecondary);
        pickToneBtn.setOnClickListener(v -> launchCustomChimeTonePicker());
        cBtns.addView(pickFileBtn, weightLp(1f, 0, 4));
        cBtns.addView(pickToneBtn, weightLp(1f, 4, 0));
        customBox.addView(cBtns);
        alertCard.addView(customBox);

        spacer(alertCard, 8);
        alertCard.addView(toggleRow("Vibration", "Gentle double-pulse feedback", cfg.vibrateEnabled, val -> {
            cfg.vibrateEnabled = val; cfg.save(this); if (val) TtsHelper.vibrate(this); renderActiveTab(false);
        }));
        spacer(alertCard, 10);
        String[] policies = new String[] {AppConfig.POLICY_ADAPTIVE, AppConfig.POLICY_RESPECT_DND, AppConfig.POLICY_ALWAYS};
        for (String pol : policies) {
            boolean sel = pol.equals(cfg.silentPolicy);
            LinearLayout pRow = row();
            pRow.setGravity(Gravity.CENTER_VERTICAL);
            pRow.setBackground(sel ? GlassViews.tintedPill(this, theme.accent, 16, 46, 140)
                    : GlassViews.inputSurface(this, theme, 16));
            pRow.setPadding(dp(12), dp(10), dp(12), dp(10));
            pRow.addView(GlassViews.icon(this, sel ? R.drawable.ic_check_circle : R.drawable.ic_circle_empty,
                    sel ? theme.accent : theme.textMuted, 20), marginRight(0, 10));
            LinearLayout pc = col();
            pc.addView(text(AppConfig.policyLabel(pol), 13f, theme.textPrimary, true));
            pc.addView(text(AppConfig.policyDesc(pol), 11.5f, theme.textSecondary, false));
            pRow.addView(pc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            pRow.setOnClickListener(v -> { cfg.silentPolicy = pol; cfg.save(this); renderActiveTab(false); });
            GlassViews.attachPressScale(pRow);
            alertCard.addView(pRow);
            spacer(alertCard, 6);
        }
        contentContainer.addView(alertCard);
        if (animate) GlassViews.animateEntrance(alertCard, animIdx++);
        spacer(contentContainer, 14);

        // 5. STORAGE LOCATION
        LinearLayout locCard = glassCard(24, true);
        locCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        locCard.addView(text("Storage Location", 16f, theme.textPrimary, true));
        spacer(locCard, 3);
        locCard.addView(text("Mirror notes (JSON + Markdown) and .m4a recordings to any folder.", 12f, theme.textSecondary, false));
        spacer(locCard, 9);

        LinearLayout pathBox = col();
        pathBox.setBackground(GlassViews.inputSurface(this, theme, 14));
        pathBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        pathBox.addView(text(cfg.hasCustomStorage() ? "ACTIVE SAVE FOLDER" : "DEFAULT LOCATION", 9.5f, theme.textMuted, true));
        spacer(pathBox, 2);
        pathBox.addView(text(cfg.storageSummaryLabel(), 12.5f, theme.textPrimary, true));
        if (cfg.hasCustomStorage() && cfg.storageLastSyncMs > 0L) {
            String syncedAt = new SimpleDateFormat("MMM d • h:mm a", Locale.getDefault()).format(new Date(cfg.storageLastSyncMs));
            pathBox.addView(text("Last synced: " + syncedAt, 11f, theme.success, false));
        }
        locCard.addView(pathBox);
        spacer(locCard, 9);

        LinearLayout pickRow = row();
        LinearLayout cfBtn = glassIconBtn(R.drawable.ic_folder, "Choose Folder", theme.accent);
        cfBtn.setOnClickListener(v -> launchFolderPicker());
        pickRow.addView(cfBtn, weightLp(1.1f, 0, 4));
        LinearLayout epBtn = glassIconBtn(R.drawable.ic_nav_notes, "Enter Path", theme.accentSecondary);
        epBtn.setOnClickListener(v -> showManualPathDialog());
        pickRow.addView(epBtn, weightLp(1f, 4, 0));
        locCard.addView(pickRow);

        if (cfg.hasCustomStorage()) {
            spacer(locCard, 7);
            LinearLayout syncRow = row();
            LinearLayout sBtn = glassIconBtn(R.drawable.ic_sync, "Sync Now", theme.success);
            sBtn.setOnClickListener(v -> {
                toast("Syncing notes & recordings…");
                StorageMirror.syncAllAsync(this, (ok, msg) -> handler.post(() -> {
                    cfg = AppConfig.load(MainActivity.this);
                    toast(msg);
                    if (activeTab == 3) renderActiveTab(false);
                }));
            });
            syncRow.addView(sBtn, weightLp(1f, 0, 4));
            TextView rBtn = text("Reset Default", 12.5f, theme.textSecondary, true);
            rBtn.setGravity(Gravity.CENTER);
            rBtn.setBackground(GlassViews.inputSurface(this, theme, 16));
            rBtn.setPadding(dp(10), dp(11), dp(10), dp(11));
            rBtn.setOnClickListener(v -> {
                cfg.storageTreeUri = ""; cfg.storageCustomPath = ""; cfg.storageDisplayPath = ""; cfg.storageLastSyncMs = 0L;
                cfg.save(this); renderActiveTab(false); toast("Reset to app-private storage");
            });
            GlassViews.attachPressScale(rBtn);
            syncRow.addView(rBtn, weightLp(1f, 4, 0));
            locCard.addView(syncRow);
        }
        contentContainer.addView(locCard);
        if (animate) GlassViews.animateEntrance(locCard, animIdx++);
        spacer(contentContainer, 14);

        // 5.5 LANGUAGE & VOICE-TO-ENGLISH (EN / TE -> EN)
        LinearLayout langCard = glassCard(24, true);
        langCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        langCard.addView(text("Language & Voice → English", 16f, theme.textPrimary, true));
        spacer(langCard, 3);
        langCard.addView(text("Speak English, Telugu, or mixed Tenglish anywhere in HourFlow — saved in clean English with original Telugu preserved below.", 12f, theme.textSecondary, false));
        spacer(langCard, 10);

        String[] providers = new String[] {
                BilingualVoiceHelper.PROVIDER_AUTO,
                BilingualVoiceHelper.PROVIDER_GEMINI,
                BilingualVoiceHelper.PROVIDER_OPENAI,
                BilingualVoiceHelper.PROVIDER_FREE
        };
        for (final String prov : providers) {
            boolean sel = prov.equals(cfg.voiceToEnProvider);
            LinearLayout pr = row();
            pr.setGravity(Gravity.CENTER_VERTICAL);
            pr.setBackground(sel ? GlassViews.tintedPill(this, theme.accent, 14, 44, 130)
                    : GlassViews.inputSurface(this, theme, 14));
            pr.setPadding(dp(11), dp(9), dp(11), dp(9));
            pr.addView(GlassViews.icon(this, sel ? R.drawable.ic_check_circle : R.drawable.ic_circle_empty,
                    sel ? theme.accent : theme.textMuted, 18), marginRight(0, 9));
            LinearLayout pc = col();
            pc.addView(text(BilingualVoiceHelper.providerLabel(prov), 12.5f, theme.textPrimary, true));
            pc.addView(text(BilingualVoiceHelper.providerDesc(prov), 11f, theme.textSecondary, false));
            pr.addView(pc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            pr.setOnClickListener(v -> {
                cfg.voiceToEnProvider = prov;
                cfg.save(this);
                renderActiveTab(false);
            });
            GlassViews.attachPressScale(pr);
            langCard.addView(pr);
            spacer(langCard, 6);
        }
        spacer(langCard, 4);

        LinearLayout dLangRow = row();
        dLangRow.setGravity(Gravity.CENTER_VERTICAL);
        dLangRow.addView(text("Default Mic:", 12f, theme.textSecondary, true), marginRight(0, 8));
        String[] dLangs = new String[] {
                BilingualVoiceHelper.LANG_AUTO,
                BilingualVoiceHelper.LANG_TE,
                BilingualVoiceHelper.LANG_EN
        };
        for (int i = 0; i < dLangs.length; i++) {
            final String dl = dLangs[i];
            boolean sel = dl.equals(cfg.dictationLangDefault);
            TextView tv = text(BilingualVoiceHelper.langLabel(dl), 11.5f,
                    sel ? theme.onAccent : theme.textSecondary, sel);
            tv.setGravity(Gravity.CENTER);
            tv.setBackground(sel ? GlassViews.accentPill(this, theme, 12) : GlassViews.inputSurface(this, theme, 12));
            tv.setPadding(dp(10), dp(7), dp(10), dp(7));
            tv.setOnClickListener(v -> {
                cfg.dictationLangDefault = dl;
                cfg.save(this);
                renderActiveTab(false);
            });
            GlassViews.attachPressScale(tv);
            dLangRow.addView(tv, weightLp(1f, i == 0 ? 0 : 3, i == 2 ? 0 : 3));
        }
        langCard.addView(dLangRow);
        spacer(langCard, 9);

        LinearLayout keyRow = row();
        boolean hasGem = cfg.geminiApiKey != null && !cfg.geminiApiKey.trim().isEmpty();
        boolean hasOai = cfg.openaiApiKey != null && !cfg.openaiApiKey.trim().isEmpty();
        LinearLayout gemBtn = glassIconBtn(R.drawable.ic_translate, hasGem ? "Gemini Key: Set" : "Set Gemini Key", theme.accent);
        gemBtn.setOnClickListener(v -> showApiKeyDialog(true));
        keyRow.addView(gemBtn, weightLp(1f, 0, 4));
        LinearLayout oaiBtn = glassIconBtn(R.drawable.ic_translate, hasOai ? "OpenAI Key: Set" : "Set OpenAI Key", theme.accentSecondary);
        oaiBtn.setOnClickListener(v -> showApiKeyDialog(false));
        keyRow.addView(oaiBtn, weightLp(1f, 4, 0));
        langCard.addView(keyRow);
        spacer(langCard, 4);
        langCard.addView(text("Keys stay private on this device only and are never exported.", 10.5f, theme.textMuted, false));
        contentContainer.addView(langCard);
        if (animate) GlassViews.animateEntrance(langCard, animIdx++);
        spacer(contentContainer, 14);

        // 5.75 DAILY DIARY & PRIVACY LOCK
        LinearLayout diaryCard = glassCard(24, true);
        diaryCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        diaryCard.addView(text("Daily Diary & Privacy Lock", 16f, theme.textPrimary, true));
        spacer(diaryCard, 10);
        diaryCard.addView(toggleRow("Show Full 24h by Default", "Off = 6 AM–10 PM (64 blocks) • On = 96 blocks",
                cfg.diaryDefaultFullDay, val -> {
                    cfg.diaryDefaultFullDay = val;
                    diaryState.fullDay = val;
                    cfg.save(this);
                }));
        spacer(diaryCard, 8);
        diaryCard.addView(toggleRow("Lock Diary Tab", "Require PIN or Fingerprint to view Diary",
                cfg.diaryLockEnabled, val -> {
                    if (val && !DiaryLockHelper.hasPin(cfg)) {
                        DiaryLockHelper.showPinDialog(this, theme, "Create 4-Digit Diary PIN",
                                "Protects your personal diary entries", false, pin -> {
                                    DiaryLockHelper.setPin(this, cfg, pin);
                                    toast("Diary Lock enabled");
                                    renderActiveTab(false);
                                    return true;
                                });
                    } else {
                        cfg.diaryLockEnabled = val;
                        if (!val) DiaryLockHelper.markUnlocked();
                        cfg.save(this);
                        renderActiveTab(false);
                    }
                }));
        if (cfg.diaryLockEnabled) {
            spacer(diaryCard, 8);
            diaryCard.addView(toggleRow("Allow Fingerprint / Device Lock", "Uses Android lock screen verification",
                    cfg.diaryUseDeviceLock, val -> { cfg.diaryUseDeviceLock = val; cfg.save(this); }));
            spacer(diaryCard, 8);
            LinearLayout lockUtil = row();
            LinearLayout chgPin = glassIconBtn(R.drawable.ic_lock, "Change PIN", theme.accent);
            chgPin.setOnClickListener(v -> DiaryLockHelper.showPinDialog(this, theme, "New 4-Digit PIN",
                    "Enter a new PIN for Diary", false, pin -> {
                        DiaryLockHelper.setPin(this, cfg, pin);
                        toast("Diary PIN updated");
                        return true;
                    }));
            lockUtil.addView(chgPin, weightLp(1f, 0, 4));
            LinearLayout autoBtn = glassIconBtn(R.drawable.ic_clock,
                    "Auto: " + DiaryLockHelper.autoLockLabel(cfg.diaryAutoLockSec), theme.accentSecondary);
            autoBtn.setOnClickListener(v -> {
                int[] secs = new int[] {0, 60, 300, -1};
                String[] lbls = new String[] {"Immediately", "After 1 min", "After 5 min", "On app close"};
                new AlertDialog.Builder(this)
                        .setTitle("Auto-Lock Diary")
                        .setItems(lbls, (d, w) -> {
                            cfg.diaryAutoLockSec = secs[w];
                            cfg.save(this);
                            renderActiveTab(false);
                        }).show();
            });
            lockUtil.addView(autoBtn, weightLp(1f, 4, 0));
            diaryCard.addView(lockUtil);
        }
        contentContainer.addView(diaryCard);
        if (animate) GlassViews.animateEntrance(diaryCard, animIdx++);
        spacer(contentContainer, 14);

        // 6. EXPORT & TRASH
        LinearLayout dataCard = glassCard(24, true);
        dataCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        dataCard.addView(text("Notes Export & Trash", 16f, theme.textPrimary, true));
        spacer(dataCard, 10);
        LinearLayout exRow = row();
        LinearLayout mdBtn = glassIconBtn(R.drawable.ic_share, "Markdown", theme.accent);
        mdBtn.setOnClickListener(v -> shareNotesExport("md"));
        exRow.addView(mdBtn, weightLp(1f, 0, 4));
        LinearLayout csvBtn = glassIconBtn(R.drawable.ic_share, "CSV", theme.accentSecondary);
        csvBtn.setOnClickListener(v -> shareNotesExport("csv"));
        exRow.addView(csvBtn, weightLp(1f, 4, 0));
        dataCard.addView(exRow);
        spacer(dataCard, 8);
        LinearLayout trashBtn = glassIconBtn(R.drawable.ic_trash, "Trash (" + NoteStore.trashCount(this) + " items)", theme.danger);
        trashBtn.setOnClickListener(v -> showTrashDialog());
        dataCard.addView(trashBtn);
        contentContainer.addView(dataCard);
        if (animate) GlassViews.animateEntrance(dataCard, animIdx++);
        spacer(contentContainer, 14);

        // 7. WIDGET & PERMISSIONS
        LinearLayout sysCard = glassCard(24, true);
        sysCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        sysCard.addView(text("Widget & Permissions", 16f, theme.textPrimary, true));
        spacer(sysCard, 10);
        LinearLayout pinW = solidIconBtn(R.drawable.ic_plus, "Pin Home Widget");
        pinW.setOnClickListener(v -> pinHomeWidget());
        sysCard.addView(pinW);
        spacer(sysCard, 10);
        sysCard.addView(permRow("Notifications", areNotificationsEnabled(), this::openAppNotifSettings));
        spacer(sysCard, 6);
        sysCard.addView(permRow("Exact Reminders", AlarmScheduler.canScheduleExact(this), this::openExactAlarmSettings));
        spacer(sysCard, 6);
        sysCard.addView(permRow("Battery (Unrestricted)", isIgnoringBatteryOptimizations(), this::openBatterySettings));
        spacer(sysCard, 6);
        boolean micOk = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        sysCard.addView(permRow("Microphone (Voice Notes)", micOk, () ->
                requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM)));
        spacer(sysCard, 10);
        LinearLayout lockTestBtn = glassIconBtn(R.drawable.ic_bell, "Test Lock-Screen Announcement (10s)", theme.accent);
        lockTestBtn.setOnClickListener(v -> {
            AlarmScheduler.scheduleQuickTestSeconds(this, 10);
            toast("Alarm set for 10 sec — lock your phone now to test!");
        });
        sysCard.addView(lockTestBtn);
        spacer(sysCard, 4);
        sysCard.addView(text("Tip: Set Silent Mode Policy to 'Always Announce' to speak even on Silent/Vibrate.", 10.5f, theme.textMuted, false));
        contentContainer.addView(sysCard);
        if (animate) GlassViews.animateEntrance(sysCard, animIdx);
        spacer(contentContainer, 14);

        TextView foot = text("HourFlow v5.1.0 • Auto-Save, Flexible Diary Export & Lock-Screen Fix", 11.5f, theme.textMuted, false);
        foot.setGravity(Gravity.CENTER);
        contentContainer.addView(foot);
    }

    // ==================== DIALOGS & HELPERS ====================

    private void showApiKeyDialog(final boolean isGemini) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint(isGemini ? "AIza... (from Google AI Studio)" : "sk-... (from OpenAI)");
        input.setText(isGemini ? cfg.geminiApiKey : cfg.openaiApiKey);
        input.setPadding(dp(18), dp(14), dp(18), dp(14));
        new AlertDialog.Builder(this)
                .setTitle(isGemini ? "Gemini API Key" : "OpenAI API Key")
                .setMessage("Stored privately on your phone only. Never included in exports or backups.")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String k = input.getText().toString().trim();
                    if (isGemini) cfg.geminiApiKey = k;
                    else cfg.openaiApiKey = k;
                    cfg.save(this);
                    toast(k.isEmpty() ? "API key cleared" : (isGemini ? "Gemini key saved" : "OpenAI key saved"));
                    renderActiveTab(false);
                })
                .setNeutralButton("Clear", (d, w) -> {
                    if (isGemini) cfg.geminiApiKey = "";
                    else cfg.openaiApiKey = "";
                    cfg.save(this);
                    toast("API key cleared");
                    renderActiveTab(false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openVoiceStudio() {
        new VoiceStudioDialog(this, cfg, theme, new VoiceStudioDialog.Callbacks() {
            @Override
            public void onUpdated() {
                if (activeTab == 3 || activeTab == 0) renderActiveTab(false);
            }

            @Override
            public boolean hasMicPermission() {
                return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            }

            @Override
            public void onRequestMicPermission(Runnable onGranted) {
                pendingMicCallback = onGranted;
                requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM);
            }

            @Override
            public void onRequestImportAudio(String slot, Runnable onImported) {
                pendingImportSlot = slot;
                pendingImportCallback = onImported;
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("audio/*");
                    startActivityForResult(i, REQ_IMPORT_VOICE_CLIP);
                } catch (Throwable e) {
                    pendingImportSlot = null;
                    pendingImportCallback = null;
                    toast("Audio picker unavailable on this device");
                }
            }
        }).show();
    }

    private void showChimeError(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    private void launchCustomChimeFilePicker() {
        // Use */* with ACTION_GET_CONTENT inside a chooser so OEM file managers never grey out
        // MP3/M4A/WAV/OGG files with non-standard MIME types (e.g. application/octet-stream).
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_LOCAL_ONLY, true);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(Intent.createChooser(i, "Select Chime Audio"), REQ_PICK_CUSTOM_CHIME_FILE);
            return;
        } catch (Throwable ignored) {}

        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(i, REQ_PICK_CUSTOM_CHIME_FILE);
        } catch (Throwable e) {
            showChimeError("File Picker Unavailable",
                    "Could not open your phone's file browser.\n\nDetails: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName())
                            + "\n\nTry tapping 'Phone Tone' instead.");
        }
    }

    private void launchCustomChimeTonePicker() {
        // Use TYPE_ALL (guaranteed supported across OEM SoundPickers; bitmasks like NOTIF|ALARM can fail)
        try {
            Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL);
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose HourFlow Chime");
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
            if (cfg.customChimeUri != null && !cfg.customChimeUri.isEmpty()) {
                try {
                    i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(cfg.customChimeUri));
                } catch (Throwable ignored) {}
            }
            startActivityForResult(i, REQ_PICK_CUSTOM_CHIME_TONE);
            return;
        } catch (Throwable ignored) {}

        try {
            Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION);
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose Notification Tone");
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
            i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
            startActivityForResult(i, REQ_PICK_CUSTOM_CHIME_TONE);
        } catch (Throwable e) {
            showChimeError("Phone Tone Picker Unavailable",
                    "Could not open your phone's tone picker.\n\nDetails: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName())
                            + "\n\nUse 'Audio File' instead.");
        }
    }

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
        input.setText(!cfg.storageCustomPath.isEmpty() ? cfg.storageCustomPath : "/storage/emulated/0/Documents/HourFlow");
        input.setPadding(dp(18), dp(14), dp(18), dp(14));
        new AlertDialog.Builder(this)
                .setTitle("Custom Save Path")
                .setMessage("Enter a folder path. On Android 10+, Scoped Storage usually requires selecting the folder via 'Choose Folder'.")
                .setView(input)
                .setPositiveButton("Use Path", (d, w) -> {
                    String raw = input.getText().toString().trim();
                    if (raw.isEmpty()) { toast("Enter a valid path"); return; }
                    if (StorageMirror.testWritableDirectory(raw)) {
                        cfg.storageTreeUri = "";
                        cfg.storageCustomPath = raw;
                        cfg.storageDisplayPath = raw;
                        cfg.save(this);
                        toast("Folder saved — syncing notes…");
                        StorageMirror.syncAllAsync(this, (ok, msg) -> handler.post(() -> {
                            cfg = AppConfig.load(MainActivity.this);
                            toast(msg);
                            if (activeTab == 3) renderActiveTab(false);
                        }));
                        renderActiveTab(false);
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("Folder Access Required")
                                .setMessage("Android restricts direct writes to:\n" + raw + "\n\nTap 'Choose Folder' to grant persistent access.")
                                .setPositiveButton("Choose Folder", (dd, ww) -> launchFolderPicker())
                                .setNegativeButton("Cancel", null).show();
                    }
                })
                .setNeutralButton("Choose Folder", (d, w) -> launchFolderPicker())
                .setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == DiaryLockHelper.REQ_DEVICE_UNLOCK && resultCode == RESULT_OK) {
            DiaryLockHelper.markUnlocked();
            if (activeTab == 1) renderActiveTab(false);
            return;
        }
        if (requestCode == REQ_PICK_FOLDER && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri treeUri = data.getData();
            try {
                int takeFlags = data.getFlags()
                        & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                if (takeFlags == 0) takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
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
                if (activeTab == 3) renderActiveTab(false);
            }));
            if (activeTab == 3) renderActiveTab(false);
        } else if (requestCode == REQ_IMPORT_VOICE_CLIP && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri audioUri = data.getData();
            String slot = pendingImportSlot;
            Runnable done = pendingImportCallback;
            pendingImportSlot = null;
            pendingImportCallback = null;
            if (slot != null) {
                String mime = getContentResolver().getType(audioUri);
                boolean ok = VoiceStudioStore.importFromUri(this, slot, audioUri, mime);
                toast(ok ? "Audio clip imported!" : "Could not import clip (max 12 MB)");
                if (ok && done != null) done.run();
                if (activeTab == 3) renderActiveTab(false);
            }
        } else if (requestCode == REQ_PICK_CUSTOM_CHIME_FILE && resultCode == RESULT_OK) {
            Uri audioUri = null;
            if (data != null) {
                audioUri = data.getData();
                if (audioUri == null && data.getClipData() != null && data.getClipData().getItemCount() > 0) {
                    audioUri = data.getClipData().getItemAt(0).getUri();
                }
            }
            if (audioUri == null) {
                showChimeError("No File Selected",
                        "The file picker didn't return a file. Please try choosing the audio file from Files, My Files, or Downloads.");
                return;
            }
            try {
                getContentResolver().takePersistableUriPermission(audioUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {}
            final Uri pickedUri = audioUri;
            String tmpMime = null;
            try { tmpMime = getContentResolver().getType(pickedUri); } catch (Throwable ignored) {}
            final String mime = tmpMime;
            toast("Importing chime…");
            new Thread(() -> {
                final CustomChimeHelper.ImportResult res = CustomChimeHelper.importFromUriDetailed(MainActivity.this, pickedUri, mime);
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (res.ok) {
                        cfg.customChimeName = res.title;
                        cfg.customChimeUri = "";
                        cfg.chimeSound = AppConfig.CHIME_CUSTOM;
                        cfg.chimeEnabled = true;
                        cfg.save(MainActivity.this);
                        toast("Custom chime set: " + res.title);
                        TtsHelper.previewChime(MainActivity.this, cfg);
                        renderActiveTab(false);
                    } else {
                        showChimeError("Could Not Use Audio File", res.error != null ? res.error : "Unknown error reading file.");
                    }
                });
            }).start();
        } else if (requestCode == REQ_PICK_CUSTOM_CHIME_TONE && resultCode == RESULT_OK) {
            @SuppressWarnings("deprecation")
            Uri picked = data != null ? data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) : null;
            if (picked == null && data != null) picked = data.getData();
            if (picked == null) {
                showChimeError("No Tone Selected",
                        "The phone tone picker didn't return a tone. Please pick a tone or tap 'Audio File'.");
                return;
            }
            try {
                getContentResolver().takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignored) {}
            String title = CustomChimeHelper.ringtoneTitle(this, picked);
            CustomChimeHelper.deleteSavedFile(this);
            cfg.customChimeName = title;
            cfg.customChimeUri = picked.toString();
            cfg.chimeSound = AppConfig.CHIME_CUSTOM;
            cfg.chimeEnabled = true;
            cfg.save(this);
            toast("Phone tone set: " + title);
            TtsHelper.previewChime(this, cfg);
            renderActiveTab(false);
        }
    }

    private void showTrashDialog() {
        ArrayList<NoteItem> trashed = new ArrayList<>();
        for (NoteItem n : NoteStore.loadAll(this)) if (n.isDeleted) trashed.add(n);
        if (trashed.isEmpty()) { toast("Trash is empty"); return; }
        String[] labels = new String[trashed.size()];
        for (int i = 0; i < trashed.size(); i++) labels[i] = trashed.get(i).displayTitle();
        new AlertDialog.Builder(this)
                .setTitle("Trash (tap to restore)")
                .setItems(labels, (d, which) -> {
                    NoteItem picked = trashed.get(which);
                    NoteStore.restore(this, picked.id);
                    AlarmScheduler.scheduleTaskAlarm(this, picked);
                    HourFlowWidgetProvider.updateAll(this);
                    renderActiveTab(false);
                    toast("Restored: " + picked.displayTitle());
                })
                .setPositiveButton("Empty Trash", (d, w) -> {
                    NoteStore.emptyTrash(this);
                    renderActiveTab(false);
                    toast("Trash emptied");
                })
                .setNegativeButton("Close", null).show();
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
                        cfg.intervalMinutes = val; cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab(false);
                    } catch (NumberFormatException ignored) { toast("Enter a valid number"); }
                })
                .setNegativeButton("Cancel", null).show();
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
                    cfg.save(this); AlarmScheduler.scheduleNext(this); renderActiveTab(false);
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
            } catch (Throwable e) { toast("Exact alarms enabled by system"); }
        }
    }

    private boolean isIgnoringBatteryOptimizations() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void openBatterySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            startActivity(i);
            toast("Find HourFlow and select Unrestricted / Don't optimize");
        } catch (Throwable e) {
            try {
                Intent i2 = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i2.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i2);
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO_PERM && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (pendingMicCallback != null) { Runnable r = pendingMicCallback; pendingMicCallback = null; r.run(); }
        } else if (requestCode == REQ_AUDIO_PERM) {
            pendingMicCallback = null;
            toast("Microphone denied — text notes & checklists still work");
        }
        if (activeTab == 3) renderActiveTab(false);
    }

    // ==================== DESIGN SYSTEM HELPERS ====================

    private LinearLayout solidIconBtn(int iconRes, String label) {
        LinearLayout ll = row();
        ll.setGravity(Gravity.CENTER);
        ll.setBackground(GlassViews.accentPill(this, theme, 20));
        ll.setPadding(dp(12), dp(12), dp(12), dp(12));
        ll.addView(GlassViews.icon(this, iconRes, theme.onAccent, 16), marginRight(0, 6));
        TextView tv = text(label, 13f, theme.onAccent, true);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        ll.addView(tv);
        GlassViews.attachPressScale(ll);
        return ll;
    }

    private LinearLayout glassIconBtn(int iconRes, String label, int accentColor) {
        LinearLayout ll = row();
        ll.setGravity(Gravity.CENTER);
        ll.setBackground(GlassViews.tintedPill(this, accentColor, 18, theme.isLight ? 36 : 44, 128));
        ll.setPadding(dp(11), dp(11), dp(11), dp(11));
        ll.addView(GlassViews.icon(this, iconRes, accentColor, 16), marginRight(0, 6));
        TextView tv = text(label, 12.5f, theme.textPrimary, true);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        ll.addView(tv);
        GlassViews.attachPressScale(ll);
        return ll;
    }

    private LinearLayout miniStatCard(String label, String value, String sub, int accentColor) {
        LinearLayout c = glassCard(20, false);
        c.setPadding(dp(11), dp(12), dp(11), dp(12));
        TextView l = text(label, 9.5f, theme.textMuted, true);
        l.setLetterSpacing(0.06f);
        l.setMaxLines(1);
        c.addView(l);
        spacer(c, 3);
        TextView v = text(value, 17f, accentColor, true);
        v.setMaxLines(1);
        v.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(v);
        TextView s = text(sub, 10.5f, theme.textSecondary, false);
        s.setMaxLines(1);
        s.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(s);
        return c;
    }

    private LinearLayout timePickerTile(String label, String value, Runnable onClick) {
        LinearLayout box = col();
        box.setBackground(GlassViews.inputSurface(this, theme, 16));
        box.setPadding(dp(12), dp(11), dp(12), dp(11));
        box.addView(text(label, 9.5f, theme.textMuted, true));
        spacer(box, 2);
        box.addView(text(value, 14f, theme.textPrimary, true));
        box.setOnClickListener(v -> onClick.run());
        GlassViews.attachPressScale(box);
        return box;
    }

    private View toggleRow(String title, String subtitle, final boolean checked, final BoolCallback onChange) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout c = col();
        c.addView(text(title, 13.5f, theme.textPrimary, true));
        c.addView(text(subtitle, 11.5f, theme.textSecondary, false));
        r.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pill = text(checked ? "ON" : "OFF", 11f, checked ? theme.onAccent : theme.textSecondary, true);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(checked ? GlassViews.accentPill(this, theme, 16) : GlassViews.inputSurface(this, theme, 16));
        pill.setPadding(dp(14), dp(6), dp(14), dp(6));
        r.addView(pill);
        r.setOnClickListener(v -> onChange.onChanged(!checked));
        GlassViews.attachPressScale(r);
        return r;
    }

    private View permRow(String label, boolean granted, Runnable onFix) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(GlassViews.inputSurface(this, theme, 14));
        r.setPadding(dp(12), dp(11), dp(12), dp(11));
        r.addView(text(label, 13f, theme.textPrimary, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(text(granted ? "Ready" : "Enable", 12f, granted ? theme.success : theme.warning, true));
        if (!granted) {
            r.addView(GlassViews.icon(this, R.drawable.ic_chevron_right, theme.warning, 16));
            r.setOnClickListener(v -> onFix.run());
        }
        return r;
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
