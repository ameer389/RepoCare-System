import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_radius.dart';

/// One coloured part of an [AppStackedBar] (e.g. the share of readings in a
/// range).
@immutable
class AppStackedBarSegment {
  const AppStackedBarSegment({
    required this.value,
    required this.color,
    this.key,
  });

  /// Size of the part, in the unit of [AppStackedBar.total].
  final double value;
  final Color color;

  /// Optional key on the painted part, so tests can measure it.
  final Key? key;
}

/// Horizontal bar split into coloured parts proportional to their values,
/// with small gaps between them (e.g. below / in range / above).
///
/// Parts run from the start edge (right in Arabic). Zero and negative parts
/// are skipped. When the parts add up to less than [total], the rest is drawn
/// in [trackColor], so the bar never overstates a part. Assistive tech reads
/// [semanticLabel] instead of the bar.
class AppStackedBar extends StatelessWidget {
  const AppStackedBar({
    required this.segments,
    this.total = 100,
    this.height = 10,
    this.trackColor = AppColors.segmentedTrack,
    this.semanticLabel,
    super.key,
  });

  final List<AppStackedBarSegment> segments;

  /// The bar's 100%; never less than the sum of the parts.
  final double total;
  final double height;
  final Color trackColor;
  final String? semanticLabel;

  /// Gap between two neighbouring parts.
  static const double gap = 2;

  /// Flex resolution: parts are rounded to 1/1000 of the bar.
  static const int _resolution = 1000;

  @override
  Widget build(BuildContext context) {
    final visible = [
      for (final segment in segments)
        if (segment.value > 0) segment,
    ];
    final sum = visible.fold<double>(0, (a, s) => a + s.value);
    final whole = sum > total ? sum : total;
    final rest = whole - sum;

    int flexOf(double value) =>
        (value / whole * _resolution).round().clamp(1, _resolution);

    final parts = <Widget>[
      for (final segment in visible)
        Expanded(
          flex: flexOf(segment.value),
          child: ColoredBox(
            key: segment.key,
            color: segment.color,
            child: SizedBox(height: height),
          ),
        ),
      if (rest > 0 && rest / whole * _resolution >= 0.5)
        Expanded(
          flex: flexOf(rest),
          child: ColoredBox(
            color: trackColor,
            child: SizedBox(height: height),
          ),
        ),
    ];

    final bar = ClipRRect(
      borderRadius: BorderRadius.circular(AppRadius.pill),
      child: parts.isEmpty
          ? ColoredBox(
              color: trackColor,
              child: SizedBox(height: height, width: double.infinity),
            )
          : Row(
              children: [
                for (var i = 0; i < parts.length; i++) ...[
                  if (i > 0) const SizedBox(width: gap),
                  parts[i],
                ],
              ],
            ),
    );

    return Semantics(
      label: semanticLabel,
      excludeSemantics: true,
      container: semanticLabel != null,
      child: bar,
    );
  }
}
