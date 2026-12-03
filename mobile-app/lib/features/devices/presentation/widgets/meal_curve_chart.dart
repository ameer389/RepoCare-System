import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../data/models/glucose_meal_models.dart';

// The observed readings from 30 minutes before the meal to 4 hours after it.
// Time runs left to right in both languages. Readings more than 15 minutes
// apart are not connected: a gap is drawn as a gap, never interpolated. The
// part after the next recorded intake is shaded.
class MealCurveChart extends StatelessWidget {
  const MealCurveChart({
    required this.points,
    required this.semanticsLabel,
    this.baseline,
    this.overlapFromMinutes,
    super.key,
  });

  final List<MealPoint> points;
  final double? baseline;
  final double? overlapFromMinutes;
  final String semanticsLabel;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: semanticsLabel,
      child: Directionality(
        textDirection: TextDirection.ltr,
        child: SizedBox(
          key: const ValueKey('meal-curve'),
          height: 160,
          width: double.infinity,
          child: CustomPaint(
            painter: _CurvePainter(points, baseline, overlapFromMinutes),
          ),
        ),
      ),
    );
  }
}

class _CurvePainter extends CustomPainter {
  _CurvePainter(this.points, this.baseline, this.overlapFrom);

  final List<MealPoint> points;
  final double? baseline;
  final double? overlapFrom;

  static const _minMinute = -30.0;
  static const _maxMinute = 240.0;

  @override
  void paint(Canvas canvas, Size size) {
    final values = points.map((p) => p.mgDl);
    final low = math.min(60.0, values.reduce(math.min) - 10);
    final high = math.max(250.0, values.reduce(math.max) + 10);
    double x(double minute) =>
        (minute - _minMinute) / (_maxMinute - _minMinute) * size.width;
    double y(double mgDl) =>
        size.height - (mgDl - low) / (high - low) * size.height;

    canvas.drawRect(
      Rect.fromLTRB(0, y(180), size.width, y(70)),
      Paint()..color = AppColors.teal.withValues(alpha: 0.10),
    );
    if (overlapFrom != null && overlapFrom! < _maxMinute) {
      canvas.drawRect(
        Rect.fromLTRB(x(overlapFrom!), 0, size.width, size.height),
        Paint()..color = AppColors.textSecondary.withValues(alpha: 0.12),
      );
    }
    final axis = Paint()
      ..color = AppColors.textSecondary.withValues(alpha: 0.5)
      ..strokeWidth = 1;
    canvas.drawLine(Offset(x(0), 0), Offset(x(0), size.height), axis);
    if (baseline != null) {
      final dash = Paint()
        ..color = AppColors.textSecondary
        ..strokeWidth = 1;
      for (var dx = 0.0; dx < size.width; dx += 8) {
        canvas.drawLine(
          Offset(dx, y(baseline!)),
          Offset(math.min(dx + 4, size.width), y(baseline!)),
          dash,
        );
      }
    }
    final line = Paint()
      ..color = AppColors.primary
      ..strokeWidth = 2
      ..style = PaintingStyle.stroke;
    Path? path;
    MealPoint? previous;
    for (final point in points) {
      final offset = Offset(x(point.offsetMinutes), y(point.mgDl));
      final connected =
          previous != null &&
          point.offsetMinutes - previous.offsetMinutes <= 15;
      if (path == null || !connected) {
        if (path != null) {
          canvas.drawPath(path, line);
        }
        path = Path()..moveTo(offset.dx, offset.dy);
        canvas.drawCircle(offset, 1.5, Paint()..color = AppColors.primary);
      } else {
        path.lineTo(offset.dx, offset.dy);
      }
      previous = point;
    }
    if (path != null) {
      canvas.drawPath(path, line);
    }
  }

  @override
  bool shouldRepaint(_CurvePainter old) =>
      old.points != points ||
      old.baseline != baseline ||
      old.overlapFrom != overlapFrom;
}
