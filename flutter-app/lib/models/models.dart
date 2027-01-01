import 'package:intl/intl.dart';

enum SilentPolicy { adaptive, respectDnd, always }

enum ChimeSound {
  crystal('Crystal Bell', 'sounds/chime_crystal.wav'),
  marimba('Soft Marimba', 'sounds/chime_marimba.wav'),
  bowl('Singing Bowl', 'sounds/chime_bowl.wav'),
  ping('Gentle Ping', 'sounds/chime_ping.wav');

  final String label;
  final String assetPath;
  const ChimeSound(this.label, this.assetPath);
}

class AppConfig {
  final int intervalMinutes;
  final bool alignToHour;
  final int startHour;
  final int startMinute;
  final int endHour;
  final int endMinute;
  final int activeDaysMask;
  final bool chimeEnabled;
  final ChimeSound chimeSound;
  final bool ttsEnabled;
  final String ttsTemplate;
  final double ttsRate;
  final double ttsPitch;
  final bool vibrateEnabled;
  final SilentPolicy silentPolicy;
  final int snoozeMinutes;
  final String themeId;
  final DateTime? pausedUntil;

  const AppConfig({
    this.intervalMinutes = 60,
    this.alignToHour = true,
    this.startHour = 9,
    this.startMinute = 0,
    this.endHour = 21,
    this.endMinute = 0,
    this.activeDaysMask = 0x7F,
    this.chimeEnabled = true,
    this.chimeSound = ChimeSound.crystal,
    this.ttsEnabled = true,
    this.ttsTemplate = 'It is {time}.',
    this.ttsRate = 0.96,
    this.ttsPitch = 1.0,
    this.vibrateEnabled = true,
    this.silentPolicy = SilentPolicy.adaptive,
    this.snoozeMinutes = 10,
    this.themeId = 'aurora_glass',
    this.pausedUntil,
  });

  bool isPaused(DateTime now) => pausedUntil != null && pausedUntil!.isAfter(now);

  String buildSpeechText(DateTime timestamp) {
    final timeStr = timestamp.minute == 0
        ? DateFormat('h a').format(timestamp)
        : DateFormat('h:mm a').format(timestamp);
    final hourStr = DateFormat('h a').format(timestamp);
    final dayStr = DateFormat('EEEE').format(timestamp);
    final tpl = ttsTemplate.trim().isEmpty ? 'It is {time}.' : ttsTemplate.trim();
    final hasTime = tpl.contains('{time}') || tpl.contains('{hour}');
    final rendered = tpl
        .replaceAll('{time}', timeStr)
        .replaceAll('{hour}', hourStr)
        .replaceAll('{day}', dayStr);
    return hasTime ? rendered : 'It is $timeStr. $rendered';
  }

  DateTime computeNextTrigger(DateTime from) {
    var base = isPaused(from) ? pausedUntil! : from;
    var candidate =
        DateTime(base.year, base.month, base.day, base.hour, base.minute);
    if (alignToHour && intervalMinutes >= 60) {
      candidate = DateTime(
          candidate.year, candidate.month, candidate.day, candidate.hour + 1);
    } else {
      candidate = candidate.add(Duration(minutes: intervalMinutes));
    }
    final startMin = startHour * 60 + startMinute;
    final endMin = endHour * 60 + endMinute;
    for (var i = 0; i < 40; i++) {
      final bit = candidate.weekday - 1;
      final activeDay = (activeDaysMask & (1 << bit)) != 0;
      final curMin = candidate.hour * 60 + candidate.minute;
      if (!activeDay || curMin > endMin) {
        candidate = DateTime(candidate.year, candidate.month, candidate.day + 1,
            startHour, startMinute);
        continue;
      }
      if (curMin < startMin) {
        candidate = DateTime(
            candidate.year, candidate.month, candidate.day, startHour, startMinute);
      }
      if (candidate.isAfter(base)) return candidate;
      candidate = candidate.add(Duration(minutes: intervalMinutes));
    }
    return candidate;
  }

  AppConfig copyWith({
    int? intervalMinutes,
    bool? alignToHour,
    int? startHour,
    int? startMinute,
    int? endHour,
    int? endMinute,
    int? activeDaysMask,
    bool? chimeEnabled,
    ChimeSound? chimeSound,
    bool? ttsEnabled,
    String? ttsTemplate,
    double? ttsRate,
    double? ttsPitch,
    bool? vibrateEnabled,
    SilentPolicy? silentPolicy,
    int? snoozeMinutes,
    String? themeId,
    DateTime? pausedUntil,
    bool clearPause = false,
  }) =>
      AppConfig(
        intervalMinutes: intervalMinutes ?? this.intervalMinutes,
        alignToHour: alignToHour ?? this.alignToHour,
        startHour: startHour ?? this.startHour,
        startMinute: startMinute ?? this.startMinute,
        endHour: endHour ?? this.endHour,
        endMinute: endMinute ?? this.endMinute,
        activeDaysMask: activeDaysMask ?? this.activeDaysMask,
        chimeEnabled: chimeEnabled ?? this.chimeEnabled,
        chimeSound: chimeSound ?? this.chimeSound,
        ttsEnabled: ttsEnabled ?? this.ttsEnabled,
        ttsTemplate: ttsTemplate ?? this.ttsTemplate,
        ttsRate: ttsRate ?? this.ttsRate,
        ttsPitch: ttsPitch ?? this.ttsPitch,
        vibrateEnabled: vibrateEnabled ?? this.vibrateEnabled,
        silentPolicy: silentPolicy ?? this.silentPolicy,
        snoozeMinutes: snoozeMinutes ?? this.snoozeMinutes,
        themeId: themeId ?? this.themeId,
        pausedUntil: clearPause ? null : (pausedUntil ?? this.pausedUntil),
      );
}
