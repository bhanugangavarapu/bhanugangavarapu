import 'dart:async';

import 'package:flutter/material.dart';
import 'package:intl/intl.dart';

import 'models/models.dart';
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
  late final TextEditingController _msgCtrl =
      TextEditingController(text: _config.ttsTemplate);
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
    _msgCtrl.dispose();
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
              child: _tab == 0 ? _buildHome(t) : _buildSettings(t),
            ),
          ),
        ),
        bottomNavigationBar: Padding(
          padding: const EdgeInsets.fromLTRB(36, 0, 36, 16),
          child: GlassCard(
            theme: t,
            radius: 32,
            strong: true,
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 8),
            child: Row(
              children: [
                _navItem(t, 0, Icons.radio_button_checked, 'Home'),
                _navItem(t, 1, Icons.auto_awesome_outlined, 'Settings'),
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
          padding: const EdgeInsets.symmetric(vertical: 8),
          decoration: selected
              ? BoxDecoration(
                  color: t.accent.withValues(alpha: 0.2),
                  borderRadius: BorderRadius.circular(24),
                )
              : null,
          child: Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Icon(icon, size: 18, color: selected ? t.accent : t.textMuted),
              const SizedBox(width: 6),
              Text(
                label,
                style: TextStyle(
                  fontSize: 13,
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

  Widget _buildHome(HourFlowTheme t) {
    final paused = _config.isPaused(_now);
    final next = _config.computeNextTrigger(_now);
    final rem = next.difference(_now);
    final mins = rem.inMinutes.remainder(60).toString().padLeft(2, '0');
    final secs = rem.inSeconds.remainder(60).toString().padLeft(2, '0');
    final timeStr = rem.inHours > 0 ? '${rem.inHours}:$mins:$secs' : '$mins:$secs';
    final progress =
        1.0 - (rem.inSeconds / (_config.intervalMinutes * 60)).clamp(0.0, 1.0);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(
              child: Text(
                'HourFlow',
                style: TextStyle(
                    color: t.textPrimary,
                    fontSize: 28,
                    fontWeight: FontWeight.w800),
              ),
            ),
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
              decoration: BoxDecoration(
                color: (paused ? t.warning : t.success).withValues(alpha: 0.18),
                borderRadius: BorderRadius.circular(20),
                border: Border.all(
                    color: (paused ? t.warning : t.success).withValues(alpha: 0.5)),
              ),
              child: Text(
                paused ? '● PAUSED' : '● ACTIVE',
                style: TextStyle(
                    color: paused ? t.warning : t.success,
                    fontSize: 11,
                    fontWeight: FontWeight.w700),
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
                label: paused ? 'REMINDERS PAUSED' : 'NEXT REMINDER',
                subText: 'at ${DateFormat('h:mm a').format(next)}',
                paused: paused,
              ),
              const SizedBox(height: 12),
              Text(
                '"${_config.buildSpeechText(next)}"',
                textAlign: TextAlign.center,
                style: TextStyle(color: t.textSecondary, fontSize: 14),
              ),
              const SizedBox(height: 16),
              OutlinedButton.icon(
                onPressed: () => setState(() {
                  _config = paused
                      ? _config.copyWith(clearPause: true)
                      : _config.copyWith(
                          pausedUntil: _now.add(const Duration(hours: 1)));
                }),
                icon: Icon(paused ? Icons.play_arrow : Icons.pause),
                label: Text(paused ? 'Resume' : 'Pause 1h'),
                style: OutlinedButton.styleFrom(foregroundColor: t.textPrimary),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildSettings(HourFlowTheme t) {
    final next = _config.computeNextTrigger(_now);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text('Settings',
            style: TextStyle(
                color: t.textPrimary,
                fontSize: 27,
                fontWeight: FontWeight.w800)),
        const SizedBox(height: 14),
        GlassCard(
          theme: t,
          strong: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('What Should I Say?',
                  style: TextStyle(
                      color: t.textPrimary,
                      fontSize: 16,
                      fontWeight: FontWeight.w700)),
              const SizedBox(height: 8),
              TextField(
                controller: _msgCtrl,
                onChanged: (val) =>
                    setState(() => _config = _config.copyWith(ttsTemplate: val)),
                decoration: const InputDecoration(
                    hintText: 'e.g. It is {time}. Drink some water.'),
              ),
              const SizedBox(height: 8),
              Text('Will say: "${_config.buildSpeechText(next)}"',
                  style: TextStyle(color: t.accent, fontSize: 12.5)),
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          theme: t,
          strong: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Frequency',
                  style: TextStyle(
                      color: t.textPrimary,
                      fontSize: 16,
                      fontWeight: FontWeight.w700)),
              const SizedBox(height: 10),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: [15, 30, 45, 60, 90, 120]
                    .map((m) => ChoiceChip(
                          label: Text(m >= 60 ? '${m ~/ 60}h' : '${m}m'),
                          selected: _config.intervalMinutes == m,
                          onSelected: (_) => setState(
                              () => _config = _config.copyWith(intervalMinutes: m)),
                        ))
                    .toList(),
              ),
            ],
          ),
        ),
        const SizedBox(height: 14),
        GlassCard(
          theme: t,
          strong: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Glassmorphism Themes',
                  style: TextStyle(
                      color: t.textPrimary,
                      fontSize: 16,
                      fontWeight: FontWeight.w700)),
              const SizedBox(height: 10),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: HourFlowTheme.all
                    .map((p) => ChoiceChip(
                          selected: p.id == t.id,
                          label: Text(p.name),
                          onSelected: (_) => setState(
                              () => _config = _config.copyWith(themeId: p.id)),
                        ))
                    .toList(),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
