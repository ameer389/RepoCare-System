import 'package:flutter/material.dart';
import 'package:intl/intl.dart' as intl;

import '../../../core/theme/app_colors.dart';
import '../../../core/utils/date_grouping.dart';
import '../../../core/widgets/bidi_text.dart';
import '../../../l10n/app_localizations.dart';
import '../../ai_chat/presentation/controllers/chat_controller.dart';
import '../../trends/presentation/trend_presentation.dart';
import '../data/models/meal_analysis.dart';

// Presentation-only helpers for the meal screens. Nothing here judges a
// meal: the risk level, notes and summary come from the backend. Backend
// free text (food names, notes, the nutrition summary) is only shown when it
// is in the UI language (`backendTextMatchesLocale`), because older meals may
// be stored in the other language.

/// Backend risk level of a meal whose notes link it to report results.
const mealAttentionRiskLevel = 'ATTENTION';

/// Chat context type of a meal question.
const mealChatContextType = 'MEAL_ANALYSIS';

/// The user's name for the meal, or "Meal".
String mealDisplayName(MealAnalysis meal, AppLocalizations l10n) {
  final name = meal.mealName?.trim();
  return name == null || name.isEmpty ? l10n.mealUnnamed : name;
}

/// The page title of a meal: its name, or "Meal details" when it has none.
String mealDetailsTitle(MealAnalysis? meal, AppLocalizations l10n) {
  final name = meal?.mealName?.trim();
  return name == null || name.isEmpty ? l10n.mealDetailsTitle : name;
}

/// Whether the backend linked a completed meal to the user's report results.
bool mealIsLinkedToReports(MealAnalysis meal) {
  return !meal.failed &&
      meal.riskLevel.trim().toUpperCase() == mealAttentionRiskLevel;
}

/// The estimated calories as a value (`≈ 420`), or null when unknown.
String? mealCaloriesValue(MealAnalysis meal) {
  final calories = meal.estimatedCalories;
  return calories == null ? null : '≈ $calories';
}

/// The estimated calories with their unit (`≈ 420 kcal`, `≈ 420 سعرة`), via
/// [bidiValueUnitText]; null when unknown.
String? mealCaloriesText(MealAnalysis meal, AppLocalizations l10n) {
  final value = mealCaloriesValue(meal);
  return value == null ? null : bidiValueUnitText(value, l10n.mealKcal);
}

/// Localized label of a backend food category; null for a code this app
/// does not know (it is hidden rather than shown raw).
String? mealCategoryLabel(AppLocalizations l10n, String? category) {
  return switch (category?.trim().toUpperCase()) {
    'SUGARY_DRINK' => l10n.mealCategorySUGARY_DRINK,
    'SWEETS_DESSERT' => l10n.mealCategorySWEETS_DESSERT,
    'DATES' => l10n.mealCategoryDATES,
    'FRIED_FOOD' => l10n.mealCategoryFRIED_FOOD,
    'PROCESSED_MEAT' => l10n.mealCategoryPROCESSED_MEAT,
    'RED_MEAT' => l10n.mealCategoryRED_MEAT,
    'POULTRY' => l10n.mealCategoryPOULTRY,
    'FISH_SEAFOOD' => l10n.mealCategoryFISH_SEAFOOD,
    'EGGS' => l10n.mealCategoryEGGS,
    'DAIRY' => l10n.mealCategoryDAIRY,
    'WHITE_RICE_REFINED_GRAINS' => l10n.mealCategoryWHITE_RICE_REFINED_GRAINS,
    'WHOLE_GRAINS' => l10n.mealCategoryWHOLE_GRAINS,
    'BREAD' => l10n.mealCategoryBREAD,
    'LEGUMES' => l10n.mealCategoryLEGUMES,
    'VEGETABLES' => l10n.mealCategoryVEGETABLES,
    'FRUIT' => l10n.mealCategoryFRUIT,
    'NUTS_SEEDS' => l10n.mealCategoryNUTS_SEEDS,
    'SALTY_SNACKS' => l10n.mealCategorySALTY_SNACKS,
    'FAST_FOOD' => l10n.mealCategoryFAST_FOOD,
    'UNSWEETENED_DRINK' => l10n.mealCategoryUNSWEETENED_DRINK,
    'OTHER' => l10n.mealCategoryOTHER,
    _ => null,
  };
}

/// Colour family of a food category in the detected-foods grid.
enum MealFoodGroup {
  meat,
  grains,
  vegetables,
  fruit,
  drinks,
  sweets,
  seafood,
  legumes,
  other,
}

/// Tint (background), border tint and foreground (icon and label) of a
/// [MealFoodGroup]; decorative only, never a status.
@immutable
class MealFoodPalette {
  const MealFoodPalette({
    required this.tint,
    required this.border,
    required this.foreground,
  });

  final Color tint;
  final Color border;
  final Color foreground;

  static MealFoodPalette of(MealFoodGroup group) {
    return switch (group) {
      MealFoodGroup.meat => const MealFoodPalette(
        tint: AppColors.foodMeatTint,
        border: AppColors.foodMeatBorder,
        foreground: AppColors.foodMeat,
      ),
      MealFoodGroup.grains => const MealFoodPalette(
        tint: AppColors.foodGrainTint,
        border: AppColors.foodGrainBorder,
        foreground: AppColors.foodGrain,
      ),
      MealFoodGroup.vegetables => const MealFoodPalette(
        tint: AppColors.foodVegetableTint,
        border: AppColors.foodVegetableBorder,
        foreground: AppColors.foodVegetable,
      ),
      MealFoodGroup.fruit => const MealFoodPalette(
        tint: AppColors.foodFruitTint,
        border: AppColors.foodFruitBorder,
        foreground: AppColors.foodFruit,
      ),
      MealFoodGroup.drinks => const MealFoodPalette(
        tint: AppColors.foodDrinkTint,
        border: AppColors.foodDrinkBorder,
        foreground: AppColors.foodDrink,
      ),
      MealFoodGroup.sweets => const MealFoodPalette(
        tint: AppColors.foodSweetTint,
        border: AppColors.foodSweetBorder,
        foreground: AppColors.foodSweet,
      ),
      MealFoodGroup.seafood => const MealFoodPalette(
        tint: AppColors.foodSeafoodTint,
        border: AppColors.foodSeafoodBorder,
        foreground: AppColors.foodSeafood,
      ),
      MealFoodGroup.legumes => const MealFoodPalette(
        tint: AppColors.foodLegumeTint,
        border: AppColors.foodLegumeBorder,
        foreground: AppColors.foodLegume,
      ),
      MealFoodGroup.other => const MealFoodPalette(
        tint: AppColors.foodOtherTint,
        border: AppColors.foodOtherBorder,
        foreground: AppColors.foodOther,
      ),
    };
  }
}

/// How a food category is drawn: its colour family, icon and palette, and
/// its localized label (null for a code this app does not know).
@immutable
class MealFoodCategoryStyle {
  const MealFoodCategoryStyle({
    required this.group,
    required this.icon,
    required this.label,
  });

  final MealFoodGroup group;
  final IconData icon;
  final String? label;

  MealFoodPalette get palette => MealFoodPalette.of(group);
}

/// The style of a backend food category. Unknown or missing codes get the
/// neutral palette, a generic icon and no label.
MealFoodCategoryStyle mealFoodCategoryStyle(
  String? category,
  AppLocalizations l10n,
) {
  final (MealFoodGroup group, IconData icon) = switch (category
      ?.trim()
      .toUpperCase()) {
    'POULTRY' ||
    'RED_MEAT' ||
    'PROCESSED_MEAT' => (MealFoodGroup.meat, Icons.kebab_dining_rounded),
    'EGGS' => (MealFoodGroup.meat, Icons.egg_rounded),
    'FRIED_FOOD' => (MealFoodGroup.meat, Icons.fastfood_rounded),
    'FAST_FOOD' => (MealFoodGroup.meat, Icons.lunch_dining_rounded),
    'WHITE_RICE_REFINED_GRAINS' => (
      MealFoodGroup.grains,
      Icons.rice_bowl_rounded,
    ),
    'WHOLE_GRAINS' => (MealFoodGroup.grains, Icons.grass_rounded),
    'BREAD' => (MealFoodGroup.grains, Icons.bakery_dining_rounded),
    'SALTY_SNACKS' => (MealFoodGroup.grains, Icons.tapas_rounded),
    'VEGETABLES' => (MealFoodGroup.vegetables, Icons.eco_rounded),
    'FRUIT' || 'DATES' => (MealFoodGroup.fruit, Icons.local_florist_rounded),
    'DAIRY' => (MealFoodGroup.drinks, Icons.local_drink_rounded),
    'UNSWEETENED_DRINK' => (MealFoodGroup.drinks, Icons.water_drop_rounded),
    'SUGARY_DRINK' => (MealFoodGroup.drinks, Icons.local_cafe_rounded),
    'SWEETS_DESSERT' => (MealFoodGroup.sweets, Icons.icecream_rounded),
    'FISH_SEAFOOD' => (MealFoodGroup.seafood, Icons.set_meal_rounded),
    'LEGUMES' || 'NUTS_SEEDS' => (MealFoodGroup.legumes, Icons.grain_rounded),
    _ => (MealFoodGroup.other, Icons.restaurant_rounded),
  };
  return MealFoodCategoryStyle(
    group: group,
    icon: icon,
    label: mealCategoryLabel(l10n, category),
  );
}

/// The known categories present in [foods] (normalized codes), each once, in
/// order of first appearance; unknown and missing codes are left out.
List<String> mealDistinctCategories(
  List<DetectedFood> foods,
  AppLocalizations l10n,
) {
  final seen = <String>{};
  for (final food in foods) {
    final code = food.category?.trim().toUpperCase();
    if (code == null || mealCategoryLabel(l10n, code) == null) continue;
    seen.add(code);
  }
  return seen.toList(growable: false);
}

/// How a detected food is listed: its backend name and localized category
/// chip; when the name is in the other language and the category is known,
/// the category becomes the name (and no chip). A name with no localized
/// stand-in is kept: a short food name is not a paragraph.
({String name, String? category}) mealFoodDisplay(
  DetectedFood food,
  AppLocalizations l10n,
) {
  final name = food.name.trim();
  final category = mealCategoryLabel(l10n, food.category);
  if (backendTextMatchesLocale(name, l10n.localeName) || category == null) {
    return (name: name, category: category);
  }
  return (name: category, category: null);
}

/// The backend nutrition summary when it may be shown (non-empty and in the
/// UI language), otherwise null.
String? mealNutritionTake(MealAnalysis meal, AppLocalizations l10n) {
  final summary = meal.nutritionSummary?.trim();
  if (summary == null || summary.isEmpty) return null;
  return backendTextMatchesLocale(summary, l10n.localeName) ? summary : null;
}

/// A note's backend text when it is in the UI language, otherwise a
/// localized sentence naming the linked biomarker.
String mealNoteText(MealNote note, AppLocalizations l10n) {
  final text = note.text.trim();
  if (text.isNotEmpty && backendTextMatchesLocale(text, l10n.localeName)) {
    return text;
  }
  return l10n.mealNoteFallback(bidiIsolate(note.biomarker.trim()));
}

/// Date and time of an analysis (`Nov 25, 2026 3:15 PM`).
String mealDateTime(DateTime date, String localeName) {
  return intl.DateFormat.yMMMd(localeName).add_jm().format(date.toLocal());
}

/// Time of a recent-meal row: the clock time today and yesterday (the
/// section already names the day), otherwise a short date (with the year
/// when it is not the current one).
String mealListTime(DateTime date, DateTime now, String localeName) {
  final local = date.toLocal();
  if (calendarDaysAgo(local, now) <= 1) {
    return intl.DateFormat.jm(localeName).format(local);
  }
  final sameYear = local.year == now.toLocal().year;
  return (sameYear
          ? intl.DateFormat.MMMd(localeName)
          : intl.DateFormat.yMMMd(localeName))
      .format(local);
}

/// Opens the AI chat about [meal] with the default question.
ChatLaunchIntent mealChatIntent(MealAnalysis meal, AppLocalizations l10n) {
  return ChatLaunchIntent(
    question: l10n.mealAskQuestion,
    contextType: mealChatContextType,
    contextId: meal.mealId,
  );
}
