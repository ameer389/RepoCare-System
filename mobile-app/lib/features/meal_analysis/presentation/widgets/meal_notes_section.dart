import 'package:flutter/material.dart';

import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import '../meal_presentation.dart';
import 'meal_note_card.dart';

/// "Linked to your report results": the backend notes, one card each. When
/// the meal carries the "Linked to your reports" chip, one line explains
/// that the chip comes from these notes. Renders nothing without notes.
class MealNotesSection extends StatelessWidget {
  const MealNotesSection({required this.meal, super.key});

  final MealAnalysis meal;

  @override
  Widget build(BuildContext context) {
    if (meal.mealNotes.isEmpty) return const SizedBox.shrink();
    final l10n = AppLocalizations.of(context);
    return Column(
      key: const ValueKey('meal-notes-section'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(title: l10n.mealLinkedNotesTitle),
        if (mealIsLinkedToReports(meal))
          Text(
            l10n.mealLinkedExplain,
            key: const ValueKey('meal-linked-explain'),
            style: AppTextStyles.caption,
          ),
        for (final note in meal.mealNotes) ...[
          const SizedBox(height: 8),
          MealNoteCard(note: note),
        ],
      ],
    );
  }
}
