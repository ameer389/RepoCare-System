import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_text_styles.dart';
import 'bidi_text.dart';

/// Vital / metric tile: optional small icon + label, then the value
/// (Alexandria) with its unit. The value+unit pair is bidi-isolated so
/// "75 bpm" or "98%" never flips inside Arabic text.
class AppMetricTile extends StatelessWidget {
  const AppMetricTile({
    required this.label,
    required this.value,
    this.unit,
    this.icon,
    this.iconColor,
    this.valueColor = AppColors.ink,
    this.valueStyle = AppTextStyles.metricM,
    this.trailing,
    this.isolateValue = true,
    this.labelMaxLines = 1,
    super.key,
  });

  final String label;
  final String value;
  final String? unit;
  final IconData? icon;
  final Color? iconColor;
  final Color valueColor;
  final TextStyle valueStyle;

  /// Optional widget at the end of the label row (e.g. a status chip).
  final Widget? trailing;

  /// Renders the value and unit as one left-to-right run (default). Turn it
  /// off for a value that is itself localized words, such as a duration
  /// ("8 h 0 min" / "8 س 0 د"), which must follow the paragraph direction.
  final bool isolateValue;

  /// Lines the label may wrap to before it is cut.
  final int labelMaxLines;

  @override
  Widget build(BuildContext context) {
    final unitText = unit?.trim();
    final hasUnit = unitText != null && unitText.isNotEmpty;

    return Semantics(
      label: '$label ${hasUnit ? '$value $unitText' : value}',
      excludeSemantics: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          Row(
            children: [
              if (icon != null) ...[
                Icon(icon, size: 15, color: iconColor ?? AppColors.brand),
                const SizedBox(width: 6),
              ],
              Flexible(
                child: Text(
                  label,
                  maxLines: labelMaxLines,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.caption,
                ),
              ),
              if (trailing != null) ...[const Spacer(), trailing!],
            ],
          ),
          const SizedBox(height: 2),
          // One LTR-isolated run: always "75 bpm", never "bpm75" in RTL.
          if (isolateValue)
            BidiValueUnit(
              value: value,
              unit: unit,
              valueStyle: valueStyle.copyWith(color: valueColor),
              unitStyle: AppTextStyles.unit,
            )
          else
            Text.rich(
              TextSpan(
                children: [
                  TextSpan(text: value),
                  if (hasUnit)
                    TextSpan(text: ' $unitText', style: AppTextStyles.unit),
                ],
              ),
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: valueStyle.copyWith(color: valueColor),
            ),
        ],
      ),
    );
  }
}
