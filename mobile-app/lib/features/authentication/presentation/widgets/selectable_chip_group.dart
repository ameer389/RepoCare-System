import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_choice_chip.dart';

// Multi-select group of chips (conditions, goals) with optional action chips
// like "Other". Labels come from [optionLabels] (the shared health profile
// labels); values stay the stable stored strings.
//
// Option chips carry no icon, so a known option and a value the user typed
// look the same. Action chips are outline chips with a "+" at the start edge
// (key `<keyPrefix>-<option>-add-icon`).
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
    final leading = isAction
        ? Icon(
            Icons.add_rounded,
            key: ValueKey('$keyPrefix-$option-add-icon'),
            size: 16,
            color: AppColors.brand,
          )
        : null;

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
