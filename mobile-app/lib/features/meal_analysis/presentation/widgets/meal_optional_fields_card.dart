import 'package:flutter/material.dart';

import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_text_field.dart';
import '../../../../l10n/app_localizations.dart';

/// Optional meal name and notes sent with the photo (same limits as the
/// backend: 200 and 2000 characters).
class MealOptionalFieldsCard extends StatelessWidget {
  const MealOptionalFieldsCard({
    required this.name,
    required this.notes,
    super.key,
  });

  final TextEditingController name;
  final TextEditingController notes;

  static const nameMaxLength = 200;
  static const notesMaxLength = 2000;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AppCard(
      key: const ValueKey('meal-optional-fields'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          AppTextField(
            key: const ValueKey('meal-name-field'),
            controller: name,
            label: l10n.mealNameOptional,
            hint: l10n.mealNameHint,
            maxLength: nameMaxLength,
            showCounter: false,
            textInputAction: TextInputAction.next,
          ),
          const SizedBox(height: 12),
          AppTextField(
            key: const ValueKey('meal-notes-field'),
            controller: notes,
            label: l10n.mealNotesOptional,
            hint: l10n.mealNotesHint,
            maxLength: notesMaxLength,
            showCounter: false,
            maxLines: 3,
          ),
        ],
      ),
    );
  }
}
