import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import '../meal_presentation.dart';

/// "RepoCare's nutrition take": the backend nutrition summary on a soft
/// green card. Renders nothing when there is no summary or it is not in the
/// UI language.
class MealNutritionTakeCard extends StatelessWidget {
  const MealNutritionTakeCard({required this.meal, super.key});

  final MealAnalysis meal;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final take = mealNutritionTake(meal, l10n);
    if (take == null) return const SizedBox.shrink();
    return AppCard(
      key: const ValueKey('meal-nutrition-take'),
      color: AppColors.normalTint,
      borderColor: AppColors.normalTintBorder,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const AppIconTile(
            icon: Icons.auto_awesome,
            color: AppColors.normalText,
            tint: AppColors.surface,
            size: 36,
            iconSize: 18,
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.mealNutrition,
                  style: AppTextStyles.subheading.copyWith(
                    color: AppColors.normalText,
                  ),
                ),
                const SizedBox(height: 4),
                Text(
                  take,
                  style: AppTextStyles.bodySmall.copyWith(
                    color: AppColors.textBody,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
