import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_hero_card.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import '../meal_presentation.dart';

/// Compact navy card with the estimated calories, big (`≈ 420 kcal`), and
/// the muted "estimate" note. Renders nothing when calories are unknown.
class MealCaloriesCard extends StatelessWidget {
  const MealCaloriesCard({required this.meal, super.key});

  final MealAnalysis meal;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final value = mealCaloriesValue(meal);
    final text = mealCaloriesText(meal, l10n);
    if (value == null || text == null) return const SizedBox.shrink();
    // Same string as bidiValueUnitText, split so the unit can be smaller.
    final unit = text.substring(value.length);

    return AppHeroCard(
      key: const ValueKey('meal-calories-card'),
      radius: AppRadius.xl,
      padding: const EdgeInsetsDirectional.fromSTEB(20, 18, 20, 18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.mealCalories,
            style: AppTextStyles.label.copyWith(color: AppColors.onDarkMuted),
          ),
          const SizedBox(height: 10),
          Text.rich(
            TextSpan(
              children: [
                TextSpan(text: value),
                TextSpan(
                  text: unit,
                  style: AppTextStyles.body.copyWith(
                    color: AppColors.onDarkSecondary,
                  ),
                ),
              ],
            ),
            key: const ValueKey('meal-calories-value'),
            style: AppTextStyles.metricHero.copyWith(color: AppColors.onDark),
          ),
          const SizedBox(height: 10),
          Text(
            l10n.mealEstimateNote,
            style: AppTextStyles.caption.copyWith(color: AppColors.onDarkMuted),
          ),
        ],
      ),
    );
  }
}
