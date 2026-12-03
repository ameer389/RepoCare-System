import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import 'app_status_chip.dart';

/// Presentation-only range math, extracted unchanged from the report details
/// range indicator. Biomarker flags stay backend-owned; this only decides
/// where the marker is drawn.
abstract final class AppRangeBarMath {
  /// Zone split along the bar: low 20% · normal 60% · high 20%. The reference
  /// range maps to the normal zone, padded by a third of its span each side.
  static const double lowZoneEnd = 0.2;
  static const double highZoneStart = 0.8;

  /// Whether a marker position can be claimed: only for a `RANGE` reference
  /// with `max > min`, a value, and no (or an `EQ`) value comparator such as
  /// `<5`.
  static bool canPlaceMarker({
    required double? value,
    required double? referenceMin,
    required double? referenceMax,
    String referenceRule = 'RANGE',
    String? valueComparator,
  }) {
    final comparator = valueComparator?.toUpperCase();
    return referenceRule.toUpperCase() == 'RANGE' &&
        value != null &&
        referenceMin != null &&
        referenceMax != null &&
        referenceMax > referenceMin &&
        (comparator == null || comparator == 'EQ');
  }

  /// Fraction (0…1) along the bar; out-of-range values clamp to the ends.
  static double markerFraction({
    required double value,
    required double referenceMin,
    required double referenceMax,
  }) {
    final span = referenceMax - referenceMin;
    final visualPadding = span / 3;
    final visualMin = referenceMin - visualPadding;
    final visualMax = referenceMax + visualPadding;

    return ((value - visualMin) / (visualMax - visualMin)).clamp(0.0, 1.0);
  }

  /// X of the marker centre in a bar of [width]; the marker never overflows
  /// the bar ends.
  static double markerCenterX({
    required double fraction,
    required double width,
    required double markerSize,
  }) {
    final clampedPosition = fraction.clamp(0.0, 1.0);
    final radius = markerSize / 2;
    final usableWidth = (width - markerSize).clamp(0.0, width);
    return radius + (usableWidth * clampedPosition);
  }
}

/// LTR-only range bar: three zones (low / normal / high) and a marker coloured
/// by the backend flag. Always low→high left→right, also in Arabic.
///
/// When [AppRangeBarMath.canPlaceMarker] is false (no usable `RANGE`
/// reference, or a comparator value like `<5`) only the zones are drawn —
/// the bar never claims a position it cannot know.
class AppRangeBar extends StatelessWidget {
  const AppRangeBar({
    required this.value,
    required this.referenceMin,
    required this.referenceMax,
    this.referenceRule = 'RANGE',
    this.valueComparator,
    this.flag,
    this.markerColor,
    super.key,
  });

  final double? value;
  final double? referenceMin;
  final double? referenceMax;
  final String referenceRule;
  final String? valueComparator;
  final String? flag;

  /// Overrides the flag-derived marker colour.
  final Color? markerColor;

  static const double barHeight = 8;
  static const double markerSize = 16;

  /// Marker colour for a backend flag.
  static Color markerColorForFlag(String? flag) {
    return switch (AppStatusChip.toneForFlag(flag)) {
      AppStatusTone.normal => AppColors.normal,
      AppStatusTone.high => AppColors.highText,
      AppStatusTone.low => AppColors.low,
      _ => AppColors.neutralMark,
    };
  }

  /// Normalized marker position, or null when no position can be claimed.
  double? get markerFraction {
    final canPlace = AppRangeBarMath.canPlaceMarker(
      value: value,
      referenceMin: referenceMin,
      referenceMax: referenceMax,
      referenceRule: referenceRule,
      valueComparator: valueComparator,
    );
    if (!canPlace) return null;
    return AppRangeBarMath.markerFraction(
      value: value!,
      referenceMin: referenceMin!,
      referenceMax: referenceMax!,
    );
  }

  @override
  Widget build(BuildContext context) {
    return Directionality(
      textDirection: TextDirection.ltr,
      child: SizedBox(
        height: markerSize,
        width: double.infinity,
        child: CustomPaint(
          key: const ValueKey('app-range-bar-paint'),
          painter: AppRangeBarPainter(
            normalizedPosition: markerFraction,
            markerColor: markerColor ?? markerColorForFlag(flag),
          ),
        ),
      ),
    );
  }
}

class AppRangeBarPainter extends CustomPainter {
  const AppRangeBarPainter({
    required this.normalizedPosition,
    required this.markerColor,
    this.markerSize = AppRangeBar.markerSize,
    this.barHeight = AppRangeBar.barHeight,
  });

  /// Null → zones only.
  final double? normalizedPosition;
  final Color markerColor;
  final double markerSize;
  final double barHeight;

  static const double zoneGap = 3;
  static const double markerBorder = 3;

  double? markerCenterX(Size size) {
    final fraction = normalizedPosition;
    if (fraction == null) return null;
    return AppRangeBarMath.markerCenterX(
      fraction: fraction,
      width: size.width,
      markerSize: markerSize,
    );
  }

  @override
  void paint(Canvas canvas, Size size) {
    if (size.width <= 0 || size.height <= 0) return;

    final centerY = size.height / 2;
    final top = centerY - barHeight / 2;
    const half = zoneGap / 2;
    final lowEnd = size.width * AppRangeBarMath.lowZoneEnd;
    final highStart = size.width * AppRangeBarMath.highZoneStart;
    final radius = Radius.circular(barHeight / 2);

    void zone(double from, double to, Color color) {
      if (to <= from) return;
      canvas.drawRRect(
        RRect.fromLTRBR(from, top, to, top + barHeight, radius),
        Paint()..color = color,
      );
    }

    zone(0, lowEnd - half, AppColors.zoneLow);
    zone(lowEnd + half, highStart - half, AppColors.zoneNormal);
    zone(highStart + half, size.width, AppColors.zoneHigh);

    final x = markerCenterX(size);
    if (x == null) return;
    final center = Offset(x, centerY);
    final r = markerSize / 2;
    canvas.drawCircle(
      center.translate(0, 1),
      r,
      Paint()
        ..color = const Color(0x33000000)
        ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 2),
    );
    canvas.drawCircle(center, r, Paint()..color = Colors.white);
    canvas.drawCircle(center, r - markerBorder, Paint()..color = markerColor);
  }

  @override
  bool shouldRepaint(AppRangeBarPainter oldDelegate) {
    return normalizedPosition != oldDelegate.normalizedPosition ||
        markerColor != oldDelegate.markerColor ||
        markerSize != oldDelegate.markerSize ||
        barHeight != oldDelegate.barHeight;
  }
}
