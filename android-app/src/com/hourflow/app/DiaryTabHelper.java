package com.hourflow.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.DateFormatSymbols;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Renders the dedicated 4th tab ("Diary") inside MainActivity:
 *   - Privacy Lock gate (when opt-in Diary Lock is enabled)
 *   - Day View: 15-min parted timeline (6 AM–10 PM default, toggle Full 24h), Filled-Only filter,
 *     glowing current-block indicator, merged multi-block cards, English primary + original Telugu subtitle
 *   - Year View: 12-month heatmap calendar grid, yearly stats, Jump Date, Yesterday, On This Day
 *   - Monthly/Yearly Export (Markdown, CSV, Printable HTML -> Save as PDF)
 */
public class DiaryTabHelper {
    public interface Host {
        void onRefreshDiary();
        boolean hasMicPermission();
        void onRequestMicPermission(Runnable onGranted);
        ScrollView getScrollView();
        default void onDiaryEditorOpened(DiaryEditorDialog ed) {}
    }

    public static class State {
        public boolean yearMode = false;
        public boolean fullDay = false;
        public boolean filledOnly = false;
        public String selectedDateKey = DiaryBlock.todayKey();
        public int selectedYear = Calendar.getInstance().get(Calendar.YEAR);
        public int focusSlot = -1; // optional auto-scroll target slot
    }

    public static void render(final Activity act, final LinearLayout container,
                              final AppConfig cfg, final ThemePalette theme,
                              final State state, final boolean animate, final Host host) {
        int animIdx = 0;

        // 1. Privacy Lock Gate
        if (DiaryLockHelper.isLocked(cfg)) {
            LinearLayout lockCard = glassCard(act, theme, 26);
            lockCard.setGravity(Gravity.CENTER_HORIZONTAL);
            lockCard.setPadding(dp(act, 24), dp(act, 36), dp(act, 24), dp(act, 32));
            lockCard.addView(GlassViews.icon(act, R.drawable.ic_lock, theme.accent, 42));
            spacer(act, lockCard, 12);
            lockCard.addView(text(act, "Diary is Locked", 20f, theme.textPrimary, true));
            spacer(act, lockCard, 4);
            TextView sub = text(act, "Unlock to view or log your personal 15-minute entries.", 12.5f, theme.textSecondary, false);
            sub.setGravity(Gravity.CENTER);
            lockCard.addView(sub);
            spacer(act, lockCard, 20);

            TextView unlockBtn = text(act, "Unlock with PIN", 14f, theme.onAccent, true);
            unlockBtn.setGravity(Gravity.CENTER);
            unlockBtn.setBackground(GlassViews.accentPill(act, theme, 22));
            unlockBtn.setPadding(dp(act, 28), dp(act, 13), dp(act, 28), dp(act, 13));
            unlockBtn.setOnClickListener(v -> DiaryLockHelper.showPinDialog(
                    act, theme, "Unlock Diary", "Enter your 4-digit PIN", cfg.diaryUseDeviceLock,
                    pin -> {
                        if (DiaryLockHelper.verifyPin(cfg, pin)) {
                            DiaryLockHelper.markUnlocked();
                            host.onRefreshDiary();
                            return true;
                        }
                        return false;
                    }));
            GlassViews.attachPressScale(unlockBtn);
            lockCard.addView(unlockBtn);

            if (cfg.diaryUseDeviceLock && DiaryLockHelper.canUseDeviceCredential(act)) {
                spacer(act, lockCard, 10);
                TextView bioBtn = text(act, "Use Fingerprint / Device Lock", 13f, theme.accent, true);
                bioBtn.setPadding(dp(act, 12), dp(act, 8), dp(act, 12), dp(act, 8));
                bioBtn.setOnClickListener(v -> DiaryLockHelper.launchDeviceCredential(act));
                lockCard.addView(bioBtn);
            }
            container.addView(lockCard);
            return;
        }

        // 2. Top Header
        LinearLayout header = row(act);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tCol = col(act);
        tCol.addView(text(act, state.yearMode ? "Yearly overview" : "15-minute timeline", 12.5f, theme.textSecondary, false));
        TextView title = text(act, "Daily Diary", 26f, theme.textPrimary, true);
        title.setLetterSpacing(-0.02f);
        tCol.addView(title);
        header.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (cfg.diaryLockEnabled) {
            ImageView lockBtn = GlassViews.icon(act, R.drawable.ic_lock, theme.textSecondary, 19);
            lockBtn.setBackground(GlassViews.inputSurface(act, theme, 16));
            lockBtn.setPadding(dp(act, 10), dp(act, 10), dp(act, 10), dp(act, 10));
            lockBtn.setOnClickListener(v -> {
                DiaryLockHelper.lockNow();
                host.onRefreshDiary();
            });
            GlassViews.attachPressScale(lockBtn);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(act, 40), dp(act, 40));
            llp.rightMargin = dp(act, 6);
            header.addView(lockBtn, llp);
        }

        ImageView expBtn = GlassViews.icon(act, R.drawable.ic_share, theme.accent, 19);
        expBtn.setBackground(GlassViews.inputSurface(act, theme, 16));
        expBtn.setPadding(dp(act, 10), dp(act, 10), dp(act, 10), dp(act, 10));
        expBtn.setOnClickListener(v -> new DiaryExportDialog(act, cfg, theme, state).show());
        GlassViews.attachPressScale(expBtn);
        header.addView(expBtn, new LinearLayout.LayoutParams(dp(act, 40), dp(act, 40)));
        container.addView(header);
        if (animate) GlassViews.animateEntrance(header, animIdx++);
        spacer(act, container, 10);

        // 3. Mode Switcher (Day | Year) + Quick Jumps
        LinearLayout modeRow = row(act);
        modeRow.setBackground(GlassViews.inputSurface(act, theme, 18));
        modeRow.setPadding(dp(act, 4), dp(act, 4), dp(act, 4), dp(act, 4));

        TextView dayTab = text(act, "Day Timeline", 12.5f, !state.yearMode ? theme.onAccent : theme.textSecondary, !state.yearMode);
        dayTab.setGravity(Gravity.CENTER);
        dayTab.setPadding(dp(act, 10), dp(act, 9), dp(act, 10), dp(act, 9));
        if (!state.yearMode) dayTab.setBackground(GlassViews.accentPill(act, theme, 14));
        dayTab.setOnClickListener(v -> { state.yearMode = false; host.onRefreshDiary(); });

        TextView yearTab = text(act, "Year Heatmap", 12.5f, state.yearMode ? theme.onAccent : theme.textSecondary, state.yearMode);
        yearTab.setGravity(Gravity.CENTER);
        yearTab.setPadding(dp(act, 10), dp(act, 9), dp(act, 10), dp(act, 9));
        if (state.yearMode) yearTab.setBackground(GlassViews.accentPill(act, theme, 14));
        yearTab.setOnClickListener(v -> { state.yearMode = true; host.onRefreshDiary(); });

        modeRow.addView(dayTab, weightLp(1f, 0, 2));
        modeRow.addView(yearTab, weightLp(1f, 2, 0));
        container.addView(modeRow);
        spacer(act, container, 12);

        if (state.yearMode) {
            renderYearView(act, container, theme, state, animate, animIdx, host);
        } else {
            renderDayView(act, container, cfg, theme, state, animate, animIdx, host);
        }
    }

    // ==================== YEAR VIEW (12-MONTH HEATMAP) ====================

    private static void renderYearView(final Activity act, LinearLayout container,
                                       final ThemePalette theme, final State state,
                                       boolean animate, int animIdx, final Host host) {
        // Year Selector Card
        LinearLayout yCard = glassCard(act, theme, 22);
        yCard.setPadding(dp(act, 14), dp(act, 12), dp(act, 14), dp(act, 12));

        LinearLayout yNav = row(act);
        yNav.setGravity(Gravity.CENTER_VERTICAL);
        TextView prevY = chipBtn(act, theme, "< " + (state.selectedYear - 1), false, () -> {
            state.selectedYear--;
            host.onRefreshDiary();
        });
        TextView curY = text(act, String.valueOf(state.selectedYear), 20f, theme.textPrimary, true);
        curY.setGravity(Gravity.CENTER);
        TextView nextY = chipBtn(act, theme, (state.selectedYear + 1) + " >", false, () -> {
            state.selectedYear++;
            host.onRefreshDiary();
        });
        yNav.addView(prevY);
        yNav.addView(curY, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        yNav.addView(nextY);
        yCard.addView(yNav);
        spacer(act, yCard, 10);

        DiaryStore.YearStats stats = DiaryStore.computeYearStats(act, state.selectedYear);
        LinearLayout statsRow = row(act);
        statsRow.addView(statTile(act, theme, String.valueOf(stats.daysLogged), "Days Logged"), weightLp(1f, 0, 4));
        statsRow.addView(statTile(act, theme, String.format(Locale.US, "%.1fh", stats.totalSlots * 0.25), "Time Logged"), weightLp(1f, 4, 4));
        statsRow.addView(statTile(act, theme, stats.topCategory, "Top Focus"), weightLp(1f, 4, 0));
        yCard.addView(statsRow);
        spacer(act, yCard, 10);

        LinearLayout quickRow = row(act);
        quickRow.addView(chipBtn(act, theme, "Today", true, () -> {
            state.selectedDateKey = DiaryBlock.todayKey();
            state.selectedYear = DiaryBlock.yearFromKey(state.selectedDateKey);
            state.yearMode = false;
            state.focusSlot = DiaryBlock.currentSlotNow();
            host.onRefreshDiary();
        }), weightLp(1f, 0, 3));
        quickRow.addView(chipBtn(act, theme, "Yesterday", false, () -> {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_YEAR, -1);
            state.selectedDateKey = DiaryBlock.keyFromCalendar(c);
            state.yearMode = false;
            host.onRefreshDiary();
        }), weightLp(1f, 3, 3));
        quickRow.addView(chipBtn(act, theme, "On This Day", false, () -> showOnThisDayDialog(act, state.selectedDateKey)), weightLp(1f, 3, 0));
        yCard.addView(quickRow);
        container.addView(yCard);
        if (animate) GlassViews.animateEntrance(yCard, animIdx++);
        spacer(act, container, 12);

        // 12-Month Heatmap Grid
        Map<String, Integer> counts = DiaryStore.blockCountsByDate(act, state.selectedYear);
        String[] months = new DateFormatSymbols(Locale.getDefault()).getMonths();
        String todayKey = DiaryBlock.todayKey();

        for (int m = 0; m < 12; m++) {
            final int monthIdx = m;
            LinearLayout mCard = glassCard(act, theme, 20);
            mCard.setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10));

            LinearLayout mHdr = row(act);
            mHdr.setGravity(Gravity.CENTER_VERTICAL);
            mHdr.addView(text(act, months[m], 14f, theme.textPrimary, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            int monthSlots = 0;
            String prefix = String.format(Locale.US, "%04d-%02d-", state.selectedYear, m + 1);
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (e.getKey().startsWith(prefix)) monthSlots += e.getValue();
            }
            if (monthSlots > 0) {
                mHdr.addView(text(act, String.format(Locale.US, "%.1fh logged", monthSlots * 0.25),
                        11f, theme.accent, true));
            }
            mCard.addView(mHdr);
            spacer(act, mCard, 6);

            // Compact 7-column calendar cells
            Calendar cal = Calendar.getInstance();
            cal.set(state.selectedYear, m, 1, 12, 0, 0);
            int daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
            int lead = cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY; // 0..6

            int day = 1;
            int totalCells = lead + daysInMonth;
            int rows = (totalCells + 6) / 7;
            for (int rr = 0; rr < rows; rr++) {
                LinearLayout week = row(act);
                for (int cc = 0; cc < 7; cc++) {
                    int idx = rr * 7 + cc;
                    if (idx < lead || day > daysInMonth) {
                        week.addView(new View(act), new LinearLayout.LayoutParams(0, dp(act, 30), 1f));
                    } else {
                        final int d = day++;
                        final String dk = String.format(Locale.US, "%04d-%02d-%02d", state.selectedYear, monthIdx + 1, d);
                        int cnt = counts.containsKey(dk) ? counts.get(dk) : 0;
                        boolean isToday = dk.equals(todayKey);

                        TextView cell = text(act, String.valueOf(d), 10.5f,
                                cnt >= 5 ? Color.WHITE : (isToday ? theme.accent : theme.textPrimary), isToday || cnt > 0);
                        cell.setGravity(Gravity.CENTER);
                        GradientDrawable gd = new GradientDrawable();
                        gd.setCornerRadius(GlassViews.dpf(act, 8));
                        if (cnt == 0) {
                            gd.setColor(theme.isLight ? 0x16000000 : 0x18FFFFFF);
                        } else if (cnt <= 4) {
                            gd.setColor(withAlpha(theme.accent, 75));
                        } else if (cnt <= 12) {
                            gd.setColor(withAlpha(theme.accent, 145));
                        } else {
                            gd.setColor(withAlpha(theme.accent, 225));
                        }
                        if (isToday) gd.setStroke(dp(act, 1.5f), theme.accent);
                        cell.setBackground(gd);

                        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(act, 28), 1f);
                        clp.setMargins(dp(act, 2), dp(act, 2), dp(act, 2), dp(act, 2));
                        cell.setOnClickListener(v -> {
                            state.selectedDateKey = dk;
                            state.yearMode = false;
                            state.focusSlot = isToday ? DiaryBlock.currentSlotNow() : DiaryBlock.DEFAULT_START_SLOT;
                            host.onRefreshDiary();
                        });
                        GlassViews.attachPressScale(cell);
                        week.addView(cell, clp);
                    }
                }
                mCard.addView(week);
            }

            container.addView(mCard);
            spacer(act, container, 10);
        }
    }

    // ==================== DAY VIEW (15-MINUTE TIMELINE) ====================

    private static void renderDayView(final Activity act, LinearLayout container,
                                      final AppConfig cfg, final ThemePalette theme,
                                      final State state, boolean animate, int animIdx, final Host host) {
        final String todayKey = DiaryBlock.todayKey();
        final boolean isToday = todayKey.equals(state.selectedDateKey);
        final int nowSlot = DiaryBlock.currentSlotNow();

        // Date Navigator + View Toggles Card
        LinearLayout navCard = glassCard(act, theme, 22);
        navCard.setPadding(dp(act, 12), dp(act, 12), dp(act, 12), dp(act, 12));

        LinearLayout dRow = row(act);
        dRow.setGravity(Gravity.CENTER_VERTICAL);
        dRow.addView(chipBtn(act, theme, "◀", false, () -> {
            Calendar c = DiaryBlock.calendarFromKey(state.selectedDateKey);
            c.add(Calendar.DAY_OF_YEAR, -1);
            state.selectedDateKey = DiaryBlock.keyFromCalendar(c);
            state.selectedYear = c.get(Calendar.YEAR);
            state.focusSlot = -1;
            host.onRefreshDiary();
        }));

        TextView dLbl = text(act, (isToday ? "Today • " : "") + DiaryBlock.formatReadableDate(state.selectedDateKey),
                13.5f, theme.textPrimary, true);
        dLbl.setGravity(Gravity.CENTER);
        dLbl.setMaxLines(1);
        dLbl.setEllipsize(TextUtils.TruncateAt.END);
        dLbl.setOnClickListener(v -> showDatePicker(act, state, host));
        dRow.addView(dLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        dRow.addView(chipBtn(act, theme, "▶", false, () -> {
            Calendar c = DiaryBlock.calendarFromKey(state.selectedDateKey);
            c.add(Calendar.DAY_OF_YEAR, 1);
            state.selectedDateKey = DiaryBlock.keyFromCalendar(c);
            state.selectedYear = c.get(Calendar.YEAR);
            state.focusSlot = -1;
            host.onRefreshDiary();
        }));
        navCard.addView(dRow);
        spacer(act, navCard, 9);

        List<DiaryBlock> blocks = DiaryStore.blocksForDate(act, state.selectedDateKey);
        int filledSlots = 0;
        Map<Integer, DiaryBlock> byStart = new HashMap<>();
        boolean[] covered = new boolean[DiaryBlock.SLOTS_PER_DAY];
        for (DiaryBlock b : blocks) {
            byStart.put(b.startSlot, b);
            filledSlots += Math.max(1, b.spanSlots);
            for (int s = b.startSlot; s < b.endSlotExclusive(); s++) covered[s] = true;
        }

        LinearLayout toggleRow = row(act);
        toggleRow.addView(chipBtn(act, theme, state.fullDay ? "Full 24h (96)" : "6a–10p (64)", state.fullDay, () -> {
            state.fullDay = !state.fullDay;
            host.onRefreshDiary();
        }), weightLp(1.1f, 0, 3));
        toggleRow.addView(chipBtn(act, theme, state.filledOnly ? "Filled Only" : "All Slots", state.filledOnly, () -> {
            state.filledOnly = !state.filledOnly;
            host.onRefreshDiary();
        }), weightLp(1f, 3, 3));
        toggleRow.addView(chipBtn(act, theme, isToday ? "Now" : "Today", isToday, () -> {
            state.selectedDateKey = todayKey;
            state.selectedYear = DiaryBlock.yearFromKey(todayKey);
            state.focusSlot = nowSlot;
            host.onRefreshDiary();
        }), weightLp(0.75f, 3, 0));
        navCard.addView(toggleRow);
        spacer(act, navCard, 7);

        navCard.addView(text(act,
                blocks.size() + " entries  •  " + String.format(Locale.US, "%.2f hrs logged", filledSlots * 0.25)
                        + "  •  Tap any 15-min slot to write or dictate",
                11f, theme.textSecondary, false));
        container.addView(navCard);
        if (animate) GlassViews.animateEntrance(navCard, animIdx++);
        spacer(act, container, 10);

        int startSlot = state.fullDay ? 0 : DiaryBlock.DEFAULT_START_SLOT;
        int endSlot = state.fullDay ? DiaryBlock.SLOTS_PER_DAY : DiaryBlock.DEFAULT_END_SLOT;

        // If user logged something outside 6a-10p while compact view is active, widen gently
        for (DiaryBlock b : blocks) {
            if (b.startSlot < startSlot) startSlot = (b.startSlot / 4) * 4;
            if (b.endSlotExclusive() > endSlot) endSlot = Math.min(96, ((b.endSlotExclusive() + 3) / 4) * 4);
        }

        if (state.filledOnly && blocks.isEmpty()) {
            LinearLayout emptyCard = glassCard(act, theme, 20);
            emptyCard.setGravity(Gravity.CENTER_HORIZONTAL);
            emptyCard.setPadding(dp(act, 18), dp(act, 24), dp(act, 18), dp(act, 24));
            emptyCard.addView(GlassViews.icon(act, R.drawable.ic_clock, theme.accent, 28));
            spacer(act, emptyCard, 8);
            emptyCard.addView(text(act, "No entries logged yet", 14f, theme.textPrimary, true));
            spacer(act, emptyCard, 4);
            emptyCard.addView(text(act, "Switch to All Slots or tap below to log right now.", 12f, theme.textSecondary, false));
            spacer(act, emptyCard, 12);
            emptyCard.addView(chipBtn(act, theme, "+ Log Current 15-Min Slot", true,
                    () -> openEditor(act, cfg, theme, state.selectedDateKey, isToday ? nowSlot : 36, null, host)));
            container.addView(emptyCard);
            return;
        }

        View scrollTarget = null;
        int lastHour = -1;

        for (int s = startSlot; s < endSlot; ) {
            DiaryBlock entry = byStart.get(s);
            if (entry != null) {
                int hr = s / 4;
                if (hr != lastHour) {
                    lastHour = hr;
                    container.addView(hourDivider(act, theme, hr));
                    spacer(act, container, 4);
                }
                View card = buildFilledCard(act, cfg, theme, entry, isToday && nowSlot >= entry.startSlot && nowSlot < entry.endSlotExclusive(), host);
                if (state.focusSlot >= entry.startSlot && state.focusSlot < entry.endSlotExclusive()) scrollTarget = card;
                container.addView(card);
                spacer(act, container, 6);
                s = Math.max(s + 1, entry.endSlotExclusive());
            } else {
                if (covered[s]) { s++; continue; }
                if (!state.filledOnly) {
                    int hr = s / 4;
                    if (hr != lastHour) {
                        lastHour = hr;
                        container.addView(hourDivider(act, theme, hr));
                        spacer(act, container, 4);
                    }
                    View rowView = buildEmptySlotRow(act, cfg, theme, state.selectedDateKey, s, isToday && s == nowSlot, host);
                    if (s == state.focusSlot || (state.focusSlot < 0 && isToday && s == nowSlot)) scrollTarget = rowView;
                    container.addView(rowView);
                    spacer(act, container, 4);
                }
                s++;
            }
        }

        // Auto-scroll smoothly to current / focused 15-min block
        final View target = scrollTarget;
        if (target != null && host.getScrollView() != null) {
            state.focusSlot = -1;
            target.post(() -> {
                ScrollView sv = host.getScrollView();
                if (sv != null) {
                    int y = Math.max(0, target.getTop() - dp(act, 140));
                    sv.smoothScrollTo(0, y);
                }
            });
        }
    }

    private static View hourDivider(Activity act, ThemePalette theme, int hour24) {
        LinearLayout r = row(act);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(act, 2), dp(act, 6), dp(act, 2), 0);
        TextView lbl = text(act, DiaryBlock.formatHourHeader(hour24), 11f, theme.accent, true);
        lbl.setLetterSpacing(0.04f);
        r.addView(lbl);
        View line = new View(act);
        line.setBackgroundColor(theme.isLight ? 0x22000000 : 0x22FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(act, 1), 1f);
        lp.leftMargin = dp(act, 8);
        r.addView(line, lp);
        return r;
    }

    private static View buildEmptySlotRow(final Activity act, final AppConfig cfg, final ThemePalette theme,
                                          final String dateKey, final int slot, boolean isNow, final Host host) {
        LinearLayout r = row(act);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(act, 10), dp(act, 8), dp(act, 10), dp(act, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(GlassViews.dpf(act, 12));
        bg.setColor(isNow ? withAlpha(theme.accent, theme.isLight ? 38 : 50) : (theme.isLight ? 0x16FFFFFF : 0x12FFFFFF));
        bg.setStroke(dp(act, isNow ? 1.4f : 0.7f), isNow ? theme.accent : (theme.isLight ? 0x20000000 : 0x18FFFFFF));
        r.setBackground(bg);

        TextView timeTv = text(act, DiaryBlock.formatSlot(slot), 11.5f, isNow ? theme.accent : theme.textMuted, isNow);
        timeTv.setLayoutParams(new LinearLayout.LayoutParams(dp(act, 68), ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(timeTv);

        TextView hint = text(act, isNow ? "NOW • Tap to log or speak" : "Tap to write or dictate…",
                11.5f, isNow ? theme.textPrimary : theme.textMuted, isNow);
        r.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        r.addView(GlassViews.icon(act, R.drawable.ic_plus, isNow ? theme.accent : theme.textMuted, 14));
        r.setOnClickListener(v -> openEditor(act, cfg, theme, dateKey, slot, null, host));
        GlassViews.attachPressScale(r);
        return r;
    }

    private static View buildFilledCard(final Activity act, final AppConfig cfg, final ThemePalette theme,
                                        final DiaryBlock b, boolean isNow, final Host host) {
        int catCol = DiaryBlock.categoryColor(b.category);
        LinearLayout outer = row(act);
        outer.setBackground(GlassViews.glassCard(act, theme, 16, false));
        outer.setPadding(0, 0, dp(act, 10), 0);

        // Left category accent stripe
        View stripe = new View(act);
        GradientDrawable sd = new GradientDrawable();
        sd.setColor(catCol);
        sd.setCornerRadii(new float[] {GlassViews.dpf(act, 16), GlassViews.dpf(act, 16), 0, 0, 0, 0,
                GlassViews.dpf(act, 16), GlassViews.dpf(act, 16)});
        stripe.setBackground(sd);
        outer.addView(stripe, new LinearLayout.LayoutParams(dp(act, 5), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout inner = col(act);
        inner.setPadding(dp(act, 11), dp(act, 9), dp(act, 2), dp(act, 9));

        LinearLayout meta = row(act);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView tRange = text(act, b.formattedRange() + " (" + b.formattedDuration() + ")",
                11f, isNow ? theme.accent : catCol, true);
        meta.addView(tRange, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView catBadge = text(act, b.category, 9.5f, catCol, true);
        catBadge.setBackground(GlassViews.tintedPill(act, catCol, 8, 35, 110));
        catBadge.setPadding(dp(act, 6), dp(act, 2), dp(act, 6), dp(act, 2));
        meta.addView(catBadge);

        if (b.mood != null && !b.mood.isEmpty()) {
            TextView mTv = text(act, DiaryBlock.moodBadge(b.mood), 9.5f, DiaryBlock.moodColor(b.mood), true);
            mTv.setPadding(dp(act, 6), dp(act, 2), 0, dp(act, 2));
            meta.addView(mTv);
        }
        inner.addView(meta);
        spacer(act, inner, 4);

        inner.addView(text(act, b.englishText, 13f, theme.textPrimary, false));

        if (b.originalTeluguText != null && !b.originalTeluguText.trim().isEmpty()) {
            spacer(act, inner, 3);
            TextView teTv = text(act, "TE: " + b.originalTeluguText.trim(), 11f, theme.textMuted, false);
            teTv.setTypeface(Typeface.create("sans-serif", Typeface.ITALIC));
            inner.addView(teTv);
        }

        if ((b.linkedNoteId != null && !b.linkedNoteId.isEmpty())
                || (b.linkedTaskId != null && !b.linkedTaskId.isEmpty())) {
            spacer(act, inner, 4);
            String lk = "";
            if (b.linkedNoteId != null && !b.linkedNoteId.isEmpty()) lk += "Note Linked";
            if (b.linkedTaskId != null && !b.linkedTaskId.isEmpty()) lk += (lk.isEmpty() ? "" : " • ") + "Task Created";
            inner.addView(text(act, lk, 10f, theme.accent, true));
        }

        outer.addView(inner, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        outer.setOnClickListener(v -> openEditor(act, cfg, theme, b.dateKey, b.startSlot, b, host));
        GlassViews.attachPressScale(outer);
        return outer;
    }

    private static void openEditor(final Activity act, final AppConfig cfg, final ThemePalette theme,
                                   String dateKey, int slot, DiaryBlock existing, final Host host) {
        DiaryBlock block = existing;
        boolean isExisting = (existing != null);
        if (block == null) {
            block = new DiaryBlock();
            block.dateKey = dateKey;
            block.startSlot = Math.max(0, Math.min(95, slot));
            block.spanSlots = 1;
        }
        DiaryEditorDialog ed = new DiaryEditorDialog(act, cfg, theme, block, isExisting, new DiaryEditorDialog.Callbacks() {
            @Override public void onSaved(DiaryBlock b) { host.onDiaryEditorOpened(null); host.onRefreshDiary(); }
            @Override public void onDeleted(DiaryBlock b) { host.onDiaryEditorOpened(null); host.onRefreshDiary(); }
            @Override public boolean hasMicPermission() { return host.hasMicPermission(); }
            @Override public void onRequestMicPermission(Runnable onGranted) { host.onRequestMicPermission(onGranted); }
        });
        host.onDiaryEditorOpened(ed);
        ed.show();
    }

    private static void showDatePicker(final Activity act, final State state, final Host host) {
        Calendar c = DiaryBlock.calendarFromKey(state.selectedDateKey);
        new DatePickerDialog(act, (view, y, m, d) -> {
            Calendar chosen = Calendar.getInstance();
            chosen.set(y, m, d);
            state.selectedDateKey = DiaryBlock.keyFromCalendar(chosen);
            state.selectedYear = y;
            state.focusSlot = -1;
            host.onRefreshDiary();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private static void showOnThisDayDialog(Activity act, String dateKey) {
        List<DiaryBlock> past = DiaryStore.onThisDayPriorYears(act, dateKey);
        if (past.isEmpty()) {
            Toast.makeText(act, "No entries on this date from prior years yet", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (DiaryBlock b : past) {
            sb.append(b.dateKey).append(" • ").append(b.formattedRange()).append("\n")
              .append(b.englishText).append("\n\n");
        }
        new AlertDialog.Builder(act)
                .setTitle("On This Day (Past Years)")
                .setMessage(sb.toString().trim())
                .setPositiveButton("Close", null).show();
    }

    private static void showExportDialog(final Activity act, final State state) {
        Calendar c = DiaryBlock.calendarFromKey(state.selectedDateKey);
        final int year = state.yearMode ? state.selectedYear : c.get(Calendar.YEAR);
        final int month = c.get(Calendar.MONTH);
        String monthLabel = new DateFormatSymbols(Locale.getDefault()).getShortMonths()[month] + " " + year;
        String[] opts = new String[] {
                "Printable HTML / PDF — Full " + year,
                "Markdown (.md) — Full " + year,
                "CSV Spreadsheet — Full " + year,
                "Printable HTML / PDF — " + monthLabel,
                "Markdown (.md) — " + monthLabel
        };
        new AlertDialog.Builder(act)
                .setTitle("Export Diary")
                .setItems(opts, (d, which) -> {
                    String content, fileName, mime;
                    if (which == 0) {
                        content = DiaryStore.exportPrintableHtml(act, year, -1);
                        fileName = "HourFlow_Diary_" + year + ".html";
                        mime = "text/html";
                    } else if (which == 1) {
                        content = DiaryStore.exportMarkdown(act, year, -1);
                        fileName = "HourFlow_Diary_" + year + ".md";
                        mime = "text/markdown";
                    } else if (which == 2) {
                        content = DiaryStore.exportCsv(act, year, -1);
                        fileName = "HourFlow_Diary_" + year + ".csv";
                        mime = "text/csv";
                    } else if (which == 3) {
                        content = DiaryStore.exportPrintableHtml(act, year, month);
                        fileName = String.format(Locale.US, "HourFlow_Diary_%04d_%02d.html", year, month + 1);
                        mime = "text/html";
                    } else {
                        content = DiaryStore.exportMarkdown(act, year, month);
                        fileName = String.format(Locale.US, "HourFlow_Diary_%04d_%02d.md", year, month + 1);
                        mime = "text/markdown";
                    }
                    File f = NoteStore.writeExportFile(act, fileName, content);
                    if (f == null) { Toast.makeText(act, "Export failed", Toast.LENGTH_SHORT).show(); return; }
                    Uri uri = ExportProvider.uriForExport(f.getName());
                    Intent s = new Intent(Intent.ACTION_SEND);
                    s.setType(mime);
                    s.putExtra(Intent.EXTRA_STREAM, uri);
                    s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivity(Intent.createChooser(s, "Share " + fileName));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static View statTile(Activity act, ThemePalette theme, String value, String label) {
        LinearLayout box = col(act);
        box.setGravity(Gravity.CENTER);
        box.setBackground(GlassViews.inputSurface(act, theme, 14));
        box.setPadding(dp(act, 6), dp(act, 9), dp(act, 6), dp(act, 9));
        TextView v = text(act, value, 14f, theme.accent, true);
        v.setMaxLines(1);
        v.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(v);
        box.addView(text(act, label, 9.5f, theme.textMuted, false));
        return box;
    }

    private static TextView chipBtn(Activity act, ThemePalette theme, String label, boolean active, Runnable onClick) {
        TextView tv = text(act, label, 11.5f, active ? theme.onAccent : theme.textPrimary, true);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setBackground(active ? GlassViews.accentPill(act, theme, 12) : GlassViews.inputSurface(act, theme, 12));
        tv.setPadding(dp(act, 10), dp(act, 8), dp(act, 10), dp(act, 8));
        tv.setOnClickListener(v -> onClick.run());
        GlassViews.attachPressScale(tv);
        return tv;
    }

    private static LinearLayout glassCard(Activity act, ThemePalette theme, float r) {
        LinearLayout l = new LinearLayout(act);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(GlassViews.glassCard(act, theme, r, true));
        return l;
    }
    private static LinearLayout row(Activity act) { LinearLayout l = new LinearLayout(act); l.setOrientation(LinearLayout.HORIZONTAL); return l; }
    private static LinearLayout col(Activity act) { LinearLayout l = new LinearLayout(act); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private static TextView text(Activity act, String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(act);
        tv.setText(s); tv.setTextSize(sp); tv.setTextColor(color);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return tv;
    }
    private static void spacer(Activity act, ViewGroup p, float hDp) {
        p.addView(new View(act), new LinearLayout.LayoutParams(1, dp(act, hDp)));
    }
    private static LinearLayout.LayoutParams weightLp(float w, float l, float r) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.leftMargin = Math.round(l * 2.5f); lp.rightMargin = Math.round(r * 2.5f); return lp;
    }
    private static int dp(Activity act, float v) { return GlassViews.dp(act, v); }
    private static int withAlpha(int color, int a) { return (a << 24) | (color & 0x00FFFFFF); }
}
