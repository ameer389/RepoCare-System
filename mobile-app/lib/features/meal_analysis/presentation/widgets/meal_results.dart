import 'dart:io';

import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_ask_bar.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import '../meal_presentation.dart';
import 'meal_calories_card.dart';
import 'meal_failed_card.dart';
import 'meal_foods_section.dart';
import 'meal_notes_section.dart';
import 'meal_nutrition_take_card.dart';
import 'meal_photo.dart';
import 'meal_summary_card.dart';

/// The content of one analysis, shared by the inline result after an
/// analysis ([photo] set) and the saved-analysis details screen:
/// summary · calories · foods · notes linked to reports · nutrition take ·
/// "Ask about this meal", and the disclaimer. A failed analysis shows its
/// explanation with "Try again" ([onRetry]) instead.
class MealResults extends StatelessWidget {
  const MealResults({required this.meal, this.photo, this.onRetry, super.key});

  final MealAnalysis meal;

  /// The photo just analyzed; null for a saved analysis (photos are not
  /// kept).
  final File? photo;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const gap = SizedBox(height: AppSpacing.sectionGap);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (photo != null) ...[MealPhoto(file: photo!), gap],
        MealSummaryCard(meal: meal, saved: photo == null),
        gap,
        if (meal.failed)
          MealFailedCard(onRetry: onRetry)
        else ...[
          if (meal.estimatedCalories != null) ...[
            MealCaloriesCard(meal: meal),
            gap,
          ],
          MealFoodsSection(foods: meal.detectedFoods),
          if (meal.mealNotes.isNotEmpty) ...[
            const SizedBox(height: 20),
            MealNotesSection(meal: meal),
          ],
          if (mealNutritionTake(meal, l10n) != null) ...[
            gap,
            MealNutritionTakeCard(meal: meal),
          ],
          gap,
          AppAskBar(
            key: const ValueKey('meal-ask-bar'),
            text: l10n.mealAskAbout,
            onDark: false,
            onAsk: () => context.push(
              AppRoutes.aiChat,
              extra: mealChatIntent(meal, l10n),
            ),
          ),
        ],
        gap,
        Text(
          l10n.mealDisclaimer,
          key: const ValueKey('meal-disclaimer'),
          textAlign: TextAlign.center,
          style: AppTextStyles.caption.copyWith(color: AppColors.textTertiary),
        ),
      ],
    );
  }
}
