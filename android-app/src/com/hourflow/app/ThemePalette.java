package com.hourflow.app;

import android.graphics.Color;

public class ThemePalette {
    public final String id;
    public final String name;
    public final String tagline;
    public final boolean isLight;
    public final int bgResId;
    public final int bgBase;
    public final int scrimColor;
    public final int glassFill;
    public final int glassStrong;
    public final int glassBorder;
    public final int glassHighlight;
    public final int navFill;
    public final int inputFill;
    public final int textPrimary;
    public final int textSecondary;
    public final int textMuted;
    public final int accent;
    public final int accentSecondary;
    public final int onAccent;
    public final int success;
    public final int warning;
    public final int danger;
    public final int ringTrack;

    public ThemePalette(
            String id, String name, String tagline, boolean isLight,
            int bgResId, int bgBase, int scrimColor,
            int glassFill, int glassStrong, int glassBorder, int glassHighlight,
            int navFill, int inputFill,
            int textPrimary, int textSecondary, int textMuted,
            int accent, int accentSecondary, int onAccent,
            int success, int warning, int danger, int ringTrack) {
        this.id = id;
        this.name = name;
        this.tagline = tagline;
        this.isLight = isLight;
        this.bgResId = bgResId;
        this.bgBase = bgBase;
        this.scrimColor = scrimColor;
        this.glassFill = glassFill;
        this.glassStrong = glassStrong;
        this.glassBorder = glassBorder;
        this.glassHighlight = glassHighlight;
        this.navFill = navFill;
        this.inputFill = inputFill;
        this.textPrimary = textPrimary;
        this.textSecondary = textSecondary;
        this.textMuted = textMuted;
        this.accent = accent;
        this.accentSecondary = accentSecondary;
        this.onAccent = onAccent;
        this.success = success;
        this.warning = warning;
        this.danger = danger;
        this.ringTrack = ringTrack;
    }

    // 1. Liquid Prism — Muted Sapphire, Electric Ice & Soft Violet Glass
    public static final ThemePalette LIQUID_PRISM = new ThemePalette(
            "liquid_prism",
            "Liquid Prism",
            "Refractive sapphire glass",
            false,
            R.drawable.bg_liquid_prism, 0xFF0B1020, 0x55080D1B,
            0xB8111930, 0xD4162140, 0x59BBD4FF, 0x3AFFFFFF,
            0xE60F172D, 0xCC0D1426,
            0xFFF8FAFC, 0xFFE2E8F0, 0xFFB1C0D8,
            0xFF60D5FF, 0xFFA78BFA, 0xFF071525,
            0xFF4ADE80, 0xFFFBBF24, 0xFFFB7185, 0x33FFFFFF
    );

    // 2. Cloud Alabaster — Daylight Porcelain Glass & High-Contrast Slate
    public static final ThemePalette CLOUD_ALABASTER = new ThemePalette(
            "cloud_alabaster",
            "Cloud Alabaster",
            "Airy daylight porcelain",
            true,
            R.drawable.bg_cloud_alabaster, 0xFFEDF2F8, 0x26FFFFFF,
            0xD6FFFFFF, 0xEAFFFFFF, 0xFFFFFFFF, 0xA6FFFFFF,
            0xF0F6F9FD, 0xE8F1F5F9,
            0xFF0F172A, 0xFF283548, 0xFF4E5E74,
            0xFF0284C7, 0xFF6366F1, 0xFFFFFFFF,
            0xFF047857, 0xFFB45309, 0xFFBE123C, 0x220F172A
    );

    // 3. Graphite Titanium — Matte Architectural Charcoal & Glacier Mint
    public static final ThemePalette GRAPHITE_TITANIUM = new ThemePalette(
            "graphite_titanium",
            "Titanium",
            "Matte slate & ice rim",
            false,
            R.drawable.bg_graphite_titanium, 0xFF0E1117, 0x450B0E14,
            0xC0171C24, 0xDA1D2430, 0x4AC8D6E8, 0x2EFFFFFF,
            0xE8131820, 0xCC11161E,
            0xFFF8FAFC, 0xFFD9E1EB, 0xFFA2AFC1,
            0xFF7DD3FC, 0xFF93C5FD, 0xFF071626,
            0xFF5EEAD4, 0xFFFBBF24, 0xFFFB7185, 0x2EFFFFFF
    );

    // 4. Solar Ember — Editorial Warm Espresso & Champagne Gold
    public static final ThemePalette SOLAR_EMBER = new ThemePalette(
            "solar_ember",
            "Solar Ember",
            "Espresso & champagne gold",
            false,
            R.drawable.bg_solar_ember, 0xFF170F13, 0x55120A0E,
            0xBF22161C, 0xDC2C1C23, 0x52FAD9B5, 0x33FFF3E3,
            0xE81C1216, 0xCC181014,
            0xFFFFF8F1, 0xFFF2DFCC, 0xFFC9B09A,
            0xFFFBBF68, 0xFFF08A6C, 0xFF281506,
            0xFF6EE7B7, 0xFFFDE047, 0xFFFF7A8A, 0x30FFFFFF
    );

    // 5. Alpine Sage — Botanical Slate-Pine & Frosted Eucalyptus
    public static final ThemePalette ALPINE_SAGE = new ThemePalette(
            "alpine_sage",
            "Alpine Sage",
            "Calm pine & seafoam mist",
            false,
            R.drawable.bg_alpine_sage, 0xFF0B1615, 0x5207100F,
            0xBC122321, 0xD8172E2B, 0x4DB6EBE2, 0x2EFFFFFF,
            0xE80F1E1C, 0xCC0D1B19,
            0xFFF0FDF9, 0xFFCCF2E8, 0xFF9AC5BA,
            0xFF5EEAD4, 0xFF86EFAC, 0xFF04221E,
            0xFF4ADE80, 0xFFFBBF24, 0xFFFB7185, 0x30FFFFFF
    );

    // 6. Lavender Haze — Digital Pastel Porcelain & Deep Plum Ink
    public static final ThemePalette LAVENDER_HAZE = new ThemePalette(
            "lavender_haze",
            "Lavender Haze",
            "Orchid glass & plum ink",
            true,
            R.drawable.bg_lavender_haze, 0xFFF5EFF8, 0x24FFFFFF,
            0xD8FFFFFF, 0xECFFFFFF, 0xFFFFFFFF, 0xA6FFFFFF,
            0xF0FAF5FD, 0xE8F4EDF8,
            0xFF24112E, 0xFF472C57, 0xFF684D7A,
            0xFF9333EA, 0xFFDB2777, 0xFFFFFFFF,
            0xFF047857, 0xFFB45309, 0xFFBE123C, 0x2224112E
    );

    public static final ThemePalette AURORA_GLASS = LIQUID_PRISM;

    public static final ThemePalette[] ALL = new ThemePalette[] {
            LIQUID_PRISM,
            CLOUD_ALABASTER,
            GRAPHITE_TITANIUM,
            SOLAR_EMBER,
            ALPINE_SAGE,
            LAVENDER_HAZE
    };

    public static ThemePalette byId(String id) {
        if (id != null) {
            for (ThemePalette p : ALL) {
                if (p.id.equals(id)) return p;
            }
            // Seamless upgrade mapping from v1-v3 theme IDs
            if ("aurora_glass".equals(id)) return LIQUID_PRISM;
            if ("frosted_pearl".equals(id)) return CLOUD_ALABASTER;
            if ("obsidian_midnight".equals(id)) return GRAPHITE_TITANIUM;
            if ("sunset_amber".equals(id)) return SOLAR_EMBER;
            if ("emerald_zen".equals(id)) return ALPINE_SAGE;
            if ("sakura_mist".equals(id)) return LAVENDER_HAZE;
        }
        return LIQUID_PRISM;
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }
}
