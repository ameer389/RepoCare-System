import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_text_styles.dart';

/// One coloured part of an [AppStatusDonut] (e.g. the count of normal
/// results).
@immutable
class AppStatusDonutSegment {
  const AppStatusDonutSegment({required this.value, required this.color});

  final int value;
  final Color color;
}

/// The arc of one segment, in radians, measured clockwise from 12 o'clock.
@immutable
class AppDonutArc {
  const AppDonutArc({
    required this.start,
    required this.sweep,
    required this.color,
  });

  final double start;
  final double sweep;
  final Color color;

  @override
  String toString() => 'AppDonutArc($start, $sweep, $color)';
}

/// Status donut: one ring split into coloured segments with small gaps,
/// and the [total] plus a short [label] in the centre.
///
/// Segments are proportional to [total]. When the segments add up to less
/// than [total] (e.g. results without a status) the remainder is drawn in
/// the [trackColor], so the ring never overstates a status. Zero-value
/// segments are skipped. The ring is a fixed physical drawing (starts at the
/// top, runs clockwise) and is not mirrored in RTL.
class AppStatusDonut extends StatelessWidget {
  const AppStatusDonut({
    required this.segments,
    required this.total,
    this.label,
    this.size = 92,
    this.strokeWidth = defaultStrokeWidth,
    this.trackColor = AppColors.neutralTint,
    this.semanticLabel,
    super.key,
  });

  final List<AppStatusDonutSegment> segments;

  /// Shown in the centre; the ring's 100%. Never less than the segment sum.
  final int total;

  /// Short caption under the total (e.g. "results").
  final String? label;
  final double size;
  final double strokeWidth;
  final Color trackColor;

  /// Read by assistive tech instead of the painted ring.
  final String? semanticLabel;

  static const double defaultStrokeWidth = 12;

  /// Gap between two neighbouring segments, in radians (~4°).
  static const double gapRadians = 0.07;

  @override
  Widget build(BuildContext context) {
    final arcs = AppStatusDonutPainter.arcsFor(
      segments: segments,
      total: total,
      trackColor: trackColor,
    );

    return Semantics(
      label: semanticLabel,
      container: semanticLabel != null,
      excludeSemantics: semanticLabel != null,
      child: SizedBox.square(
        dimension: size,
        child: CustomPaint(
          key: const ValueKey('app-status-donut-paint'),
          painter: AppStatusDonutPainter(
            arcs: arcs,
            strokeWidth: strokeWidth,
            trackColor: trackColor,
          ),
          child: Center(
            child: Padding(
              padding: EdgeInsets.all(strokeWidth + 4),
              child: FittedBox(
                fit: BoxFit.scaleDown,
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      '$total',
                      key: const ValueKey('app-status-donut-total'),
                      style: AppTextStyles.metricM.copyWith(height: 1),
                    ),
                    if (label != null)
                      Text(
                        label!,
                        style: AppTextStyles.micro,
                        textAlign: TextAlign.center,
                      ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class AppStatusDonutPainter extends CustomPainter {
  const AppStatusDonutPainter({
    required this.arcs,
    required this.strokeWidth,
    required this.trackColor,
  });

  final List<AppDonutArc> arcs;
  final double strokeWidth;
  final Color trackColor;

  /// Pure geometry: the arcs to draw for [segments] out of [total].
  ///
  /// Each visible part gets `value / total` of the circle minus a
  /// [AppStatusDonut.gapRadians] gap (only when there are two or more parts).
  /// A shortfall to [total] becomes a final arc in [trackColor]. Returns an
  /// empty list when nothing is to be drawn (the full track shows instead).
  static List<AppDonutArc> arcsFor({
    required List<AppStatusDonutSegment> segments,
    required int total,
    required Color trackColor,
  }) {
    final visible = [
      for (final s in segments)
        if (s.value > 0) s,
    ];
    final sum = visible.fold<int>(0, (acc, s) => acc + s.value);
    final whole = math.max(total, sum);
    if (whole <= 0 || sum <= 0) return const [];

    final parts = [
      ...visible,
      if (whole > sum)
        AppStatusDonutSegment(value: whole - sum, color: trackColor),
    ];
    final gap = parts.length > 1 ? AppStatusDonut.gapRadians : 0.0;
    const fullTurn = math.pi * 2;

    final arcs = <AppDonutArc>[];
    var start = 0.0;
    for (final part in parts) {
      final share = fullTurn * part.value / whole;
      final sweep = math.max(share - gap, share * 0.5);
      arcs.add(
        AppDonutArc(start: start + gap / 2, sweep: sweep, color: part.color),
      );
      start += share;
    }
    return arcs;
  }

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final radius = (size.shortestSide - strokeWidth) / 2;
    final rect = Rect.fromCircle(
      center: size.center(Offset.zero),
      radius: radius,
    );
    final paint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = strokeWidth
      ..strokeCap = StrokeCap.butt;

    if (arcs.isEmpty) {
      canvas.drawArc(rect, 0, math.pi * 2, false, paint..color = trackColor);
      return;
    }
    for (final arc in arcs) {
      // 12 o'clock is −π/2 in canvas angles.
      canvas.drawArc(
        rect,
        arc.start - math.pi / 2,
        arc.sweep,
        false,
        paint..color = arc.color,
      );
    }
  }

  @override
  bool shouldRepaint(AppStatusDonutPainter oldDelegate) {
    return !_sameArcs(arcs, oldDelegate.arcs) ||
        strokeWidth != oldDelegate.strokeWidth ||
        trackColor != oldDelegate.trackColor;
  }

  static bool _sameArcs(List<AppDonutArc> a, List<AppDonutArc> b) {
    if (a.length != b.length) return false;
    for (var i = 0; i < a.length; i++) {
      if (a[i].start != b[i].start ||
          a[i].sweep != b[i].sweep ||
          a[i].color != b[i].color) {
        return false;
      }
    }
    return true;
  }
}
