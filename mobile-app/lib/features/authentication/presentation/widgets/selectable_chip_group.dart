import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_choice_chip.dart';
import '../../../profile/presentation/health_profile_labels.dart';

// Multi-select group of chips (conditions, goals) with optional action chips
// like "Other". Labels come from [optionLabels] (the shared health profile
// labels) and icons from [healthOptionIcon]; values stay the stable stored
// strings.
class SelectableChipGroup extends StatelessWidget {
  const SelectableChipGroup({
    required this.options,
    required this.selectedOptions,
    required this.onChanged,
    this.actionOptions = const {},
    this.optionLabels = const {},
    this.onActionSelected,
    this.keyPrefix = 'chip',
    super.key,
  });

  final List<String> options;
  final Set<String> selectedOptions;
  final ValueChanged<Set<String>> onChanged;
  final Set<String> actionOptions;
  final Map<String, String> optionLabels;
  final ValueChanged<String>? onActionSelected;

  /// Each chip is keyed `<keyPrefix>-<option>`.
  final String keyPrefix;

  @override
  Widget build(BuildContext context) {
    return Wrap(
      spacing: AppSpacing.sm,
      runSpacing: AppSpacing.sm,
      children: [
        for (final option in options)
          _chip(option, isAction: actionOptions.contains(option)),
      ],
    );
  }

  Widget _chip(String option, {required bool isAction}) {
    final isSelected = !isAction && selectedOptions.contains(option);
    // "+ Other" already carries its plus sign in the label.
    final leading = option == HealthProfileOptions.goalOther
        ? null
        : Icon(
            healthOptionIcon(option),
            size: 16,
            color: isSelected ? AppColors.brand : AppColors.textSecondary,
          );

    return AppChoiceChip(
      key: ValueKey('$keyPrefix-$option'),
      label: optionLabels[option] ?? option,
      selected: isSelected,
      dense: true,
      exclusive: false,
      showCheck: !isAction,
      leading: leading,
      onSelected: () {
        if (isAction) {
          onActionSelected?.call(option);
          return;
        }

        final nextSelected = Set<String>.from(selectedOptions);
        if (isSelected) {
          nextSelected.remove(option);
        } else {
          nextSelected.add(option);
        }
        onChanged(nextSelected);
      },
    );
  }
}
