import 'package:flutter/material.dart';

enum TaskStatus { todo, inProgress, done }

enum TaskPriority { low, medium, high }

class ChecklistEntry {
  final String id;
  final String text;
  final bool done;

  const ChecklistEntry({required this.id, required this.text, this.done = false});
}

class NoteItem {
  static const categories = [
    'Idea',
    'Decision',
    'Stakeholder',
    'Backlog',
    'Bug',
    'Follow-up',
  ];

  final String id;
  final String title;
  final String body;
  final String transcript;
  final String? audioPath;
  final Duration audioDuration;
  final bool isTask;
  final TaskStatus status;
  final TaskPriority priority;
  final DateTime? dueAt;
  final DateTime? reminderAt;
  final String category;
  final String project;
  final String delegateTo;
  final bool isPinned;
  final bool isArchived;
  final List<ChecklistEntry> checklist;
  final DateTime createdAt;
  final DateTime updatedAt;

  const NoteItem({
    required this.id,
    this.title = '',
    this.body = '',
    this.transcript = '',
    this.audioPath,
    this.audioDuration = Duration.zero,
    this.isTask = false,
    this.status = TaskStatus.todo,
    this.priority = TaskPriority.medium,
    this.dueAt,
    this.reminderAt,
    this.category = 'Idea',
    this.project = '',
    this.delegateTo = '',
    this.isPinned = false,
    this.isArchived = false,
    this.checklist = const [],
    required this.createdAt,
    required this.updatedAt,
  });

  bool get hasAudio => audioPath != null && audioPath!.isNotEmpty;

  String get displayTitle {
    if (title.trim().isNotEmpty) return title.trim();
    if (body.trim().isNotEmpty) return body.trim().split('\n').first;
    if (transcript.trim().isNotEmpty) return transcript.trim();
    if (hasAudio) return 'Voice Note (${formatDuration(audioDuration)})';
    if (checklist.isNotEmpty) return checklist.first.text;
    return 'Untitled Note';
  }

  static String formatDuration(Duration d) {
    final m = d.inMinutes;
    final s = d.inSeconds.remainder(60).toString().padLeft(2, '0');
    return '$m:$s';
  }

  static Color priorityColor(TaskPriority p) => switch (p) {
        TaskPriority.high => const Color(0xFFFB7185),
        TaskPriority.medium => const Color(0xFFFBBF24),
        TaskPriority.low => const Color(0xFF2DD4BF),
      };

  NoteItem copyWith({
    String? title,
    String? body,
    String? transcript,
    bool? isTask,
    TaskStatus? status,
    TaskPriority? priority,
    DateTime? dueAt,
    DateTime? reminderAt,
    String? category,
    String? project,
    String? delegateTo,
    bool? isPinned,
    bool? isArchived,
    List<ChecklistEntry>? checklist,
  }) =>
      NoteItem(
        id: id,
        title: title ?? this.title,
        body: body ?? this.body,
        transcript: transcript ?? this.transcript,
        audioPath: audioPath,
        audioDuration: audioDuration,
        isTask: isTask ?? this.isTask,
        status: status ?? this.status,
        priority: priority ?? this.priority,
        dueAt: dueAt ?? this.dueAt,
        reminderAt: reminderAt ?? this.reminderAt,
        category: category ?? this.category,
        project: project ?? this.project,
        delegateTo: delegateTo ?? this.delegateTo,
        isPinned: isPinned ?? this.isPinned,
        isArchived: isArchived ?? this.isArchived,
        checklist: checklist ?? this.checklist,
        createdAt: createdAt,
        updatedAt: DateTime.now(),
      );
}
