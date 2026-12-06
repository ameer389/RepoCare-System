import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import '../meal_presentation.dart';
import 'meal_food_category_pill.dart';

/// One detected food as a grid card in its category's palette: a white icon
/// tile, the name (wraps to two lines instead of being cut short) and the
/// category chip. An unknown category is neutral and has no chip.
class MealFoodCard extends StatelessWidget {
  const MealFoodCard({required this.food, required this.index, super.key});

  final DetectedFood food;

  /// Position in the list, for stable keys.
  final int index;

  /// The CSS 155° direction: from the top-start corner toward the
  /// bottom-end, mirrored in RTL.
  static const gradientBegin = AlignmentDirectional(-0.42, -0.91);
  static const gradientEnd = AlignmentDirectional(0.42, 0.91);

  /// Where the tint has faded to white.
  static const gradientWhiteStop = 0.62;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final style = mealFoodCategoryStyle(food.category, l10n);
    final palette = style.palette;
    final display = mealFoodDisplay(food, l10n);

    return Container(
      key: ValueKey('meal-food-$index'),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: gradientBegin,
          end: gradientEnd,
          stops: const [0, gradientWhiteStop],
          colors: [palette.tint, AppColors.surface],
        ),
        borderRadius: BorderRadius.circular(AppRadius.tileCard),
        border: Border.all(color: palette.border),
        boxShadow: AppShadows.card,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: AppIconTile(
              key: ValueKey('meal-food-icon-$index'),
              icon: style.icon,
              color: palette.foreground,
              tint: AppColors.surface,
              size: 34,
              iconSize: 18,
              radius: AppRadius.sm,
              shadow: AppShadows.tile,
            ),
          ),
          const SizedBox(height: 10),
          BidiNameText(
            display.name,
            key: ValueKey('meal-food-name-$index'),
            maxLines: 2,
            style: AppTextStyles.body.copyWith(
              fontWeight: FontWeight.w600,
              height: 1.35,
            ),
          ),
          if (display.category != null) ...[
            const Spacer(),
            const SizedBox(height: 10),
            Align(
              alignment: AlignmentDirectional.centerStart,
              child: MealFoodCategoryPill(
                key: ValueKey('meal-food-category-$index'),
                label: display.category!,
                palette: palette,
              ),
            ),
          ],
        ],
      ),
    );
  }
}
