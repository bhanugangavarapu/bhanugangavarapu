import 'dart:async';

import 'package:flutter/material.dart';
import 'package:intl/intl.dart';

import 'models/models.dart';
import 'services/hourflow_store.dart';
import 'theme/hourflow_themes.dart';
import 'widgets/glass_components.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  runApp(const HourFlowApp());
}

class HourFlowApp extends StatefulWidget {
  const HourFlowApp({super.key});

  @override
  State<HourFlowApp> createState() => _HourFlowAppState();
}

class _HourFlowAppState extends State<HourFlowApp> {
  AppConfig _config = const AppConfig();
  final List<CheckInEntry> _entries = [];
  int _tab = 0;
  Timer? _timer;
  DateTime _now = DateTime.now();

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) {
      if (mounted) setState(() => _now = DateTime.now());
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  HourFlowTheme get _theme => HourFlowTheme.byId(_config.themeId);

  @override
  Widget build(BuildContext context) {
    final t = _theme;
    return MaterialApp(
      title: 'HourFlow',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        brightness: t.isLight ? Brightness.light : Brightness.dark,
        scaffoldBackgroundColor: t.bgBase,
        colorSchemeSeed: t.accent,
        useMaterial3: true,
      ),
      home: Scaffold(
        extendBody: true,
        body: AuroraBackdrop(
          theme: t,
          child: SafeArea(
            bottom: false,
            child: SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(18, 12, 18, 110),
              child: switch (_tab) {
                0 => _buildFlow(t),
                1 => _buildTimeline(t),
                2 => _buildInsights(t),
                _ => _buildStudio(t),
              },
            ),
          ),
        ),
        bottomNavigationBar: Padding(
          padding: const EdgeInsets.fromLTRB(18, 0, 18, 16),
          child: GlassCard(
            theme: t,
            radius: 32,
            strong: true,
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 8),
            child: Row(
              children: [
                _navItem(t, 0, Icons.radio_button_checked, 'Flow'),
                _navItem(t, 1, Icons.view_agenda_outlined, 'Timeline'),
                _navItem(t, 2, Icons.donut_large_outlined, 'Insights'),
                _navItem(t, 3, Icons.auto_awesome_outlined, 'Studio'),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Widget _navItem(HourFlowTheme t, int idx, IconData icon, String label) {
    final selected = _tab == idx;
    return Expanded(
      child: GestureDetector(
        onTap: () => setState(() => _tab = idx),
        child: Container(
          padding: const EdgeInsets.symmetric(vertical: 6),
          decoration: selected
              ? BoxDecoration(
                  color: t.accent.withValues(alpha: 0.2),
                  borderRadius: BorderRadius.circular(24),
                )
              : null,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(icon, size: 20, color: selected ? t.accent : t.textMuted),
              Text(
                label,
                style: TextStyle(
                  fontSize: 10.5,
                  fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                  color: selected ? t.textPrimary : t.textMuted,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildFlow(HourFlowTheme t) {
    final paused = _config.isPaused(_now);
    final next = _config.computeNextTrigger(_now);
    final rem = next.difference(_now);
    final mins = rem.inMinutes.remainder(60).toString().padLeft(2, '0');
    final secs = rem.inSeconds.remainder(60).toString().padLeft(2, '0');
    final timeStr = rem.inHours > 0 ? '${rem.inHours}:$mins:$secs' : '$mins:$secs';
    final progress = 1.0 - (rem.inSeconds / (_config.intervalMinutes * 60)).clamp(0.0, 1.0);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('Welcome back', style: TextStyle(color: t.textSecondary, fontSize: 13)),
                  Text('HourFlow', style: TextStyle(color: t.textPrimary, fontSize: 28, fontWeight: FontWeight.w800)),
                ],
              ),
            ),
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
              decoration: BoxDecoration(
                color: (paused ? t.warning : t.success).withValues(alpha: 0.18),
                borderRadius: BorderRadius.circular(20),
                border: Border.all(color: (paused ? t.warning : t.success).withValues(alpha: 0.5)),
              ),
              child: Text(
                paused ? '● PAUSED' : '● ACTIVE',
                style: TextStyle(color: paused ? t.warning : t.success, fontSize: 11, fontWeight: FontWeight.w700),
              ),
            ),
          ],
        ),
        const SizedBox(height: 16),
        GlassCard(
          theme: t,
          strong: true,
          radius: 28,
          child: Column(
            children: [
              CountdownRing(
                theme: t,
                progress: progress,
                timeText: paused ? 'PAUSED' : timeStr,
                label: paused ? 'REMINDERS PAUSED' : 'NEXT CHECK-IN',
                subText: 'at ${DateFormat('h:mm a').format(next)}',
                paused: paused,
              ),
              const SizedBox(height: 16),
              Row(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  FilledButton.icon(
                    onPressed: _openCheckInSheet,
                    icon: const Icon(Icons.add),
                    label: const Text('Check In'),
                    style: FilledButton.styleFrom(backgroundColor: t.accent, foregroundColor: t.onAccent),
                  ),
                  const SizedBox(width: 10),
                  OutlinedButton.icon(
                    onPressed: () => setState(() {
                      _config = paused
                          ? _config.copyWith(clearPause: true)
                          : _config.copyWith(pausedUntil: _now.add(const Duration(hours: 1)));
                    }),
                    icon: Icon(paused ? Icons.play_arrow : Icons.pause),
                    label: Text(paused ? 'Resume' : 'Pause 1h'),
                    style: OutlinedButton.styleFrom(foregroundColor: t.textPrimary),
                  ),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: 14),
        Row(
          children: [
            _stat(t, 'TODAY', '${_entries.length}', t.accent),
            const SizedBox(width: 10),
            _stat(t, 'STREAK', '${HourFlowExporter.computeStreak(_entries)}d', t.success),
            const SizedBox(width: 10),
            _stat(t, 'EVERY', '${_config.intervalMinutes}m', t.accentSecondary),
          ],
        ),
      ],
    );
  }

  Widget _stat(HourFlowTheme t, String label, String value, Color accent) => Expanded(
        child: GlassCard(
          theme: t,
          radius: 20,
          padding: const EdgeInsets.all(14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(label, style: TextStyle(color: t.textMuted, fontSize: 10, fontWeight: FontWeight.w700)),
              const SizedBox(height: 4),
              Text(value, style: TextStyle(color: accent, fontSize: 20, fontWeight: FontWeight.w800)),
            ],
          ),
        ),
      );

  Widget _buildTimeline(HourFlowTheme t) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('Daily Timeline', style: TextStyle(color: t.textPrimary, fontSize: 26, fontWeight: FontWeight.w800)),
        const SizedBox(height: 12),
        if (_entries.isEmpty)
          GlassCard(
            theme: t,
            child: Text('No check-ins yet today. Tap Check In on the Flow tab to log your hour.',
                style: TextStyle(color: t.textSecondary)),
          )
        else
          ..._entries.map((e) => Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: GlassCard(
                  theme: t,
                  radius: 18,
                  padding: const EdgeInsets.all(14),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        '${HourFlowTheme.categoryEmoji(e.category)} ${e.category} • ${DateFormat('h:mm a').format(e.timestamp)}',
                        style: TextStyle(
                          color: HourFlowTheme.categoryColor(e.category),
                          fontWeight: FontWeight.w700,
                          fontSize: 12,
                        ),
                      ),
                      const SizedBox(height: 4),
                      Text(e.note, style: TextStyle(color: t.textPrimary, fontSize: 14)),
                    ],
                  ),
                ),
              )),
      ],
    );
  }

  Widget _buildInsights(HourFlowTheme t) {
    final totals = <String, int>{};
    for (final e in _entries) {
      totals[e.category] = (totals[e.category] ?? 0) + 1;
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('Insights & Export', style: TextStyle(color: t.textPrimary, fontSize: 26, fontWeight: FontWeight.w800)),
        const SizedBox(height: 12),
        GlassCard(
          theme: t,
          strong: true,
          child: Row(
            children: [
              CategoryDonutChart(theme: t, totals: totals),
              const SizedBox(width: 16),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: CheckInEntry.categories
                      .map((c) => Padding(
                            padding: const EdgeInsets.symmetric(vertical: 3),
                            child: Text(
                              '${HourFlowTheme.categoryEmoji(c)} $c: ${totals[c] ?? 0}',
                              style: TextStyle(color: t.textPrimary, fontSize: 12.5),
                            ),
                          ))
                      .toList(),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildStudio(HourFlowTheme t) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('Theme & Studio', style: TextStyle(color: t.textPrimary, fontSize: 26, fontWeight: FontWeight.w800)),
        const SizedBox(height: 12),
        GlassCard(
          theme: t,
          strong: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Glassmorphism Themes', style: TextStyle(color: t.textPrimary, fontSize: 16, fontWeight: FontWeight.w700)),
              const SizedBox(height: 12),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: HourFlowTheme.all.map((p) {
                  final sel = p.id == t.id;
                  return ChoiceChip(
                    selected: sel,
                    label: Text(p.name),
                    onSelected: (_) => setState(() => _config = _config.copyWith(themeId: p.id)),
                  );
                }).toList(),
              ),
            ],
          ),
        ),
      ],
    );
  }

  void _openCheckInSheet() {
    final controller = TextEditingController();
    var selectedCat = CheckInEntry.categories.first;
    showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: _theme.bgBase,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setModalState) => Padding(
          padding: EdgeInsets.fromLTRB(20, 20, 20, MediaQuery.of(ctx).viewInsets.bottom + 24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text('Hourly Check-In', style: TextStyle(color: _theme.textPrimary, fontSize: 20, fontWeight: FontWeight.w700)),
              const SizedBox(height: 12),
              Wrap(
                spacing: 6,
                children: CheckInEntry.categories
                    .map((c) => ChoiceChip(
                          label: Text('${HourFlowTheme.categoryEmoji(c)} $c'),
                          selected: selectedCat == c,
                          onSelected: (_) => setModalState(() => selectedCat = c),
                        ))
                    .toList(),
              ),
              const SizedBox(height: 12),
              TextField(
                controller: controller,
                decoration: const InputDecoration(hintText: 'What did you work on this hour?'),
              ),
              const SizedBox(height: 14),
              FilledButton(
                onPressed: () {
                  setState(() {
                    _entries.insert(
                      0,
                      CheckInEntry(
                        id: DateTime.now().microsecondsSinceEpoch.toString(),
                        timestamp: DateTime.now(),
                        note: controller.text.trim().isEmpty ? 'Focused on $selectedCat' : controller.text.trim(),
                        category: selectedCat,
                      ),
                    );
                  });
                  Navigator.pop(ctx);
                },
                child: const Text('Save Check-In'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
