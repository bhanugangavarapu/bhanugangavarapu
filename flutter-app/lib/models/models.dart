import 'dart:convert';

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

class CheckInEntry {
  static const categories = [
    'Deep Work',
    'Meeting',
    'Break',
    'Admin',
    'Personal',
  ];

  final String id;
  final DateTime timestamp;
  final String note;
  final String category;
  final String source; // app | voice | quick_reply | done_action

  const CheckInEntry({
    required this.id,
    required this.timestamp,
    required this.note,
    required this.category,
    this.source = 'app',
  });

  Map<String, dynamic> toJson() => {
        'id': id,
        'timestampMs': timestamp.millisecondsSinceEpoch,
        'note': note,
        'category': category,
        'source': source,
      };

  factory CheckInEntry.fromJson(Map<String, dynamic> json) => CheckInEntry(
        id: json['id'] as String,
        timestamp: DateTime.fromMillisecondsSinceEpoch(json['timestampMs'] as int),
        note: (json['note'] as String?) ?? '',
        category: (json['category'] as String?) ?? 'Deep Work',
        source: (json['source'] as String?) ?? 'app',
      );

  static String encodeList(List<CheckInEntry> entries) =>
      jsonEncode(entries.map((e) => e.toJson()).toList());

  static List<CheckInEntry> decodeList(String raw) {
    final list = jsonDecode(raw) as List<dynamic>;
    return list
        .map((e) => CheckInEntry.fromJson(e as Map<String, dynamic>))
        .toList()
      ..sort((a, b) => b.timestamp.compareTo(a.timestamp));
  }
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
    this.ttsTemplate = 'It is {time}. Quick check-in: what are you working on?',
    this.vibrateEnabled = true,
    this.silentPolicy = SilentPolicy.adaptive,
    this.snoozeMinutes = 10,
    this.themeId = 'aurora_glass',
    this.pausedUntil,
  });

  bool isPaused(DateTime now) => pausedUntil != null && pausedUntil!.isAfter(now);

  DateTime computeNextTrigger(DateTime from) {
    var base = isPaused(from) ? pausedUntil! : from;
    var candidate = DateTime(base.year, base.month, base.day, base.hour, base.minute);
    if (alignToHour && intervalMinutes >= 60) {
      candidate = DateTime(candidate.year, candidate.month, candidate.day, candidate.hour + 1);
    } else {
      candidate = candidate.add(Duration(minutes: intervalMinutes));
    }

    final startMin = startHour * 60 + startMinute;
    final endMin = endHour * 60 + endMinute;

    for (var i = 0; i < 14; i++) {
      final bit = candidate.weekday - 1;
      final activeDay = (activeDaysMask & (1 << bit)) != 0;
      final curMin = candidate.hour * 60 + candidate.minute;
      if (!activeDay || curMin > endMin) {
        candidate = DateTime(
          candidate.year,
          candidate.month,
          candidate.day + 1,
          startHour,
          startMinute,
        );
        continue;
      }
      if (curMin < startMin) {
        candidate = DateTime(
          candidate.year,
          candidate.month,
          candidate.day,
          startHour,
          startMinute,
        );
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
        vibrateEnabled: vibrateEnabled ?? this.vibrateEnabled,
        silentPolicy: silentPolicy ?? this.silentPolicy,
        snoozeMinutes: snoozeMinutes ?? this.snoozeMinutes,
        themeId: themeId ?? this.themeId,
        pausedUntil: clearPause ? null : (pausedUntil ?? this.pausedUntil),
      );
}
