import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_segmented_tabs.dart';
import '../../../../../l10n/app_localizations.dart';

/// Gender as two segmented tabs (Male · Female), keyed `edit-gender-MALE` /
/// `edit-gender-FEMALE`, with its validation message under them.
class EditGenderTabs extends StatelessWidget {
  const EditGenderTabs({
    required this.gender,
    required this.onChanged,
    this.errorText,
    super.key,
  });

  /// The stored value (`MALE`, `FEMALE` or empty).
  final String gender;
  final ValueChanged<String> onChanged;
  final String? errorText;

  static const values = ['MALE', 'FEMALE'];

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        Text(
          l10n.gender,
          style: AppTextStyles.label.copyWith(fontWeight: FontWeight.w600),
        ),
        const SizedBox(height: AppSpacing.sm),
        AppSegmentedTabs(
          labels: [l10n.male, l10n.female],
          segmentKeys: [
            for (final value in values) ValueKey('edit-gender-$value'),
          ],
          // -1 (nothing selected) while the gender is not set.
          selectedIndex: values.indexOf(gender),
          onChanged: (index) => onChanged(values[index]),
        ),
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
