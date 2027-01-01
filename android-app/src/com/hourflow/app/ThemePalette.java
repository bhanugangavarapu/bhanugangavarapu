package com.hourflow.app;

import android.graphics.Color;

public class ThemePalette {
    public final String id;
    public final String name;
    public final String tagline;
    public final boolean isLight;
    public final int bgBase;
    public final int orb1;
    public final int orb2;
    public final int orb3;
    public final int glassFill;
    public final int glassStrong;
    public final int glassBorder;
    public final int glassHighlight;
    public final int navFill;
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
            int bgBase, int orb1, int orb2, int orb3,
            int glassFill, int glassStrong, int glassBorder, int glassHighlight, int navFill,
            int textPrimary, int textSecondary, int textMuted,
            int accent, int accentSecondary, int onAccent,
            int success, int warning, int danger, int ringTrack) {
        this.id = id;
        this.name = name;
        this.tagline = tagline;
        this.isLight = isLight;
        this.bgBase = bgBase;
        this.orb1 = orb1;
        this.orb2 = orb2;
        this.orb3 = orb3;
        this.glassFill = glassFill;
        this.glassStrong = glassStrong;
        this.glassBorder = glassBorder;
        this.glassHighlight = glassHighlight;
        this.navFill = navFill;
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

    public static final ThemePalette AURORA_GLASS = new ThemePalette(
            "aurora_glass",
            "Aurora Glass",
            "Cosmic indigo & cyan frost",
            false,
            0xFF070B1E, 0xCC1E3A8A, 0xBB6D28D9, 0x9906B6D4,
            0x26FFFFFF, 0x38FFFFFF, 0x42FFFFFF, 0x30FFFFFF, 0xCC0F1733,
            0xFFF8FAFC, 0xCCD5E1F5, 0x8AA6B8D6,
            0xFF38BDF8, 0xFFA855F7, 0xFF051324,
            0xFF34D399, 0xFFFBBF24, 0xFFFB7185, 0x26FFFFFF
    );

    public static final ThemePalette FROSTED_PEARL = new ThemePalette(
            "frosted_pearl",
            "Frosted Pearl",
            "Airy daylight glass & sky",
            true,
            0xFFEAF2FC, 0xAA7DD3FC, 0x99C4B5FD, 0x88FBCFE8,
            0x9EFFFFFF, 0xC8FFFFFF, 0xD9FFFFFF, 0x80FFFFFF, 0xDCF4F8FF,
            0xFF0F172A, 0xCC334155, 0x9964748B,
            0xFF0284C7, 0xFF7C3AED, 0xFFFFFFFF,
            0xFF059669, 0xFFD97706, 0xFFE11D48, 0x1F0F172A
    );

    public static final ThemePalette OBSIDIAN_MIDNIGHT = new ThemePalette(
            "obsidian_midnight",
            "Obsidian",
            "OLED black & electric blue",
            false,
            0xFF020409, 0x880C4A6E, 0x661E1B4B, 0x55334155,
            0x1AFFFFFF, 0x26FFFFFF, 0x33FFFFFF, 0x22FFFFFF, 0xD90A0D14,
            0xFFF8FAFC, 0xCCB8C4D9, 0x807E8CA4,
            0xFF60A5FA, 0xFF818CF8, 0xFF031126,
            0xFF2DD4BF, 0xFFF59E0B, 0xFFF43F5E, 0x24FFFFFF
    );

    public static final ThemePalette SUNSET_AMBER = new ThemePalette(
            "sunset_amber",
            "Sunset Amber",
            "Warm twilight coral & gold",
            false,
            0xFF1A0B1F, 0xCC9D174D, 0xBBE11D48, 0x99F59E0B,
            0x24FFFFFF, 0x34FFFFFF, 0x40FFFFFF, 0x2EFFFFFF, 0xCC211026,
            0xFFFFF7ED, 0xDCFDE6D2, 0x99E5BFA4,
            0xFFFBBF24, 0xFFFB7185, 0xFF2B1203,
            0xFF34D399, 0xFFFDE047, 0xFFF87171, 0x26FFFFFF
    );

    public static final ThemePalette EMERALD_ZEN = new ThemePalette(
            "emerald_zen",
            "Emerald Zen",
            "Calm botanical mint & teal",
            false,
            0xFF041414, 0xBB065F46, 0x990F766E, 0x880EA5E9,
            0x22FFFFFF, 0x32FFFFFF, 0x3EFFFFFF, 0x2AFFFFFF, 0xCC071E1D,
            0xFFECFDF5, 0xCCA7F3D0, 0x8A76C2AA,
            0xFF2DD4BF, 0xFF4ADE80, 0xFF02211C,
            0xFF4ADE80, 0xFFFBBF24, 0xFFFB7185, 0x24FFFFFF
    );

    public static final ThemePalette SAKURA_MIST = new ThemePalette(
            "sakura_mist",
            "Sakura Mist",
            "Soft blush orchid glass",
            true,
            0xFFFCECF3, 0x99F9A8D4, 0x88DDD6FE, 0x88FDE68A,
            0xA8FFFFFF, 0xD2FFFFFF, 0xE6FFFFFF, 0x88FFFFFF, 0xE0FFF7FB,
            0xFF2D1229, 0xCC6B365A, 0x999A6B88,
            0xFFDB2777, 0xFF9333EA, 0xFFFFFFFF,
            0xFF059669, 0xFFD97706, 0xFFE11D48, 0x202D1229
    );

    public static final ThemePalette[] ALL = new ThemePalette[] {
            AURORA_GLASS,
            FROSTED_PEARL,
            OBSIDIAN_MIDNIGHT,
            SUNSET_AMBER,
            EMERALD_ZEN,
            SAKURA_MIST
    };

    public static ThemePalette byId(String id) {
        if (id != null) {
            for (ThemePalette p : ALL) {
                if (p.id.equals(id)) return p;
            }
        }
        return AURORA_GLASS;
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    public static int categoryColor(String category) {
        if (category == null) return 0xFF38BDF8;
        switch (category) {
            case "Deep Work": return 0xFF38BDF8;
            case "Meeting": return 0xFFA855F7;
            case "Break": return 0xFF34D399;
            case "Admin": return 0xFFFBBF24;
            case "Personal": return 0xFFFB7185;
            default: return 0xFF818CF8;
        }
    }

    public static String categoryEmoji(String category) {
        if (category == null) return "⚡";
        switch (category) {
            case "Deep Work": return "🎯";
            case "Meeting": return "💬";
            case "Break": return "☕";
            case "Admin": return "📋";
            case "Personal": return "🌿";
            default: return "⚡";
        }
    }
}
