import 'package:intl/intl.dart';

import '../models/models.dart';

class HourFlowExporter {
  static String toCsv(List<CheckInEntry> entries) {
    final sb = StringBuffer('id,date,time,category,source,note\n');
    for (final e in entries) {
      final d = DateFormat('yyyy-MM-dd').format(e.timestamp);
      final t = DateFormat('h:mm a').format(e.timestamp);
      final note = e.note.replaceAll('"', '""').replaceAll('\n', ' ');
      sb.writeln('${e.id},$d,$t,"${e.category}","${e.source}","$note"');
    }
    return sb.toString();
  }

  static String toMarkdown(List<CheckInEntry> entries) {
    final sb = StringBuffer('# HourFlow — Productivity Log\n\n');
    sb.writeln('Total check-ins: **${entries.length}**\n');
    for (final e in entries) {
      final stamp = DateFormat('EEE, MMM d • h:mm a').format(e.timestamp);
      sb.writeln('- **$stamp** [${e.category}] ${e.note}');
    }
    return sb.toString();
  }

  static int computeStreak(List<CheckInEntry> entries) {
    final days = entries
        .map((e) => DateFormat('yyyy-MM-dd').format(e.timestamp))
        .toSet();
    var cursor = DateTime.now();
    if (!days.contains(DateFormat('yyyy-MM-dd').format(cursor))) {
      cursor = cursor.subtract(const Duration(days: 1));
    }
    var streak = 0;
    while (days.contains(DateFormat('yyyy-MM-dd').format(cursor))) {
      streak++;
      cursor = cursor.subtract(const Duration(days: 1));
    }
    return streak;
  }
}
