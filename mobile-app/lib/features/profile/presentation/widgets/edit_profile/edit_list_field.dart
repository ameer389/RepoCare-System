import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../core/widgets/app_choice_chip.dart';
import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../core/widgets/app_text_entry_sheet.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../health_profile_labels.dart';
import '../profile/profile_health_chip.dart';

/// Editable health profile list: the current values as removable coloured
/// chips, an "Add" soft chip that opens the add sheet, and — for conditions
/// and goals — quick picks for the known options not selected yet.
///
/// Keys: `edit-chip-<listKey>-<value>`, `edit-remove-<listKey>-<value>`,
/// `edit-add-<listKey>`, `edit-quick-<listKey>-<value>`; in the sheet
/// `edit-add-value-field` and `edit-add-value-confirm`.
class EditListField extends StatelessWidget {
  const EditListField({
    required this.listKey,
    required this.list,
    required this.title,
    required this.values,
    required this.onAdd,
    required this.onRemove,
    this.errorText,
    super.key,
  });

  /// Short name used in the keys (`chronic`, `goals`, `allergies`,
  /// `medications`).
  final String listKey;
  final HealthProfileList list;
  final String title;
  final List<String> values;
  final String? errorText;

  /// Adds a stored value (a quick pick adds the English option exactly as
  /// registration stores it).
  final ValueChanged<String> onAdd;
  final ValueChanged<String> onRemove;

  /// A list holds at most this many values (backend contract).
  static const int maxValues = 20;

  /// Longest value the add sheet accepts.
  static const int maxValueLength = 100;

  static const addFieldKey = ValueKey('edit-add-value-field');
  static const addConfirmKey = ValueKey('edit-add-value-confirm');

  Future<void> _openAddSheet(BuildContext context) async {
    final l10n = AppLocalizations.of(context);
    final value = await showAppTextEntrySheet(
      context,
      title: title,
      hint: l10n.enterValue,
      maxLength: maxValueLength,
      fieldKey: addFieldKey,
      confirmKey: addConfirmKey,
      validate: (raw, trimmed) {
        if (trimmed.isEmpty || raw.length > maxValueLength) {
          return l10n.validationListItem;
        }
        if (values.length >= maxValues) {
          return l10n.validationListLimit;
        }
        if (values.contains(trimmed)) {
          return l10n.validationListDuplicate;
        }
        return null;
      },
    );
    if (value == null) return;
    onAdd(value);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final quickPicks = values.length >= maxValues
        ? const <String>[]
        : unselectedHealthOptions(list, values);
    final tone = AppStatusColors.of(healthProfileTone(list));

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        Text(
          title,
          style: AppTextStyles.label.copyWith(fontWeight: FontWeight.w600),
        ),
        const SizedBox(height: AppSpacing.sm),
        Wrap(
          spacing: AppSpacing.sm,
          runSpacing: AppSpacing.sm,
          crossAxisAlignment: WrapCrossAlignment.center,
          children: [
            for (final value in values)
              ProfileHealthChip(
                key: ValueKey('edit-chip-$listKey-$value'),
                list: list,
                value: value,
                trailing: Tooltip(
                  message: l10n.remove,
                  child: InkResponse(
                    key: ValueKey('edit-remove-$listKey-$value'),
                    onTap: () => onRemove(value),
                    radius: 16,
                    child: Padding(
                      padding: const EdgeInsets.all(AppSpacing.xs),
                      child: Icon(
                        Icons.close_rounded,
                        size: 16,
                        color: tone.text,
                      ),
                    ),
                  ),
                ),
              ),
            AppButton(
              key: ValueKey('edit-add-$listKey'),
              label: l10n.add,
              icon: Icons.add_rounded,
              variant: AppButtonVariant.soft,
              dense: true,
              expand: false,
              onPressed: () => _openAddSheet(context),
            ),
          ],
        ),
        if (quickPicks.isNotEmpty) ...[
          const SizedBox(height: 10),
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.sm,
            children: [
              for (final option in quickPicks)
                AppChoiceChip(
                  key: ValueKey('edit-quick-$listKey-$option'),
                  label: healthProfileLabel(list, option, l10n).label,
                  selected: false,
                  dense: true,
                  exclusive: false,
                  leading: const Icon(
                    Icons.add_rounded,
                    size: 16,
                    color: AppColors.brand,
                  ),
                  onSelected: () => onAdd(option),
                ),
            ],
          ),
        ],
        if (errorText != null) ...[
          const SizedBox(height: 6),
          Text(
            errorText!,
            style: AppTextStyles.caption.copyWith(color: AppColors.error),
          ),
        ],
      ],
    );
  }
}
