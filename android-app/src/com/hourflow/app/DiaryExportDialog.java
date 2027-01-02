package com.hourflow.app;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Liquid Glass Export Sheet for HourFlow Diary (v5.1.0):
 *   - Periods: Weekly (Mon–Sun), Monthly, Quarterly (Indian FY: Apr–Jun / Jul–Sep / Oct–Dec / Jan–Mar),
 *     Annual (Calendar Jan–Dec OR Financial Year Apr–Mar toggle), Custom Date Range
 *   - Live preview badge ("24 entries • 8.5 hrs logged")
 *   - Formats: Printable HTML / PDF, Markdown (.md), CSV (.csv)
 *   - Category filter chips, Include Original Telugu toggle, Include Summary Stats toggle
 *   - Destinations: Android Share Sheet OR Save directly to Custom Folder (Exports/)
 */
public class DiaryExportDialog {
    private static final int P_WEEK = 0;
    private static final int P_MONTH = 1;
    private static final int P_QUARTER = 2;
    private static final int P_YEAR = 3;
    private static final int P_CUSTOM = 4;

    private static final int F_HTML = 0;
    private static final int F_MD = 1;
    private static final int F_CSV = 2;

    private final Activity act;
    private final AppConfig cfg;
    private final ThemePalette theme;

    private int period = P_WEEK;
    private int format = F_HTML;
    private boolean fyAnnual = true; // default Indian FY for Annual toggle, user can switch to Calendar
    private String weekAnchorKey;
    private int monthYear;
    private int month0;
    private int fyStartYear;
    private int fyQuarter;
    private int annualYear;
    private String customStartKey;
    private String customEndKey;
    private final Set<String> selectedCats = new HashSet<>(); // empty = ALL
    private boolean includeTelugu = true;
    private boolean includeStats = true;

    private Dialog dialog;
    private LinearLayout contentCol;

    public DiaryExportDialog(Activity act, AppConfig cfg, ThemePalette theme, DiaryTabHelper.State state) {
        this.act = act;
        this.cfg = cfg;
        this.theme = theme;
        String anchor = state.selectedDateKey != null ? state.selectedDateKey : DiaryBlock.todayKey();
        Calendar c = DiaryBlock.calendarFromKey(anchor);
        this.weekAnchorKey = anchor;
        this.monthYear = state.yearMode ? state.selectedYear : c.get(Calendar.YEAR);
        this.month0 = c.get(Calendar.MONTH);
        this.fyStartYear = DiaryStore.fyStartYearForDate(anchor);
        this.fyQuarter = DiaryStore.fyQuarterForDate(anchor);
        this.annualYear = fyAnnual ? fyStartYear : monthYear;
        String[] wk = DiaryStore.weekRangeMonSun(anchor);
        this.customStartKey = wk[0];
        this.customEndKey = wk[1];
    }

    public void show() {
        dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        LinearLayout outer = col();
        outer.setBackground(GlassViews.glassCard(act, theme, 26, true));
        outer.setPadding(dp(16), dp(16), dp(16), dp(14));

        // Header
        LinearLayout hdr = row();
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tc = col();
        tc.addView(text("Export Diary", 18f, theme.textPrimary, true));
        tc.addView(text("Weekly • Monthly • FY Quarterly • Annual • Custom", 11f, theme.textSecondary, false));
        hdr.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView closeBtn = GlassViews.icon(act, R.drawable.ic_close, theme.textSecondary, 20);
        closeBtn.setBackground(GlassViews.inputSurface(act, theme, 20));
        closeBtn.setPadding(dp(9), dp(9), dp(9), dp(9));
        closeBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        GlassViews.attachPressScale(closeBtn);
        hdr.addView(closeBtn);
        outer.addView(hdr);
        spacer(outer, 10);

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        contentCol = col();
        sv.addView(contentCol);
        int maxH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.68f);
        outer.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        rebuild();

        dialog.setContentView(outer);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(act.getResources().getDisplayMetrics().widthPixels - dp(20), dp(520));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
        }
        dialog.show();
    }

    private void rebuild() {
        contentCol.removeAllViews();

        // 1. Period selector row
        contentCol.addView(sectionLabel("PERIOD"));
        spacer(contentCol, 5);
        LinearLayout pRow = row();
        String[] pLabels = new String[] {"Week", "Month", "Quarter", "Year", "Custom"};
        for (int i = 0; i < pLabels.length; i++) {
            final int pi = i;
            boolean sel = (period == i);
            TextView tv = pill(pLabels[i], sel);
            tv.setOnClickListener(v -> { period = pi; rebuild(); });
            pRow.addView(tv, weightLp(1f, i == 0 ? 0 : 2, i == 4 ? 0 : 2));
        }
        contentCol.addView(pRow);
        spacer(contentCol, 10);

        // 2. Sub-period navigator
        DiaryStore.ExportOptions opts = buildCurrentOptions();
        if (period == P_CUSTOM) {
            LinearLayout cRow = row();
            TextView sBtn = chipBtn("From: " + shortDate(customStartKey), () -> pickDate(customStartKey, k -> {
                customStartKey = k;
                if (customStartKey.compareTo(customEndKey) > 0) customEndKey = k;
                rebuild();
            }));
            TextView eBtn = chipBtn("To: " + shortDate(customEndKey), () -> pickDate(customEndKey, k -> {
                customEndKey = k;
                if (customEndKey.compareTo(customStartKey) < 0) customStartKey = k;
                rebuild();
            }));
            cRow.addView(sBtn, weightLp(1f, 0, 4));
            cRow.addView(eBtn, weightLp(1f, 4, 0));
            contentCol.addView(cRow);
        } else {
            LinearLayout nav = row();
            nav.setGravity(Gravity.CENTER_VERTICAL);
            nav.setBackground(GlassViews.inputSurface(act, theme, 16));
            nav.setPadding(dp(6), dp(6), dp(6), dp(6));

            nav.addView(chipBtn("◀", () -> stepPeriod(-1)));
            TextView pLbl = text(opts.title.replace("HourFlow Diary — ", ""), 13f, theme.textPrimary, true);
            pLbl.setGravity(Gravity.CENTER);
            pLbl.setMaxLines(1);
            pLbl.setEllipsize(TextUtils.TruncateAt.END);
            nav.addView(pLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            nav.addView(chipBtn("▶", () -> stepPeriod(1)));
            contentCol.addView(nav);

            if (period == P_YEAR) {
                spacer(contentCol, 6);
                LinearLayout yMode = row();
                TextView fyBtn = pill("FY (Apr–Mar)", fyAnnual);
                fyBtn.setOnClickListener(v -> {
                    if (!fyAnnual) {
                        fyAnnual = true;
                        annualYear = DiaryStore.fyStartYearForDate(weekAnchorKey);
                        rebuild();
                    }
                });
                TextView calBtn = pill("Calendar (Jan–Dec)", !fyAnnual);
                calBtn.setOnClickListener(v -> {
                    if (fyAnnual) {
                        fyAnnual = false;
                        annualYear = DiaryBlock.yearFromKey(weekAnchorKey);
                        rebuild();
                    }
                });
                yMode.addView(fyBtn, weightLp(1f, 0, 3));
                yMode.addView(calBtn, weightLp(1f, 3, 0));
                contentCol.addView(yMode);
            }
        }
        spacer(contentCol, 8);

        // Live preview badge
        List<DiaryBlock> matching = DiaryStore.loadForOptions(act, opts);
        DiaryStore.ExportSummary sum = DiaryStore.summarize(matching);
        boolean hasEntries = !matching.isEmpty();
        int badgeColor = hasEntries ? theme.success : theme.warning;
        TextView preview = text(hasEntries
                ? (sum.entryCount + " entries  •  " + String.format(Locale.US, "%.2f hrs logged", sum.totalSlots * 0.25)
                + "  (" + shortDate(opts.startDateKey) + " – " + shortDate(opts.endDateKey) + ")")
                : "No entries logged in this range", 11.5f, badgeColor, true);
        preview.setGravity(Gravity.CENTER);
        preview.setBackground(GlassViews.tintedPill(act, badgeColor, 14, 34, 100));
        preview.setPadding(dp(10), dp(8), dp(10), dp(8));
        contentCol.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spacer(contentCol, 12);

        // 3. Format Selector
        contentCol.addView(sectionLabel("FORMAT"));
        spacer(contentCol, 5);
        LinearLayout fRow = row();
        String[] fLabels = new String[] {"HTML / PDF", "Markdown (.md)", "CSV (.csv)"};
        for (int i = 0; i < 3; i++) {
            final int fi = i;
            TextView tv = pill(fLabels[i], format == i);
            tv.setOnClickListener(v -> { format = fi; rebuild(); });
            fRow.addView(tv, weightLp(1f, i == 0 ? 0 : 3, i == 2 ? 0 : 3));
        }
        contentCol.addView(fRow);
        spacer(contentCol, 12);

        // 4. Category Filter Chips
        contentCol.addView(sectionLabel("CATEGORY FILTER (TAP TO LIMIT)"));
        spacer(contentCol, 5);
        TextView allCat = pill("All Categories", selectedCats.isEmpty());
        allCat.setOnClickListener(v -> { selectedCats.clear(); rebuild(); });
        contentCol.addView(allCat, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spacer(contentCol, 6);
        for (int i = 0; i < DiaryBlock.CATEGORIES.length; i += 4) {
            LinearLayout cr = row();
            for (int j = 0; j < 4 && (i + j) < DiaryBlock.CATEGORIES.length; j++) {
                final String cat = DiaryBlock.CATEGORIES[i + j];
                boolean sel = selectedCats.contains(cat);
                int cc = DiaryBlock.categoryColor(cat);
                TextView tv = text(cat, 10.5f, sel ? Color.WHITE : theme.textSecondary, sel);
                tv.setGravity(Gravity.CENTER);
                tv.setMaxLines(1);
                tv.setPadding(dp(4), dp(7), dp(4), dp(7));
                tv.setBackground(sel ? GlassViews.tintedPill(act, cc, 11, 165, 220) : GlassViews.inputSurface(act, theme, 11));
                tv.setOnClickListener(v -> {
                    if (selectedCats.contains(cat)) selectedCats.remove(cat);
                    else selectedCats.add(cat);
                    rebuild();
                });
                GlassViews.attachPressScale(tv);
                cr.addView(tv, weightLp(1f, j == 0 ? 0 : 3, j == 3 ? 0 : 3));
            }
            contentCol.addView(cr);
            if (i + 4 < DiaryBlock.CATEGORIES.length) spacer(contentCol, 5);
        }
        spacer(contentCol, 12);

        // 5. Options Toggles
        contentCol.addView(toggleRow("Include Original Telugu", "Keep Telugu transcript below English", includeTelugu, v -> includeTelugu = v));
        spacer(contentCol, 6);
        contentCol.addView(toggleRow("Include Summary Stats", "Total hours, categories & moods header", includeStats, v -> includeStats = v));
        spacer(contentCol, 14);

        // 6. Export Actions
        LinearLayout actRow = row();
        LinearLayout shareBtn = solidIconBtn(R.drawable.ic_share, "Share Export", hasEntries);
        shareBtn.setOnClickListener(v -> {
            if (!hasEntries) { toast("No entries to export in this range"); return; }
            runExport(opts, false);
        });
        actRow.addView(shareBtn, weightLp(1.1f, 0, 4));

        boolean hasFolder = cfg.hasCustomStorage();
        LinearLayout saveBtn = row();
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setBackground(GlassViews.tintedPill(act, hasEntries && hasFolder ? theme.accentSecondary : theme.textMuted, 18, 40, 120));
        saveBtn.setPadding(dp(10), dp(12), dp(10), dp(12));
        saveBtn.addView(GlassViews.icon(act, R.drawable.ic_folder, hasEntries && hasFolder ? theme.accentSecondary : theme.textMuted, 16), marginRight(6));
        TextView sLbl = text("Save to Folder", 12.5f, hasEntries && hasFolder ? theme.textPrimary : theme.textMuted, true);
        sLbl.setMaxLines(1);
        saveBtn.addView(sLbl);
        saveBtn.setOnClickListener(v -> {
            if (!hasFolder) { toast("Set a folder in Settings → Storage Location first"); return; }
            if (!hasEntries) { toast("No entries to export in this range"); return; }
            runExport(opts, true);
        });
        GlassViews.attachPressScale(saveBtn);
        actRow.addView(saveBtn, weightLp(1f, 4, 0));
        contentCol.addView(actRow);

        if (!hasFolder) {
            spacer(contentCol, 5);
            contentCol.addView(text("Tip: Choose a folder in Settings → Storage Location to enable direct saving to Exports/.", 10.5f, theme.textMuted, false));
        }
    }

    private void runExport(DiaryStore.ExportOptions opts, boolean saveToFolder) {
        String ext, mime, content;
        if (format == F_HTML) {
            ext = ".html";
            mime = "text/html";
            content = DiaryStore.exportPrintableHtml(act, opts);
        } else if (format == F_MD) {
            ext = ".md";
            mime = "text/markdown";
            content = DiaryStore.exportMarkdown(act, opts);
        } else {
            ext = ".csv";
            mime = "text/csv";
            content = DiaryStore.exportCsv(act, opts);
        }
        String fileName = "HourFlow_Diary_" + opts.fileSlug + ext;
        if (saveToFolder) {
            StorageMirror.writeExportToCustomFolderAsync(act, fileName, content, mime, (ok, msg) -> {
                toast(msg);
                if (ok && dialog != null && dialog.isShowing()) dialog.dismiss();
            });
            return;
        }
        File f = NoteStore.writeExportFile(act, fileName, content);
        if (f == null) { toast("Export failed"); return; }
        Uri uri = ExportProvider.uriForExport(f.getName());
        Intent s = new Intent(Intent.ACTION_SEND);
        s.setType(mime);
        s.putExtra(Intent.EXTRA_STREAM, uri);
        s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        act.startActivity(Intent.createChooser(s, "Share " + fileName));
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    private void stepPeriod(int delta) {
        if (period == P_WEEK) {
            Calendar c = DiaryBlock.calendarFromKey(weekAnchorKey);
            c.add(Calendar.DAY_OF_YEAR, 7 * delta);
            weekAnchorKey = DiaryBlock.keyFromCalendar(c);
        } else if (period == P_MONTH) {
            Calendar c = Calendar.getInstance();
            c.set(monthYear, month0, 1, 12, 0, 0);
            c.add(Calendar.MONTH, delta);
            monthYear = c.get(Calendar.YEAR);
            month0 = c.get(Calendar.MONTH);
        } else if (period == P_QUARTER) {
            fyQuarter += delta;
            while (fyQuarter > 4) { fyQuarter -= 4; fyStartYear++; }
            while (fyQuarter < 1) { fyQuarter += 4; fyStartYear--; }
        } else if (period == P_YEAR) {
            annualYear += delta;
        }
        rebuild();
    }

    private DiaryStore.ExportOptions buildCurrentOptions() {
        DiaryStore.ExportOptions o = new DiaryStore.ExportOptions();
        o.includeTelugu = includeTelugu;
        o.includeStats = includeStats;
        o.allowedCategories = selectedCats.isEmpty() ? null : new HashSet<>(selectedCats);
        if (period == P_WEEK) {
            String[] r = DiaryStore.weekRangeMonSun(weekAnchorKey);
            o.startDateKey = r[0];
            o.endDateKey = r[1];
            o.title = "HourFlow Diary — " + shortDate(r[0]) + " – " + shortDate(r[1]);
            o.fileSlug = "Week_" + r[0] + "_to_" + r[1];
        } else if (period == P_MONTH) {
            String[] r = DiaryStore.monthRange(monthYear, month0);
            String mName = new DateFormatSymbols(Locale.getDefault()).getMonths()[month0];
            o.startDateKey = r[0];
            o.endDateKey = r[1];
            o.title = "HourFlow Diary — " + mName + " " + monthYear;
            o.fileSlug = String.format(Locale.US, "%04d_%02d", monthYear, month0 + 1);
        } else if (period == P_QUARTER) {
            String[] r = DiaryStore.fyQuarterRange(fyStartYear, fyQuarter);
            String qRange = fyQuarter == 1 ? "Apr–Jun" : (fyQuarter == 2 ? "Jul–Sep" : (fyQuarter == 3 ? "Oct–Dec" : "Jan–Mar"));
            String fyLabel = String.format(Locale.US, "FY %d–%02d", fyStartYear, (fyStartYear + 1) % 100);
            o.startDateKey = r[0];
            o.endDateKey = r[1];
            o.title = "HourFlow Diary — " + fyLabel + " Q" + fyQuarter + " (" + qRange + ")";
            o.fileSlug = String.format(Locale.US, "FY%02d-%02d_Q%d", fyStartYear % 100, (fyStartYear + 1) % 100, fyQuarter);
        } else if (period == P_YEAR) {
            String[] r = DiaryStore.annualRange(annualYear, fyAnnual);
            o.startDateKey = r[0];
            o.endDateKey = r[1];
            if (fyAnnual) {
                String fyLabel = String.format(Locale.US, "FY %d–%02d", annualYear, (annualYear + 1) % 100);
                o.title = "HourFlow Diary — " + fyLabel + " (Apr–Mar)";
                o.fileSlug = String.format(Locale.US, "FY%02d-%02d", annualYear % 100, (annualYear + 1) % 100);
            } else {
                o.title = "HourFlow Diary — " + annualYear;
                o.fileSlug = String.valueOf(annualYear);
            }
        } else {
            o.startDateKey = customStartKey;
            o.endDateKey = customEndKey;
            o.title = "HourFlow Diary — " + shortDate(customStartKey) + " – " + shortDate(customEndKey);
            o.fileSlug = "Custom_" + customStartKey + "_to_" + customEndKey;
        }
        return o;
    }

    private interface DateCb { void onPicked(String dateKey); }
    private void pickDate(String currentKey, final DateCb cb) {
        Calendar c = DiaryBlock.calendarFromKey(currentKey);
        new DatePickerDialog(act, (v, y, m, d) -> {
            Calendar chosen = Calendar.getInstance();
            chosen.set(y, m, d);
            cb.onPicked(DiaryBlock.keyFromCalendar(chosen));
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private String shortDate(String key) {
        Calendar c = DiaryBlock.calendarFromKey(key);
        return new SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(c.getTime());
    }

    private interface BoolCb { void onChange(boolean v); }
    private View toggleRow(String title, String sub, boolean initial, final BoolCb cb) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(GlassViews.inputSurface(act, theme, 14));
        r.setPadding(dp(12), dp(8), dp(10), dp(8));
        LinearLayout tc = col();
        tc.addView(text(title, 12.5f, theme.textPrimary, true));
        tc.addView(text(sub, 10.5f, theme.textSecondary, false));
        r.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(act);
        sw.setChecked(initial);
        sw.setOnCheckedChangeListener((b, isChecked) -> cb.onChange(isChecked));
        r.addView(sw);
        return r;
    }

    private LinearLayout solidIconBtn(int iconRes, String label, boolean enabled) {
        LinearLayout b = row();
        b.setGravity(Gravity.CENTER);
        b.setBackground(enabled ? GlassViews.accentPill(act, theme, 18) : GlassViews.inputSurface(act, theme, 18));
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        b.addView(GlassViews.icon(act, iconRes, enabled ? theme.onAccent : theme.textMuted, 16), marginRight(6));
        TextView tv = text(label, 12.5f, enabled ? theme.onAccent : theme.textMuted, true);
        tv.setMaxLines(1);
        b.addView(tv);
        GlassViews.attachPressScale(b);
        return b;
    }

    private TextView pill(String label, boolean sel) {
        TextView tv = text(label, 11f, sel ? theme.onAccent : theme.textSecondary, sel);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setBackground(sel ? GlassViews.accentPill(act, theme, 12) : GlassViews.inputSurface(act, theme, 12));
        tv.setPadding(dp(6), dp(8), dp(6), dp(8));
        GlassViews.attachPressScale(tv);
        return tv;
    }

    private TextView chipBtn(String label, Runnable onClick) {
        TextView tv = text(label, 12f, theme.textPrimary, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(GlassViews.inputSurface(act, theme, 12));
        tv.setPadding(dp(12), dp(8), dp(12), dp(8));
        tv.setOnClickListener(v -> onClick.run());
        GlassViews.attachPressScale(tv);
        return tv;
    }

    private TextView sectionLabel(String s) {
        TextView tv = text(s, 10f, theme.textMuted, true);
        tv.setLetterSpacing(0.08f);
        return tv;
    }
    private LinearLayout row() { LinearLayout l = new LinearLayout(act); l.setOrientation(LinearLayout.HORIZONTAL); return l; }
    private LinearLayout col() { LinearLayout l = new LinearLayout(act); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private TextView text(String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(act);
        tv.setText(s); tv.setTextSize(sp); tv.setTextColor(color);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return tv;
    }
    private void spacer(ViewGroup p, float hDp) { p.addView(new View(act), new LinearLayout.LayoutParams(1, dp(hDp))); }
    private LinearLayout.LayoutParams weightLp(float w, float l, float r) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.leftMargin = dp(l); lp.rightMargin = dp(r); return lp;
    }
    private LinearLayout.LayoutParams marginRight(float r) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(r); return lp;
    }
    private int dp(float v) { return GlassViews.dp(act, v); }
    private void toast(String m) { Toast.makeText(act, m, Toast.LENGTH_SHORT).show(); }
}
