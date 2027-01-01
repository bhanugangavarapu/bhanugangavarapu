import 'dart:math' as math;
import 'dart:ui';

import 'package:flutter/material.dart';

import '../models/models.dart';
import '../theme/hourflow_themes.dart';

class AuroraBackdrop extends StatelessWidget {
  final HourFlowTheme theme;
  final Widget child;

  const AuroraBackdrop({super.key, required this.theme, required this.child});

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: BoxDecoration(color: theme.bgBase),
      child: Stack(
        children: [
          _Orb(alignment: const Alignment(-0.8, -0.8), color: theme.orb1, size: 360),
          _Orb(alignment: const Alignment(0.9, -0.35), color: theme.orb2, size: 320),
          _Orb(alignment: const Alignment(-0.1, 0.78), color: theme.orb3, size: 380),
          child,
        ],
      ),
    );
  }
}

class _Orb extends StatelessWidget {
  final Alignment alignment;
  final Color color;
  final double size;

  const _Orb({required this.alignment, required this.color, required this.size});

  @override
  Widget build(BuildContext context) {
    return Align(
      alignment: alignment,
      child: IgnorePointer(
        child: Container(
          width: size,
          height: size,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            gradient: RadialGradient(
              colors: [color, color.withValues(alpha: 0)],
            ),
          ),
        ),
      ),
    );
  }
}

class GlassCard extends StatelessWidget {
  final HourFlowTheme theme;
  final Widget child;
  final EdgeInsetsGeometry padding;
  final double radius;
  final bool strong;

  const GlassCard({
    super.key,
    required this.theme,
    required this.child,
    this.padding = const EdgeInsets.all(16),
    this.radius = 24,
    this.strong = false,
  });

  @override
  Widget build(BuildContext context) {
    return ClipRRect(
      borderRadius: BorderRadius.circular(radius),
      child: BackdropFilter(
        filter: ImageFilter.blur(sigmaX: 20, sigmaY: 20),
        child: Container(
          padding: padding,
          decoration: BoxDecoration(
            color: strong ? theme.glassStrong : theme.glassFill,
            borderRadius: BorderRadius.circular(radius),
            border: Border.all(color: theme.glassBorder, width: 1.0),
          ),
          child: child,
        ),
      ),
    );
  }
}

class CountdownRing extends StatelessWidget {
  final HourFlowTheme theme;
  final double progress;
  final String timeText;
  final String label;
  final String subText;
  final bool paused;

  const CountdownRing({
    super.key,
    required this.theme,
    required this.progress,
    required this.timeText,
    required this.label,
    required this.subText,
    this.paused = false,
  });

  @override
  Widget build(BuildContext context) {
    return CustomPaint(
      size: const Size(232, 232),
      painter: _CountdownRingPainter(
        theme: theme,
        progress: progress,
        paused: paused,
      ),
      child: SizedBox(
        width: 232,
        height: 232,
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Text(
              label,
              style: TextStyle(
                color: paused ? theme.warning : theme.textMuted,
                fontSize: 10.5,
                letterSpacing: 1.5,
                fontWeight: FontWeight.w600,
              ),
            ),
            const SizedBox(height: 6),
            Text(
              timeText,
              style: TextStyle(
                color: theme.textPrimary,
                fontSize: 42,
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(height: 4),
            Text(
              subText,
              style: TextStyle(color: theme.textSecondary, fontSize: 12.5),
            ),
          ],
        ),
      ),
    );
  }
}

class _CountdownRingPainter extends CustomPainter {
  final HourFlowTheme theme;
  final double progress;
  final bool paused;

  _CountdownRingPainter({
    required this.theme,
    required this.progress,
    required this.paused,
  });

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    const stroke = 13.0;
    final radius = math.min(center.dx, center.dy) - 22;
    final rect = Rect.fromCircle(center: center, radius: radius);

    final trackPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = stroke
      ..color = theme.textPrimary.withValues(alpha: 0.14);
    canvas.drawArc(rect, 0, math.pi * 2, false, trackPaint);

    final c1 = paused ? theme.warning : theme.accent;
    final c2 = paused ? theme.warning.withValues(alpha: 0.7) : theme.accentSecondary;
    final sweep = math.pi * 2 * progress.clamp(0.03, 1.0);

    final arcPaint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = stroke
      ..strokeCap = StrokeCap.round
      ..shader = SweepGradient(
        colors: [c1, c2, c1],
        transform: const GradientRotation(-math.pi / 2),
      ).createShader(rect);
    canvas.drawArc(rect, -math.pi / 2, sweep, false, arcPaint);
  }

  @override
  bool shouldRepaint(covariant _CountdownRingPainter old) =>
      old.progress != progress || old.paused != paused || old.theme.id != theme.id;
}

class CategoryDonutChart extends StatelessWidget {
  final HourFlowTheme theme;
  final Map<String, int> totals;

  const CategoryDonutChart({super.key, required this.theme, required this.totals});

  @override
  Widget build(BuildContext context) {
    final sum = totals.values.fold(0, (a, b) => a + b);
    return CustomPaint(
      size: const Size(128, 128),
      painter: _DonutPainter(theme: theme, totals: totals, total: sum),
      child: SizedBox(
        width: 128,
        height: 128,
        child: Column(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Text(
              '$sum',
              style: TextStyle(
                color: theme.textPrimary,
                fontSize: 24,
                fontWeight: FontWeight.w700,
              ),
            ),
            Text('TOTAL', style: TextStyle(color: theme.textMuted, fontSize: 10)),
          ],
        ),
      ),
    );
  }
}

class _DonutPainter extends CustomPainter {
  final HourFlowTheme theme;
  final Map<String, int> totals;
  final int total;

  _DonutPainter({required this.theme, required this.totals, required this.total});

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    const stroke = 13.0;
    final rect = Rect.fromCircle(center: center, radius: size.width / 2 - stroke);
    final base = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = stroke
      ..color = theme.textPrimary.withValues(alpha: 0.14);
    canvas.drawArc(rect, 0, math.pi * 2, false, base);
    if (total == 0) return;

    var start = -math.pi / 2;
    for (final cat in CheckInEntry.categories) {
      final count = totals[cat] ?? 0;
      if (count == 0) continue;
      final sweep = (count / total) * math.pi * 2;
      final p = Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = stroke
        ..strokeCap = StrokeCap.round
        ..color = HourFlowTheme.categoryColor(cat);
      canvas.drawArc(rect, start + 0.05, math.max(0.08, sweep - 0.1), false, p);
      start += sweep;
    }
  }

  @override
  bool shouldRepaint(covariant _DonutPainter old) =>
      old.total != total || old.theme.id != theme.id;
}
