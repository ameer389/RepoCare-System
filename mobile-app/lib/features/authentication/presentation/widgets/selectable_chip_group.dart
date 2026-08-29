import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';

class SelectableChipGroup extends StatelessWidget {
  const SelectableChipGroup({
    required this.options,
    required this.selectedOptions,
    required this.onChanged,
    super.key,
  });

  final List<String> options;
  final Set<String> selectedOptions;
  final ValueChanged<Set<String>> onChanged;

  @override
  Widget build(BuildContext context) {
    return Wrap(
      spacing: AppSpacing.sm,
      runSpacing: AppSpacing.sm,
      children: options.map((option) {
        final isSelected = selectedOptions.contains(option);

        return FilterChip(
          label: Text(option),
          selected: isSelected,
          onSelected: (selected) {
            final nextSelected = Set<String>.from(selectedOptions);
            if (selected) {
              nextSelected.add(option);
            } else {
              nextSelected.remove(option);
            }
            onChanged(nextSelected);
          },
          selectedColor: AppColors.primary.withValues(alpha: 0.14),
          checkmarkColor: AppColors.primary,
          side: BorderSide(
            color: isSelected
                ? AppColors.primary
                : AppColors.primary.withValues(alpha: 0.16),
          ),
        );
      }).toList(),
    );
  }
}
