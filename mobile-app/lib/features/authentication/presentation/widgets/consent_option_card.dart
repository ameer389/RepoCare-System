import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_status_chip.dart';

// Card for one consent item: icon tile, title, a "Required" (brand) or
// "Optional" (muted) tag, the description and a brand switch.
class ConsentOptionCard extends StatelessWidget {
  const ConsentOptionCard({
    required this.title,
    required this.label,
    required this.description,
    required this.value,
    required this.onChanged,
    this.enabled = true,
    this.isRequired = false,
    this.icon = Icons.verified_user_outlined,
    this.switchKey,
    super.key,
  });

  final String title;

  /// The tag text ("Required" / "Optional").
  final String label;
  final String description;
  final bool value;
  final ValueChanged<bool>? onChanged;
  final bool enabled;

  /// Brand tag for a required consent; muted for an optional one.
  final bool isRequired;
  final IconData icon;
  final Key? switchKey;

  @override
  Widget build(BuildContext context) {
    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              AppIconTile(
                icon: icon,
                size: 40,
                color: enabled ? AppColors.brand : AppColors.textSecondary,
                tint: enabled ? AppColors.brandTint : AppColors.neutralTint,
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(title, style: AppTextStyles.subheading),
                    const SizedBox(height: 4),
                    isRequired
                        ? AppStatusChip.info(label: label, dense: true)
                        : AppStatusChip.neutral(label: label, dense: true),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              Switch(
                key: switchKey,
                value: value,
                onChanged: enabled ? onChanged : null,
                thumbColor: const WidgetStatePropertyAll(AppColors.surface),
                trackColor: WidgetStateProperty.resolveWith(
                  (states) => states.contains(WidgetState.selected)
                      ? AppColors.brand
                      : AppColors.segmentedTrack,
                ),
                trackOutlineColor: const WidgetStatePropertyAll(
                  Colors.transparent,
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          Text(
            description,
            style: AppTextStyles.bodySmall.copyWith(
              color: AppColors.textSecondary,
            ),
          ),
        ],
      ),
    );
  }
}
