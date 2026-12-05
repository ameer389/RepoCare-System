import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import '../meal_presentation.dart';

/// Name, date and status of an analysis. On a saved analysis ([saved]) a
/// tiny line notes that photos are not kept; when the backend could not
/// estimate calories, that is said here instead of a calories card.
class MealSummaryCard extends StatelessWidget {
  const MealSummaryCard({required this.meal, this.saved = false, super.key});

  final MealAnalysis meal;
  final bool saved;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AppCard(
      key: const ValueKey('meal-summary-card'),
      radius: AppRadius.xl,
      padding: const EdgeInsets.fromLTRB(18, 16, 18, 16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          BidiNameText(
            mealDisplayName(meal, l10n),
            key: const ValueKey('meal-summary-name'),
            maxLines: 2,
            style: AppTextStyles.headlineSmall,
          ),
          const SizedBox(height: 2),
          Text(
            bidiIsolate(mealDateTime(meal.createdAt, l10n.localeName)),
            key: const ValueKey('meal-summary-date'),
            style: AppTextStyles.caption,
          ),
          const SizedBox(height: 10),
          Wrap(
            spacing: 6,
            runSpacing: 6,
            children: [
              if (meal.failed)
                AppStatusChip.neutral(
                  key: const ValueKey('meal-status-chip'),
                  label: l10n.mealNotRecognized,
                  icon: Icons.help_outline_rounded,
                )
              else
                AppStatusChip(
                  key: const ValueKey('meal-status-chip'),
                  tone: AppStatusTone.normal,
                  label: l10n.mealComplete,
                  icon: Icons.check_circle_outline_rounded,
                ),
              if (mealIsLinkedToReports(meal))
                AppStatusChip(
                  key: const ValueKey('meal-linked-chip'),
                  tone: AppStatusTone.low,
                  label: l10n.mealLinkedToReports,
                  icon: Icons.link_rounded,
                ),
            ],
          ),
          if (!meal.failed && meal.estimatedCalories == null) ...[
            const SizedBox(height: 10),
            Text(
              l10n.mealCaloriesUnavailable,
              key: const ValueKey('meal-calories-unavailable'),
              style: AppTextStyles.bodySmall.copyWith(
                color: AppColors.textSecondary,
              ),
            ),
          ],
          if (saved) ...[
            const SizedBox(height: 8),
            Text(
              l10n.mealSavedPhotoUnavailable,
              key: const ValueKey('meal-saved-photo-note'),
              style: AppTextStyles.micro.copyWith(
                color: AppColors.textTertiary,
              ),
            ),
          ],
        ],
      ),
    );
  }
}
