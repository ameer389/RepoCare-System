import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/presentation/meal_presentation.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

final en = AppLocalizationsEn();
final ar = AppLocalizationsAr();

MealAnalysis meal({
  String? name,
  String status = 'COMPLETED',
  int? calories = 420,
  String? summary = 'A balanced plate.',
  String risk = 'UNKNOWN',
  List<Map<String, dynamic>> foods = const [],
}) {
  return MealAnalysis.fromJson({
    'mealId': 'meal-1',
    'mealName': name,
    'status': status,
    'detectedFoods': foods,
    'estimatedCalories': calories,
    'nutritionSummary': summary,
    'riskLevel': risk,
    'createdAt': '2026-11-25T12:15:00Z',
    'updatedAt': '2026-11-25T12:15:00Z',
  });
}

MealNote note({
  String text = 'Limit sugary drinks.',
  String biomarker = 'HBA1C',
}) {
  return MealNote(
    key: 'K',
    kind: 'LIMIT',
    text: text,
    biomarker: biomarker,
    reportDate: '2026-06-20',
    source: 'ADA Standards',
  );
}

void main() {
  setUpAll(() => initializeDateFormatting('en'));

  test('display name falls back to "Meal"; title to "Meal details"', () {
    expect(mealDisplayName(meal(name: '  Lunch '), en), 'Lunch');
    expect(mealDisplayName(meal(), en), 'Meal');
    expect(mealDisplayName(meal(name: ' '), ar), 'وجبة');
    expect(mealDetailsTitle(meal(), ar), 'تفاصيل الوجبة');
    expect(mealDetailsTitle(null, en), 'Meal details');
    expect(mealDetailsTitle(meal(name: 'Lunch'), ar), 'Lunch');
  });

  test('linked to reports only for completed ATTENTION meals', () {
    expect(mealIsLinkedToReports(meal(risk: 'ATTENTION')), isTrue);
    expect(mealIsLinkedToReports(meal(risk: 'NO_ATTENTION')), isFalse);
    expect(
      mealIsLinkedToReports(meal(risk: 'ATTENTION', status: 'FAILED')),
      isFalse,
    );
  });

  test('calories use bidiValueUnitText in both languages', () {
    expect(mealCaloriesValue(meal()), '≈ 420');
    expect(mealCaloriesText(meal(), en), bidiValueUnitText('≈ 420', 'kcal'));
    expect(mealCaloriesText(meal(), en), '≈ 420 kcal');
    expect(mealCaloriesText(meal(), ar), '≈ 420 سعرة');
    expect(mealCaloriesText(meal(calories: null), en), isNull);
  });

  test('known categories are localized, unknown ones hidden', () {
    expect(mealCategoryLabel(ar, 'POULTRY'), 'دواجن');
    expect(mealCategoryLabel(en, 'other'), 'Other');
    expect(mealCategoryLabel(en, 'FUTURE_VALUE'), isNull);
    expect(mealCategoryLabel(en, null), isNull);
  });

  test('food names follow the UI language, with the category as fallback', () {
    const chicken = DetectedFood(name: 'Grilled chicken', category: 'POULTRY');
    expect(mealFoodDisplay(chicken, en), (
      name: 'Grilled chicken',
      category: 'Poultry',
    ));
    // English name in the Arabic UI: the localized category stands in.
    expect(mealFoodDisplay(chicken, ar), (name: 'دواجن', category: null));
    // No known category: the short name is kept.
    const mystery = DetectedFood(name: 'Kombucha', category: 'FUTURE');
    expect(mealFoodDisplay(mystery, ar), (name: 'Kombucha', category: null));
    const arabic = DetectedFood(
      name: 'أرز',
      category: 'WHITE_RICE_REFINED_GRAINS',
    );
    expect(mealFoodDisplay(arabic, ar).name, 'أرز');
  });

  test('nutrition take is shown only in the UI language', () {
    expect(mealNutritionTake(meal(), en), 'A balanced plate.');
    expect(mealNutritionTake(meal(), ar), isNull);
    expect(
      mealNutritionTake(meal(summary: 'وجبة متوازنة.'), ar),
      'وجبة متوازنة.',
    );
    expect(mealNutritionTake(meal(summary: '  '), en), isNull);
    expect(mealNutritionTake(meal(summary: null), en), isNull);
  });

  test('note text falls back to a localized sentence with the biomarker', () {
    expect(mealNoteText(note(), en), 'Limit sugary drinks.');
    expect(
      mealNoteText(note(), ar),
      'هذه الوجبة مرتبطة بنتيجة ${bidiIsolate('HBA1C')} في تقريرك.',
    );
    expect(mealNoteText(note(text: 'قلل السكريات.'), ar), 'قلل السكريات.');
  });

  test('list time: clock today and yesterday, short date later', () {
    final now = DateTime(2026, 11, 25, 18);
    String time(DateTime date) =>
        mealListTime(date, now, 'en').replaceAll(' ', ' ');
    expect(time(DateTime(2026, 11, 25, 9, 5)), '9:05 AM');
    expect(time(DateTime(2026, 11, 24, 20)), '8:00 PM');
    expect(time(DateTime(2026, 11, 20, 8)), 'Nov 20');
    expect(time(DateTime(2025, 11, 20, 8)), 'Nov 20, 2025');
  });

  test('chat intent carries the meal context and question', () {
    final intent = mealChatIntent(meal(), ar);
    expect(intent.contextType, 'MEAL_ANALYSIS');
    expect(intent.contextId, 'meal-1');
    expect(intent.question, 'ما رأيك في هذه الوجبة؟');
    expect(
      mealChatIntent(meal(), en).question,
      'What do you think of this meal?',
    );
  });

  group('food category style', () {
    const groups = {
      'POULTRY': MealFoodGroup.meat,
      'RED_MEAT': MealFoodGroup.meat,
      'PROCESSED_MEAT': MealFoodGroup.meat,
      'EGGS': MealFoodGroup.meat,
      'FRIED_FOOD': MealFoodGroup.meat,
      'FAST_FOOD': MealFoodGroup.meat,
      'WHITE_RICE_REFINED_GRAINS': MealFoodGroup.grains,
      'WHOLE_GRAINS': MealFoodGroup.grains,
      'BREAD': MealFoodGroup.grains,
      'SALTY_SNACKS': MealFoodGroup.grains,
      'VEGETABLES': MealFoodGroup.vegetables,
      'FRUIT': MealFoodGroup.fruit,
      'DATES': MealFoodGroup.fruit,
      'DAIRY': MealFoodGroup.drinks,
      'UNSWEETENED_DRINK': MealFoodGroup.drinks,
      'SUGARY_DRINK': MealFoodGroup.drinks,
      'SWEETS_DESSERT': MealFoodGroup.sweets,
      'FISH_SEAFOOD': MealFoodGroup.seafood,
      'LEGUMES': MealFoodGroup.legumes,
      'NUTS_SEEDS': MealFoodGroup.legumes,
      'OTHER': MealFoodGroup.other,
    };

    test('every backend category maps to its group with a label', () {
      for (final MapEntry(key: code, value: group) in groups.entries) {
        final style = mealFoodCategoryStyle(code, ar);
        expect(style.group, group, reason: code);
        expect(style.label, mealCategoryLabel(ar, code), reason: code);
        expect(style.label, isNotNull, reason: code);
      }
    });

    test('icons fit the category', () {
      IconData icon(String code) => mealFoodCategoryStyle(code, en).icon;
      expect(icon('POULTRY'), Icons.kebab_dining_rounded);
      expect(icon('EGGS'), Icons.egg_rounded);
      expect(icon('WHITE_RICE_REFINED_GRAINS'), Icons.rice_bowl_rounded);
      expect(icon('BREAD'), Icons.bakery_dining_rounded);
      expect(icon('VEGETABLES'), Icons.eco_rounded);
      expect(icon('DAIRY'), Icons.local_drink_rounded);
      expect(icon('SWEETS_DESSERT'), Icons.icecream_rounded);
      expect(icon('FISH_SEAFOOD'), Icons.set_meal_rounded);
      expect(icon('LEGUMES'), Icons.grain_rounded);
      expect(icon('OTHER'), Icons.restaurant_rounded);
    });

    test('codes are matched case-insensitively', () {
      expect(mealFoodCategoryStyle(' poultry ', en).group, MealFoodGroup.meat);
      expect(mealFoodCategoryStyle(' poultry ', en).label, 'Poultry');
    });

    test('unknown or missing category: neutral, generic icon, no label', () {
      for (final code in [null, '', 'FUTURE_VALUE']) {
        final style = mealFoodCategoryStyle(code, en);
        expect(style.group, MealFoodGroup.other);
        expect(style.icon, Icons.restaurant_rounded);
        expect(style.label, isNull);
        expect(style.palette.tint, AppColors.neutralTint);
        expect(style.palette.foreground, AppColors.textSecondary);
      }
    });

    test('palettes are the food tokens, distinct and never status tints', () {
      final m = MealFoodPalette.of(MealFoodGroup.meat);
      expect(m.tint, AppColors.foodMeatTint);
      expect(m.border, AppColors.foodMeatBorder);
      expect(m.foreground, AppColors.foodMeat);
      expect(
        MealFoodPalette.of(MealFoodGroup.vegetables).foreground,
        AppColors.foodVegetable,
      );

      final colourful = MealFoodGroup.values.where(
        (g) => g != MealFoodGroup.other,
      );
      final tints = {for (final g in colourful) MealFoodPalette.of(g).tint};
      expect(tints, hasLength(colourful.length));
      final status = {
        AppColors.normalTint,
        AppColors.highTint,
        AppColors.lowTint,
        AppColors.fluctuatingTint,
        AppColors.brandTint,
        AppColors.normalText,
        AppColors.highText,
        AppColors.lowText,
        AppColors.fluctuatingText,
      };
      for (final g in colourful) {
        final palette = MealFoodPalette.of(g);
        expect(status.contains(palette.tint), isFalse, reason: g.name);
        expect(status.contains(palette.foreground), isFalse, reason: g.name);
      }
    });

    test('distinct categories: known codes once, first-seen order', () {
      const foods = [
        DetectedFood(name: 'Rice', category: 'WHITE_RICE_REFINED_GRAINS'),
        DetectedFood(name: 'Chicken', category: 'poultry'),
        DetectedFood(name: 'Bread', category: 'WHITE_RICE_REFINED_GRAINS'),
        DetectedFood(name: 'Mystery', category: 'FUTURE_VALUE'),
        DetectedFood(name: 'Water'),
        DetectedFood(name: 'Turkey', category: 'POULTRY'),
      ];
      expect(mealDistinctCategories(foods, en), [
        'WHITE_RICE_REFINED_GRAINS',
        'POULTRY',
      ]);
      expect(mealDistinctCategories(const [], en), isEmpty);
    });
  });
}
