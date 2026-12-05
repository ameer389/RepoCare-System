import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import '../meal_presentation.dart';
import 'meal_food_card.dart';
import 'meal_food_category_pill.dart';

/// "Detected foods · {n} foods": a wrapping row of pills, one per category
/// present, then the foods as a two-column grid of colourful cards, and the
/// muted "identification is approximate". Backend confidence values are not
/// shown.
class MealFoodsSection extends StatelessWidget {
  const MealFoodsSection({required this.foods, super.key});

  final List<DetectedFood> foods;

  /// Gap between grid cards, both ways.
  static const double gridGap = 10;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final categories = mealDistinctCategories(foods, l10n);
    return Column(
      key: const ValueKey('meal-foods-section'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(
          title: l10n.mealFoods,
          trailingText: l10n.mealFoodCount(foods.length),
        ),
        const SizedBox(height: 8),
        if (foods.isEmpty)
          AppCard(
            child: Text(
              l10n.mealNoFoods,
              style: AppTextStyles.bodySmall.copyWith(
                color: AppColors.textSecondary,
              ),
            ),
          )
        else ...[
          if (categories.isNotEmpty) ...[
            Wrap(
              key: const ValueKey('meal-food-categories'),
              spacing: 6,
              runSpacing: 6,
              children: [
                for (final code in categories)
                  _summaryPill(code, mealFoodCategoryStyle(code, l10n)),
              ],
            ),
            const SizedBox(height: 12),
          ],
          _FoodGrid(foods: foods),
        ],
        const SizedBox(height: 8),
        Text(
          l10n.mealFoodNote,
          style: AppTextStyles.caption.copyWith(color: AppColors.textTertiary),
        ),
      ],
    );
  }

  Widget _summaryPill(String code, MealFoodCategoryStyle style) {
    return MealFoodCategoryPill(
      key: ValueKey('meal-food-pill-$code'),
      label: style.label!,
      palette: style.palette,
      showDot: true,
    );
  }
}

/// Two cards per row; both cards of a row share the taller one's height.
class _FoodGrid extends StatelessWidget {
  const _FoodGrid({required this.foods});

  final List<DetectedFood> foods;

  @override
  Widget build(BuildContext context) {
    return Column(
      key: const ValueKey('meal-food-grid'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (var i = 0; i < foods.length; i += 2) ...[
          if (i > 0) const SizedBox(height: MealFoodsSection.gridGap),
          IntrinsicHeight(
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Expanded(
                  child: MealFoodCard(food: foods[i], index: i),
                ),
                const SizedBox(width: MealFoodsSection.gridGap),
                Expanded(
                  child: i + 1 < foods.length
                      ? MealFoodCard(food: foods[i + 1], index: i + 1)
                      : const SizedBox.shrink(),
                ),
              ],
            ),
          ),
        ],
      ],
    );
  }
}
