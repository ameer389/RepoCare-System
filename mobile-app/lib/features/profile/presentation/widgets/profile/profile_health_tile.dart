import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_icon_tile.dart';
import '../../../../../core/widgets/app_metric_tile.dart';
import '../../../../../l10n/app_localizations.dart';

/// One of the four "health profile at a glance" tiles: an icon tile, the
/// label and the value with its unit. A missing value shows "—" and a small
/// "Add" button.
class ProfileHealthTile extends StatelessWidget {
  const ProfileHealthTile({
    required this.id,
    required this.icon,
    required this.label,
    required this.value,
    required this.onAdd,
    this.unit,
    this.isolateValue = true,
    this.iconColor = AppColors.brand,
    this.iconTint = AppColors.brandTint,
    super.key,
  });

  /// Stable name used in the tile's keys (`age`, `gender`…).
  final String id;
  final IconData icon;
  final String label;

  /// Null when the value is not set.
  final String? value;
  final String? unit;

  /// Keeps a number and its unit as one left-to-right run; off for a value
  /// that is a word (gender).
  final bool isolateValue;
  final Color iconColor;
  final Color iconTint;
  final VoidCallback onAdd;

  /// Shown in place of a missing value.
  static const missingValue = '—';

  @override
  Widget build(BuildContext context) {
    final missing = value == null;
    return AppCard(
      key: ValueKey('profile-tile-$id'),
      padding: const EdgeInsets.all(14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          Row(
            children: [
              AppIconTile(
                icon: icon,
                color: iconColor,
                tint: iconTint,
                size: 36,
              ),
              const Spacer(),
              if (missing)
                TextButton(
                  key: ValueKey('profile-tile-$id-add'),
                  onPressed: onAdd,
                  style: TextButton.styleFrom(
                    padding: const EdgeInsets.symmetric(
                      horizontal: AppSpacing.sm,
                    ),
                    minimumSize: const Size(44, 32),
                    tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                    textStyle: AppTextStyles.label.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  child: Text(AppLocalizations.of(context).add),
                ),
            ],
          ),
          const SizedBox(height: 10),
          AppMetricTile(
            label: label,
            value: value ?? missingValue,
            unit: missing ? null : unit,
            isolateValue: isolateValue,
            valueStyle: AppTextStyles.metricS,
            valueColor: missing ? AppColors.textTertiary : AppColors.ink,
          ),
        ],
      ),
    );
  }
}
