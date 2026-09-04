import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';

// Reusable group of selectable chips with optional action chips like "Other".
class SelectableChipGroup extends StatelessWidget {
  const SelectableChipGroup({
    required this.options,
    required this.selectedOptions,
    required this.onChanged,
    this.actionOptions = const {},
    this.optionLabels = const {},
    this.onActionSelected,
    super.key,
  });

  final List<String> options;
  final Set<String> selectedOptions;
  final ValueChanged<Set<String>> onChanged;
  final Set<String> actionOptions;
  final Map<String, String> optionLabels;
  final ValueChanged<String>? onActionSelected;

  @override
  Widget build(BuildContext context) {
    // Builds each chip from stable option values and localized display labels.
    return Wrap(
      spacing: AppSpacing.sm,
      runSpacing: AppSpacing.sm,
      children: options.map((option) {
        final isAction = actionOptions.contains(option);
        final isSelected = !isAction && selectedOptions.contains(option);
        final label = optionLabels[option] ?? option;
        final avatar = option == '+ Other'
            ? null
            : Icon(
                isSelected ? Icons.check_rounded : _iconForOption(option),
                size: 17,
                color: isSelected ? AppColors.blue : AppColors.textSecondary,
              );

        return FilterChip(
          label: Text(label),
          avatar: avatar,
          selected: isSelected,
          onSelected: (selected) {
            if (isAction) {
              onActionSelected?.call(option);
              return;
            }

            final nextSelected = Set<String>.from(selectedOptions);
            if (selected) {
              nextSelected.add(option);
            } else {
              nextSelected.remove(option);
            }
            onChanged(nextSelected);
          },
          showCheckmark: false,
          backgroundColor: AppColors.surface.withValues(alpha: 0.78),
          selectedColor: AppColors.sky.withValues(alpha: 0.14),
          labelStyle: TextStyle(
            color: isSelected ? AppColors.blue : AppColors.textSecondary,
            fontWeight: FontWeight.w800,
          ),
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 10),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(AppRadius.lg),
          ),
          side: BorderSide(
            color: isSelected
                ? AppColors.sky
                : AppColors.textSecondary.withValues(alpha: 0.16),
            width: isSelected ? 1.6 : 1,
          ),
        );
      }).toList(),
    );
  }

  // Chooses a health-related icon for known condition and goal options.
  IconData _iconForOption(String option) {
    return switch (option) {
      'Diabetes' => Icons.water_drop_outlined,
      'Hypertension' => Icons.monitor_heart_outlined,
      'Heart Disease' => Icons.favorite_border_rounded,
      'Kidney Disease' => Icons.water_outlined,
      'Thyroid Disorder' => Icons.show_chart_rounded,
      'Other' => Icons.add_rounded,
      'Control Blood Sugar' => Icons.water_drop_outlined,
      'Improve Heart Health' => Icons.favorite_border_rounded,
      'Monitor Vital Signs' => Icons.monitor_heart_outlined,
      'Understand Medical Reports' => Icons.description_outlined,
      '+ Other' => Icons.add_rounded,
      _ => Icons.circle_outlined,
    };
  }
}
