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

  static const liquidPrism = HourFlowTheme(
    id: 'liquid_prism',
    name: 'Liquid Prism',
    tagline: 'Refractive sapphire glass',
    isLight: false,
    bgBase: Color(0xFF0B1020),
    orb1: Color(0xCC1D4ED8),
    orb2: Color(0xAA6D28D9),
    orb3: Color(0x990891B2),
    glassFill: Color(0xB8111930),
    glassStrong: Color(0xD4162140),
    glassBorder: Color(0x59BBD4FF),
    navFill: Color(0xE60F172D),
    textPrimary: Color(0xFFF8FAFC),
    textSecondary: Color(0xFFE2E8F0),
    textMuted: Color(0xFFB1C0D8),
    accent: Color(0xFF60D5FF),
    accentSecondary: Color(0xFFA78BFA),
    onAccent: Color(0xFF071525),
    success: Color(0xFF4ADE80),
    warning: Color(0xFFFBBF24),
    danger: Color(0xFFFB7185),
  );

  static const cloudAlabaster = HourFlowTheme(
    id: 'cloud_alabaster',
    name: 'Cloud Alabaster',
    tagline: 'Airy daylight porcelain',
    isLight: true,
    bgBase: Color(0xFFEDF2F8),
    orb1: Color(0x99BAE6FD),
    orb2: Color(0x88DDD6FE),
    orb3: Color(0x77E2E8F0),
    glassFill: Color(0xD6FFFFFF),
    glassStrong: Color(0xEAFFFFFF),
    glassBorder: Color(0xFFFFFFFF),
    navFill: Color(0xF0F6F9FD),
    textPrimary: Color(0xFF0F172A),
    textSecondary: Color(0xFF283548),
    textMuted: Color(0xFF4E5E74),
    accent: Color(0xFF0284C7),
    accentSecondary: Color(0xFF6366F1),
    onAccent: Color(0xFFFFFFFF),
    success: Color(0xFF047857),
    warning: Color(0xFFB45309),
    danger: Color(0xFFBE123C),
  );

  static const graphiteTitanium = HourFlowTheme(
    id: 'graphite_titanium',
    name: 'Titanium',
    tagline: 'Matte slate & ice rim',
    isLight: false,
    bgBase: Color(0xFF0E1117),
    orb1: Color(0x66334155),
    orb2: Color(0x551E293B),
    orb3: Color(0x4438BDF8),
    glassFill: Color(0xC0171C24),
    glassStrong: Color(0xDA1D2430),
    glassBorder: Color(0x4AC8D6E8),
    navFill: Color(0xE8131820),
    textPrimary: Color(0xFFF8FAFC),
    textSecondary: Color(0xFFD9E1EB),
    textMuted: Color(0xFFA2AFC1),
    accent: Color(0xFF7DD3FC),
    accentSecondary: Color(0xFF93C5FD),
    onAccent: Color(0xFF071626),
    success: Color(0xFF5EEAD4),
    warning: Color(0xFFFBBF24),
    danger: Color(0xFFFB7185),
  );

  static const solarEmber = HourFlowTheme(
    id: 'solar_ember',
    name: 'Solar Ember',
    tagline: 'Espresso & champagne gold',
    isLight: false,
    bgBase: Color(0xFF170F13),
    orb1: Color(0xAA7C2D12),
    orb2: Color(0x8892400E),
    orb3: Color(0x66831843),
    glassFill: Color(0xBF22161C),
    glassStrong: Color(0xDC2C1C23),
    glassBorder: Color(0x52FAD9B5),
    navFill: Color(0xE81C1216),
    textPrimary: Color(0xFFFFF8F1),
    textSecondary: Color(0xFFF2DFCC),
    textMuted: Color(0xFFC9B09A),
    accent: Color(0xFFFBBF68),
    accentSecondary: Color(0xFFF08A6C),
    onAccent: Color(0xFF281506),
    success: Color(0xFF6EE7B7),
    warning: Color(0xFFFDE047),
    danger: Color(0xFFFF7A8A),
  );

  static const alpineSage = HourFlowTheme(
    id: 'alpine_sage',
    name: 'Alpine Sage',
    tagline: 'Calm pine & seafoam mist',
    isLight: false,
    bgBase: Color(0xFF0B1615),
    orb1: Color(0xAA115E59),
    orb2: Color(0x8814532D),
    orb3: Color(0x660E7490),
    glassFill: Color(0xBC122321),
    glassStrong: Color(0xD8172E2B),
    glassBorder: Color(0x4DB6EBE2),
    navFill: Color(0xE80F1E1C),
    textPrimary: Color(0xFFF0FDF9),
    textSecondary: Color(0xFFCCF2E8),
    textMuted: Color(0xFF9AC5BA),
    accent: Color(0xFF5EEAD4),
    accentSecondary: Color(0xFF86EFAC),
    onAccent: Color(0xFF04221E),
    success: Color(0xFF4ADE80),
    warning: Color(0xFFFBBF24),
    danger: Color(0xFFFB7185),
  );

  static const lavenderHaze = HourFlowTheme(
    id: 'lavender_haze',
    name: 'Lavender Haze',
    tagline: 'Orchid glass & plum ink',
    isLight: true,
    bgBase: Color(0xFFF5EFF8),
    orb1: Color(0x88E9D5FF),
    orb2: Color(0x77FBCFE8),
    orb3: Color(0x66DDD6FE),
    glassFill: Color(0xD8FFFFFF),
    glassStrong: Color(0xECFFFFFF),
    glassBorder: Color(0xFFFFFFFF),
    navFill: Color(0xF0FAF5FD),
    textPrimary: Color(0xFF24112E),
    textSecondary: Color(0xFF472C57),
    textMuted: Color(0xFF684D7A),
    accent: Color(0xFF9333EA),
    accentSecondary: Color(0xFFDB2777),
    onAccent: Color(0xFFFFFFFF),
    success: Color(0xFF047857),
    warning: Color(0xFFB45309),
    danger: Color(0xFFBE123C),
  );

  static const all = [
    liquidPrism,
    cloudAlabaster,
    graphiteTitanium,
    solarEmber,
    alpineSage,
    lavenderHaze,
  ];

  static HourFlowTheme byId(String id) =>
      all.firstWhere((t) => t.id == id, orElse: () => liquidPrism);
}
