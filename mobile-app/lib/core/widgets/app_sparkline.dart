import 'dart:ui' as ui;

import 'package:flutter/material.dart';

import '../utils/chart_scale.dart';
import '../theme/app_colors.dart';

/// How an [AppSparkline] draws its points.
enum AppSparklineMode {
  /// Solid polyline (needs ≥3 points).
  line,

  /// Dashed segment between exactly two points — a direction is implied but
  /// not yet confirmed.
  dashed,

  /// Dots on the centre line only — direction undetermined.
  dotsOnly,
}

/// Mini trend chart. Always plotted oldest→newest left→right (LTR). The
/// vertical axis keeps a minimum span ([chartValueWindow]), so a near-flat
/// series looks flat.
///
/// Mode resolution: an explicit [mode] is honoured when the data supports it;
/// otherwise ≥3 points → line, 2 → dashed, 1 → a single dot. One or two
/// points never produce a vertical line.
class AppSparkline extends StatelessWidget {
  const AppSparkline({
    required this.values,
    required this.color,
    this.mode,
    this.showDots = true,
    this.highlightLast = true,
    this.fill = false,
    this.height = 36,
    this.width,
    this.strokeWidth = 2.2,
    this.highlightFill = AppColors.surface,
    this.lastDotColor,
    this.dotColors,
    super.key,
  });

  final List<double> values;
  final Color color;
  final AppSparklineMode? mode;
  final bool showDots;

  /// Last dot drawn hollow ([highlightFill]) with a coloured ring.
  final bool highlightLast;

  /// Area fill (color → transparent) under a solid line.
  final bool fill;
  final double height;
  final double? width;
  final double strokeWidth;
  final Color highlightFill;

  /// When set, the last dot is drawn filled in this colour with a
  /// [highlightFill] ring (e.g. the latest point's flag colour) instead of
  /// hollow in [color].
  final Color? lastDotColor;

  /// Optional colour per dot (same length as [values]), e.g. each point's
  /// flag colour; dots use [color] otherwise. The last dot follows
  /// [lastDotColor] / [highlightLast].
  final List<Color>? dotColors;

  /// The mode actually drawn for [values].
  AppSparklineMode get effectiveMode => resolveMode(values.length, mode);

  static AppSparklineMode resolveMode(int count, AppSparklineMode? requested) {
    if (count <= 1 || requested == AppSparklineMode.dotsOnly) {
      return AppSparklineMode.dotsOnly;
    }
    if (count == 2) return AppSparklineMode.dashed;
    return requested ?? AppSparklineMode.line;
  }

  @override
  Widget build(BuildContext context) {
    return Directionality(
      textDirection: TextDirection.ltr,
      child: SizedBox(
        height: height,
        width: width ?? double.infinity,
        child: CustomPaint(
          key: const ValueKey('app-sparkline-paint'),
          painter: AppSparklinePainter(
            values: values,
            color: color,
            mode: effectiveMode,
            showDots: showDots,
            highlightLast: highlightLast,
            fill: fill,
            strokeWidth: strokeWidth,
            highlightFill: highlightFill,
            lastDotColor: lastDotColor,
            dotColors: dotColors,
          ),
        ),
      ),
    );
  }
}

class AppSparklinePainter extends CustomPainter {
  const AppSparklinePainter({
    required this.values,
    required this.color,
    required this.mode,
    this.showDots = true,
    this.highlightLast = true,
    this.fill = false,
    this.strokeWidth = 2.2,
    this.highlightFill = AppColors.surface,
    this.lastDotColor,
    this.dotColors,
  });

  final List<double> values;
  final Color color;
  final AppSparklineMode mode;
  final bool showDots;
  final bool highlightLast;
  final bool fill;
  final double strokeWidth;
  final Color highlightFill;
  final Color? lastDotColor;
  final List<Color>? dotColors;

  static const double dotRadius = 3;
  static const double lastDotRadius = 3.5;

  /// Point positions for [size]; exposed for tests.
  List<Offset> pointsFor(Size size) {
    if (values.isEmpty) return const [];
    final inset = lastDotRadius + strokeWidth;
    final left = inset;
    final right = size.width - inset;
    final top = inset;
    final bottom = size.height - inset;
    final midY = size.height / 2;

    if (values.length == 1) return [Offset(size.width / 2, midY)];

    final stepX = (right - left) / (values.length - 1);
    if (mode == AppSparklineMode.dotsOnly) {
      return [
        for (var i = 0; i < values.length; i++) Offset(left + stepX * i, midY),
      ];
    }

    final minV = values.reduce((a, b) => a < b ? a : b);
    final maxV = values.reduce((a, b) => a > b ? a : b);
    return [
      for (var i = 0; i < values.length; i++)
        Offset(
          left + stepX * i,
          bottom - chartValueFraction(values[i], minV, maxV) * (bottom - top),
        ),
    ];
  }

  @override
  void paint(Canvas canvas, Size size) {
    if (size.isEmpty) return;
    final points = pointsFor(size);
    if (points.isEmpty) return;

    final stroke = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = strokeWidth
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    if (points.length >= 2 && mode != AppSparklineMode.dotsOnly) {
      final path = Path()..moveTo(points.first.dx, points.first.dy);
      for (final p in points.skip(1)) {
        path.lineTo(p.dx, p.dy);
      }

      if (mode == AppSparklineMode.line && fill) {
        final area = Path.from(path)
          ..lineTo(points.last.dx, size.height)
          ..lineTo(points.first.dx, size.height)
          ..close();
        canvas.drawPath(
          area,
          Paint()
            ..shader = ui.Gradient.linear(Offset.zero, Offset(0, size.height), [
              color.withValues(alpha: 0.35),
              color.withValues(alpha: 0),
            ]),
        );
      }

      if (mode == AppSparklineMode.dashed) {
        _drawDashed(canvas, path, stroke..strokeWidth = strokeWidth * 0.9);
      } else {
        canvas.drawPath(path, stroke);
      }
    }

    final alwaysDots = mode == AppSparklineMode.dotsOnly;
    for (var i = 0; i < points.length; i++) {
      final isLast = i == points.length - 1;
      if (isLast && lastDotColor != null) {
        canvas.drawCircle(
          points[i],
          lastDotRadius + 1,
          Paint()..color = highlightFill,
        );
        canvas.drawCircle(
          points[i],
          lastDotRadius,
          Paint()..color = lastDotColor!,
        );
      } else if (isLast && highlightLast) {
        canvas.drawCircle(
          points[i],
          lastDotRadius,
          Paint()..color = highlightFill,
        );
        canvas.drawCircle(
          points[i],
          lastDotRadius,
          Paint()
            ..color = color
            ..style = PaintingStyle.stroke
            ..strokeWidth = 2,
        );
      } else if (showDots || alwaysDots) {
        final colors = dotColors;
        canvas.drawCircle(
          points[i],
          dotRadius,
          Paint()
            ..color = colors != null && i < colors.length ? colors[i] : color,
        );
      }
    }
  }

  void _drawDashed(Canvas canvas, Path path, Paint paint) {
    const dash = 3.0;
    const gap = 5.0;
    for (final metric in path.computeMetrics()) {
      var distance = 0.0;
      while (distance < metric.length) {
        final end = (distance + dash).clamp(0.0, metric.length);
        canvas.drawPath(metric.extractPath(distance, end), paint);
        distance += dash + gap;
      }
    }
  }

  @override
  bool shouldRepaint(AppSparklinePainter oldDelegate) {
    return oldDelegate.color != color ||
        oldDelegate.mode != mode ||
        oldDelegate.showDots != showDots ||
        oldDelegate.highlightLast != highlightLast ||
        oldDelegate.fill != fill ||
        oldDelegate.strokeWidth != strokeWidth ||
        oldDelegate.highlightFill != highlightFill ||
        oldDelegate.lastDotColor != lastDotColor ||
        !_sameColors(oldDelegate.dotColors, dotColors) ||
        !_sameValues(oldDelegate.values, values);
  }

  static bool _sameColors(List<Color>? a, List<Color>? b) {
    if (identical(a, b)) return true;
    if (a == null || b == null || a.length != b.length) return false;
    for (var i = 0; i < a.length; i++) {
      if (a[i] != b[i]) return false;
    }
    return true;
  }

  static bool _sameValues(List<double> a, List<double> b) {
    if (a.length != b.length) return false;
    for (var i = 0; i < a.length; i++) {
      if (a[i] != b[i]) return false;
    }
    return true;
  }
}
