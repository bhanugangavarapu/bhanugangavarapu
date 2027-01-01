import 'package:flutter/material.dart';

class HourFlowTheme {
  final String id;
  final String name;
  final String tagline;
  final bool isLight;
  final Color bgBase;
  final Color orb1;
  final Color orb2;
  final Color orb3;
  final Color glassFill;
  final Color glassStrong;
  final Color glassBorder;
  final Color navFill;
  final Color textPrimary;
  final Color textSecondary;
  final Color textMuted;
  final Color accent;
  final Color accentSecondary;
  final Color onAccent;
  final Color success;
  final Color warning;
  final Color danger;

  const HourFlowTheme({
    required this.id,
    required this.name,
    required this.tagline,
    required this.isLight,
    required this.bgBase,
    required this.orb1,
    required this.orb2,
    required this.orb3,
    required this.glassFill,
    required this.glassStrong,
    required this.glassBorder,
    required this.navFill,
    required this.textPrimary,
    required this.textSecondary,
    required this.textMuted,
    required this.accent,
    required this.accentSecondary,
    required this.onAccent,
    required this.success,
    required this.warning,
    required this.danger,
  });

  static const auroraGlass = HourFlowTheme(
    id: 'aurora_glass',
    name: 'Aurora Glass',
    tagline: 'Cosmic indigo & cyan frost',
    isLight: false,
    bgBase: Color(0xFF070B1E),
    orb1: Color(0xCC1E3A8A),
    orb2: Color(0xBB6D28D9),
    orb3: Color(0x9906B6D4),
    glassFill: Color(0x26FFFFFF),
    glassStrong: Color(0x38FFFFFF),
    glassBorder: Color(0x42FFFFFF),
    navFill: Color(0xCC0F1733),
    textPrimary: Color(0xFFF8FAFC),
    textSecondary: Color(0xCCD5E1F5),
    textMuted: Color(0x8AA6B8D6),
    accent: Color(0xFF38BDF8),
    accentSecondary: Color(0xFFA855F7),
    onAccent: Color(0xFF051324),
    success: Color(0xFF34D399),
    warning: Color(0xFFFBBF24),
    danger: Color(0xFFFB7185),
  );

  static const frostedPearl = HourFlowTheme(
    id: 'frosted_pearl',
    name: 'Frosted Pearl',
    tagline: 'Airy daylight glass & sky',
    isLight: true,
    bgBase: Color(0xFFEAF2FC),
    orb1: Color(0xAA7DD3FC),
    orb2: Color(0x99C4B5FD),
    orb3: Color(0x88FBCFE8),
    glassFill: Color(0x9EFFFFFF),
    glassStrong: Color(0xC8FFFFFF),
    glassBorder: Color(0xD9FFFFFF),
    navFill: Color(0xDCF4F8FF),
    textPrimary: Color(0xFF0F172A),
    textSecondary: Color(0xCC334155),
    textMuted: Color(0x9964748B),
    accent: Color(0xFF0284C7),
    accentSecondary: Color(0xFF7C3AED),
    onAccent: Color(0xFFFFFFFF),
    success: Color(0xFF059669),
    warning: Color(0xFFD97706),
    danger: Color(0xFFE11D48),
  );

  static const obsidianMidnight = HourFlowTheme(
    id: 'obsidian_midnight',
    name: 'Obsidian',
    tagline: 'OLED black & electric blue',
    isLight: false,
    bgBase: Color(0xFF020409),
    orb1: Color(0x880C4A6E),
    orb2: Color(0x661E1B4B),
    orb3: Color(0x55334155),
    glassFill: Color(0x1AFFFFFF),
    glassStrong: Color(0x26FFFFFF),
    glassBorder: Color(0x33FFFFFF),
    navFill: Color(0xD90A0D14),
    textPrimary: Color(0xFFF8FAFC),
    textSecondary: Color(0xCCB8C4D9),
    textMuted: Color(0x807E8CA4),
    accent: Color(0xFF60A5FA),
    accentSecondary: Color(0xFF818CF8),
    onAccent: Color(0xFF031126),
    success: Color(0xFF2DD4BF),
    warning: Color(0xFFF59E0B),
    danger: Color(0xFFF43F5E),
  );

  static const sunsetAmber = HourFlowTheme(
    id: 'sunset_amber',
    name: 'Sunset Amber',
    tagline: 'Warm twilight coral & gold',
    isLight: false,
    bgBase: Color(0xFF1A0B1F),
    orb1: Color(0xCC9D174D),
    orb2: Color(0xBBE11D48),
    orb3: Color(0x99F59E0B),
    glassFill: Color(0x24FFFFFF),
    glassStrong: Color(0x34FFFFFF),
    glassBorder: Color(0x40FFFFFF),
    navFill: Color(0xCC211026),
    textPrimary: Color(0xFFFFF7ED),
    textSecondary: Color(0xDCFDE6D2),
    textMuted: Color(0x99E5BFA4),
    accent: Color(0xFFFBBF24),
    accentSecondary: Color(0xFFFB7185),
    onAccent: Color(0xFF2B1203),
    success: Color(0xFF34D399),
    warning: Color(0xFFFDE047),
    danger: Color(0xFFF87171),
  );

  static const emeraldZen = HourFlowTheme(
    id: 'emerald_zen',
    name: 'Emerald Zen',
    tagline: 'Calm botanical mint & teal',
    isLight: false,
    bgBase: Color(0xFF041414),
    orb1: Color(0xBB065F46),
    orb2: Color(0x990F766E),
    orb3: Color(0x880EA5E9),
    glassFill: Color(0x22FFFFFF),
    glassStrong: Color(0x32FFFFFF),
    glassBorder: Color(0x3EFFFFFF),
    navFill: Color(0xCC071E1D),
    textPrimary: Color(0xFFECFDF5),
    textSecondary: Color(0xCCA7F3D0),
    textMuted: Color(0x8A76C2AA),
    accent: Color(0xFF2DD4BF),
    accentSecondary: Color(0xFF4ADE80),
    onAccent: Color(0xFF02211C),
    success: Color(0xFF4ADE80),
    warning: Color(0xFFFBBF24),
    danger: Color(0xFFFB7185),
  );

  static const sakuraMist = HourFlowTheme(
    id: 'sakura_mist',
    name: 'Sakura Mist',
    tagline: 'Soft blush orchid glass',
    isLight: true,
    bgBase: Color(0xFFFCECF3),
    orb1: Color(0x99F9A8D4),
    orb2: Color(0x88DDD6FE),
    orb3: Color(0x88FDE68A),
    glassFill: Color(0xA8FFFFFF),
    glassStrong: Color(0xD2FFFFFF),
    glassBorder: Color(0xE6FFFFFF),
    navFill: Color(0xE0FFF7FB),
    textPrimary: Color(0xFF2D1229),
    textSecondary: Color(0xCC6B365A),
    textMuted: Color(0x999A6B88),
    accent: Color(0xFFDB2777),
    accentSecondary: Color(0xFF9333EA),
    onAccent: Color(0xFFFFFFFF),
    success: Color(0xFF059669),
    warning: Color(0xFFD97706),
    danger: Color(0xFFE11D48),
  );

  static const all = [
    auroraGlass,
    frostedPearl,
    obsidianMidnight,
    sunsetAmber,
    emeraldZen,
    sakuraMist,
  ];

  static HourFlowTheme byId(String id) =>
      all.firstWhere((t) => t.id == id, orElse: () => auroraGlass);

  static Color categoryColor(String category) => switch (category) {
        'Deep Work' => const Color(0xFF38BDF8),
        'Meeting' => const Color(0xFFA855F7),
        'Break' => const Color(0xFF34D399),
        'Admin' => const Color(0xFFFBBF24),
        'Personal' => const Color(0xFFFB7185),
        _ => const Color(0xFF818CF8),
      };

  static String categoryEmoji(String category) => switch (category) {
        'Deep Work' => '🎯',
        'Meeting' => '💬',
        'Break' => '☕',
        'Admin' => '📋',
        'Personal' => '🌿',
        _ => '⚡',
      };
}
