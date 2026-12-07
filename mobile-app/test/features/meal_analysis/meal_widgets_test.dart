import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter/rendering.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/theme/app_radius.dart';
import 'package:mobile/core/widgets/app_icon_tile.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/presentation/widgets/meal_analyzing_card.dart';
import 'package:mobile/features/meal_analysis/presentation/meal_presentation.dart';
import 'package:mobile/features/meal_analysis/presentation/widgets/meal_capture_card.dart';
import 'package:mobile/features/meal_analysis/presentation/widgets/meal_food_card.dart';
import 'package:mobile/features/meal_analysis/presentation/widgets/meal_food_category_pill.dart';
import 'package:mobile/features/meal_analysis/presentation/widgets/meal_foods_section.dart';
import 'package:mobile/features/meal_analysis/presentation/widgets/meal_results.dart';
import 'package:mobile/features/meal_analysis/presentation/widgets/recent_meal_row.dart';
import 'package:mobile/l10n/app_localizations.dart';

Map<String, dynamic> mealJson({
  String? name,
  String status = 'COMPLETED',
  int? calories = 520,
  String? summary = 'Actual backend summary',
  String risk = 'UNKNOWN',
  List<Map<String, dynamic>>? foods,
  List<Map<String, dynamic>>? notes,
}) => {
  'mealId': 'meal-1',
  'mealName': name,
  'status': status,
  'detectedFoods':
      foods ??
      [
        {'name': 'Chicken', 'confidence': 0.91},
        {'name': 'Rice', 'confidence': null},
      ],
  'mealNotes': ?notes,
  'estimatedCalories': calories,
  'nutritionSummary': summary,
  'riskLevel': risk,
  'createdAt': '2026-11-25T12:15:00Z',
  'updatedAt': '2026-11-25T12:15:00Z',
};

MealAnalysis meal({
  String? name,
  String status = 'COMPLETED',
  int? calories = 520,
  String? summary = 'Actual backend summary',
  String risk = 'UNKNOWN',
  List<Map<String, dynamic>>? foods,
  List<Map<String, dynamic>>? notes,
}) => MealAnalysis.fromJson(
  mealJson(
    name: name,
    status: status,
    calories: calories,
    summary: summary,
    risk: risk,
    foods: foods,
    notes: notes,
  ),
);

Map<String, dynamic> noteJson({
  String key = 'K',
  String kind = 'LIMIT',
  String text = 'Limit sweet drinks with this meal.',
}) => {
  'key': key,
  'kind': kind,
  'text': text,
  'biomarker': 'HBA1C',
  'reportDate': '2026-06-20',
  'source': 'Backend source',
};

Future<void> pumpHost(
  WidgetTester tester,
  Widget child, {
  Locale locale = const Locale('en'),
  bool disableAnimations = false,
  bool settle = true,
}) async {
  tester.view.physicalSize = const Size(400, 2400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  await tester.pumpWidget(
    MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: Builder(
        builder: (context) => MediaQuery(
          data: MediaQuery.of(
            context,
          ).copyWith(disableAnimations: disableAnimations),
          child: Scaffold(
            body: SingleChildScrollView(
              padding: const EdgeInsets.all(16),
              child: child,
            ),
          ),
        ),
      ),
    ),
  );
  if (settle) await tester.pumpAndSettle();
}

void main() {
  group('MealCaptureCard', () {
    testWidgets('example photo, tip and the two capture actions', (
      tester,
    ) async {
      var camera = 0;
      var gallery = 0;
      await pumpHost(
        tester,
        MealCaptureCard(onCamera: () => camera++, onGallery: () => gallery++),
      );
      expect(find.byKey(const ValueKey('meal-example-pill')), findsOneWidget);
      expect(find.text('Example'), findsOneWidget);
      expect(find.textContaining('Photograph your meal'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('meal-capture-camera')));
      await tester.tap(find.byKey(const ValueKey('meal-capture-gallery')));
      expect((camera, gallery), (1, 1));

      // The two buttons share one row.
      expect(
        tester.getTopLeft(find.byKey(const ValueKey('meal-capture-camera'))).dy,
        tester
            .getTopLeft(find.byKey(const ValueKey('meal-capture-gallery')))
            .dy,
      );
    });

    testWidgets('Arabic labels, camera first at the start edge', (
      tester,
    ) async {
      await pumpHost(
        tester,
        MealCaptureCard(onCamera: () {}, onGallery: () {}),
        locale: const Locale('ar'),
      );
      expect(find.text('مثال'), findsOneWidget);
      expect(find.text('التقاط صورة'), findsOneWidget);
      expect(find.text('من المعرض'), findsOneWidget);
      expect(
        tester.getCenter(find.byKey(const ValueKey('meal-capture-camera'))).dx,
        greaterThan(
          tester
              .getCenter(find.byKey(const ValueKey('meal-capture-gallery')))
              .dx,
        ),
      );
      expect(tester.takeException(), isNull);
    });
  });

  group('MealAnalyzingCard', () {
    final photo = File('assets/images/meal_example.jpg');

    testWidgets('scanning line animates with the analyzing copy', (
      tester,
    ) async {
      await pumpHost(tester, MealAnalyzingCard(file: photo), settle: false);
      await tester.pump(const Duration(milliseconds: 100));
      expect(find.text('Analyzing your meal…'), findsOneWidget);
      expect(find.text('This may take a few seconds.'), findsOneWidget);
      expect(find.byKey(const ValueKey('meal-scan-line')), findsOneWidget);
      expect(tester.hasRunningAnimations, isTrue);
    });

    testWidgets('reduced motion keeps the line still', (tester) async {
      await pumpHost(
        tester,
        MealAnalyzingCard(file: photo),
        locale: const Locale('ar'),
        disableAnimations: true,
      );
      expect(find.text('نحلل وجبتك…'), findsOneWidget);
      expect(find.text('قد يستغرق ذلك بضع ثوانٍ.'), findsOneWidget);
      expect(find.byKey(const ValueKey('meal-scan-line')), findsOneWidget);
      expect(tester.hasRunningAnimations, isFalse);
    });
  });

  group('MealResults', () {
    testWidgets('completed meal: summary, calories, foods, take, ask bar', (
      tester,
    ) async {
      await pumpHost(tester, MealResults(meal: meal()));

      expect(
        tester
            .widget<BidiNameText>(
              find.byKey(const ValueKey('meal-summary-name')),
            )
            .text,
        'Meal',
      );
      expect(
        tester
            .widget<AppStatusChip>(
              find.byKey(const ValueKey('meal-status-chip')),
            )
            .label,
        'Analysis complete',
      );
      final calories = tester.widget<Text>(
        find.byKey(const ValueKey('meal-calories-value')),
      );
      expect(
        calories.textSpan!.toPlainText(),
        bidiValueUnitText('≈ 520', 'kcal'),
      );
      expect(find.text('2 foods'), findsOneWidget);
      expect(find.text('Chicken'), findsOneWidget);
      expect(find.text('Rice'), findsOneWidget);
      expect(find.textContaining('%'), findsNothing);
      expect(find.textContaining('0.91'), findsNothing);
      expect(find.text('Actual backend summary'), findsOneWidget);
      expect(find.text("RepoCare's nutrition take"), findsOneWidget);
      expect(find.byKey(const ValueKey('meal-ask-bar')), findsOneWidget);
      expect(find.text('Ask about this meal'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('meal-saved-photo-note')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('meal-failed-card')), findsNothing);
      expect(find.byKey(const ValueKey('meal-disclaimer')), findsOneWidget);
    });

    testWidgets('Arabic calories read "≈ 520 سعرة"', (tester) async {
      await pumpHost(
        tester,
        MealResults(meal: meal(summary: 'وجبة متوازنة.')),
        locale: const Locale('ar'),
      );
      final calories = tester.widget<Text>(
        find.byKey(const ValueKey('meal-calories-value')),
      );
      expect(calories.textSpan!.toPlainText(), '≈ 520 سعرة');
      expect(find.text('السعرات المقدّرة'), findsOneWidget);
      expect(find.text('وجبة متوازنة.'), findsOneWidget);
      expect(find.text('نظرة RepoCare الغذائية'), findsOneWidget);
    });

    testWidgets('calories card hidden when the backend has none', (
      tester,
    ) async {
      await pumpHost(tester, MealResults(meal: meal(calories: null)));
      expect(find.byKey(const ValueKey('meal-calories-card')), findsNothing);
      expect(find.text("Couldn't estimate calories"), findsOneWidget);
    });

    testWidgets('food count uses ICU plurals (no "1 items")', (tester) async {
      await pumpHost(
        tester,
        MealResults(
          meal: meal(
            foods: [
              {'name': 'Rice'},
            ],
          ),
        ),
      );
      expect(find.text('1 food'), findsOneWidget);

      await pumpHost(
        tester,
        MealResults(
          meal: meal(
            foods: [
              {'name': 'أرز'},
              {'name': 'دجاج'},
              {'name': 'سلطة'},
            ],
          ),
        ),
        locale: const Locale('ar'),
      );
      expect(find.text('3 أطعمة'), findsOneWidget);

      await pumpHost(
        tester,
        MealResults(
          meal: meal(
            foods: [
              {'name': 'أرز'},
            ],
          ),
        ),
        locale: const Locale('ar'),
      );
      expect(find.text('طعام واحد'), findsOneWidget);
    });

    testWidgets('notes linked to reports explain the chip once', (
      tester,
    ) async {
      const arabicNote = 'تقرير \u20662026-06-20\u2069: قلل المشروبات المحلاة';
      await pumpHost(
        tester,
        MealResults(
          meal: meal(
            risk: 'ATTENTION',
            notes: [
              noteJson(text: arabicNote),
              noteJson(key: 'E', text: 'English backend note.'),
            ],
          ),
        ),
        locale: const Locale('ar'),
      );

      expect(find.text('مرتبطة بنتائج تقاريرك'), findsOneWidget);
      expect(find.byKey(const ValueKey('meal-linked-explain')), findsOneWidget);
      expect(find.byKey(const ValueKey('meal-linked-chip')), findsOneWidget);
      expect(find.text(arabicNote), findsOneWidget);
      expect(find.text('English backend note.'), findsNothing);
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('meal-note-text-E')))
            .data,
        'هذه الوجبة مرتبطة بنتيجة ${bidiIsolate('HBA1C')} في تقريرك.',
      );
      final meta = tester
          .widget<Text>(find.byKey(const ValueKey('meal-note-meta-K')))
          .data!;
      expect(meta, startsWith(bidiIsolate('HBA1C')));
      expect(meta, contains(' · \u2068'));
      expect(find.textContaining('Backend source'), findsNWidgets(2));
      expect(find.text('انتباه'), findsNothing);
      expect(tester.takeException(), isNull);
    });

    testWidgets('positive notes without ATTENTION have no chip explanation', (
      tester,
    ) async {
      await pumpHost(
        tester,
        MealResults(
          meal: meal(
            risk: 'NO_ATTENTION',
            notes: [noteJson(kind: 'POSITIVE', text: 'Backend positive.')],
          ),
        ),
      );
      expect(find.text('Backend positive.'), findsOneWidget);
      expect(find.byKey(const ValueKey('meal-linked-explain')), findsNothing);
      expect(find.byKey(const ValueKey('meal-linked-chip')), findsNothing);
    });

    testWidgets('nutrition take hidden when its language does not match', (
      tester,
    ) async {
      await pumpHost(
        tester,
        MealResults(meal: meal()),
        locale: const Locale('ar'),
      );
      expect(find.byKey(const ValueKey('meal-nutrition-take')), findsNothing);
      expect(find.text('Actual backend summary'), findsNothing);
    });

    testWidgets('failed analysis shows the failure card and Try again', (
      tester,
    ) async {
      var retries = 0;
      await pumpHost(
        tester,
        MealResults(
          meal: meal(
            status: 'FAILED',
            calories: null,
            foods: const [],
            summary: 'Stored English summary',
          ),
          onRetry: () => retries++,
        ),
        locale: const Locale('ar'),
      );
      expect(find.byKey(const ValueKey('meal-failed-card')), findsOneWidget);
      expect(find.text('فشل التحليل'), findsOneWidget);
      expect(
        tester
            .widget<AppStatusChip>(
              find.byKey(const ValueKey('meal-status-chip')),
            )
            .label,
        'لم يتم التعرف',
      );
      expect(find.byKey(const ValueKey('meal-calories-card')), findsNothing);
      expect(find.byKey(const ValueKey('meal-foods-section')), findsNothing);
      expect(find.byKey(const ValueKey('meal-ask-bar')), findsNothing);
      expect(find.text('Stored English summary'), findsNothing);
      await tester.tap(find.byKey(const ValueKey('meal-try-again')));
      expect(retries, 1);
    });

    testWidgets('a just-analyzed meal shows its photo, not the saved note', (
      tester,
    ) async {
      await pumpHost(
        tester,
        MealResults(
          meal: meal(name: 'Lunch'),
          photo: File('assets/images/meal_example.jpg'),
        ),
      );
      expect(find.byKey(const ValueKey('meal-saved-photo-note')), findsNothing);
      expect(find.text('Lunch'), findsOneWidget);
    });
  });

  group('MealFoodsSection', () {
    // Two lines in a half-width card (the test font draws square glyphs).
    const longSalad = 'Greek salad bowl';
    final foods = [
      {'name': 'Grilled chicken', 'category': 'POULTRY'},
      {'name': 'White rice', 'category': 'WHITE_RICE_REFINED_GRAINS'},
      {'name': longSalad, 'category': 'VEGETABLES'},
      {'name': 'Roast turkey', 'category': 'POULTRY'},
      {'name': 'Mystery dish', 'category': 'FUTURE_VALUE'},
    ];
    List<DetectedFood> detected() =>
        foods.map(DetectedFood.fromJson).toList(growable: false);

    BoxDecoration card(WidgetTester tester, int i) =>
        tester
                .widget<Container>(find.byKey(ValueKey('meal-food-$i')))
                .decoration!
            as BoxDecoration;

    testWidgets('summary pills: one per distinct known category, in order', (
      tester,
    ) async {
      await pumpHost(tester, MealFoodsSection(foods: detected()));
      expect(find.text('Detected foods'), findsOneWidget);
      expect(find.text('5 foods'), findsOneWidget);

      final pills = tester
          .widgetList<MealFoodCategoryPill>(
            find.descendant(
              of: find.byKey(const ValueKey('meal-food-categories')),
              matching: find.byType(MealFoodCategoryPill),
            ),
          )
          .toList();
      expect(pills.map((p) => p.label), [
        'Poultry',
        'White rice and refined grains',
        'Vegetables',
      ]);
      expect(pills.every((p) => p.showDot), isTrue);
      expect(pills.first.palette.tint, AppColors.foodMeatTint);
      expect(pills[2].palette.foreground, AppColors.foodVegetable);
      expect(
        find.byKey(const ValueKey('meal-food-pill-FUTURE_VALUE')),
        findsNothing,
      );
      expect(find.text('Food identification is approximate.'), findsOneWidget);
    });

    testWidgets('two-column grid of cards in the category palette', (
      tester,
    ) async {
      await pumpHost(tester, MealFoodsSection(foods: detected()));

      Offset topLeft(int i) =>
          tester.getTopLeft(find.byKey(ValueKey('meal-food-$i')));
      expect(topLeft(0).dy, topLeft(1).dy);
      expect(topLeft(1).dx, greaterThan(topLeft(0).dx));
      expect(topLeft(2).dy, greaterThan(topLeft(0).dy));
      expect(topLeft(2).dx, topLeft(0).dx);
      expect(topLeft(4).dx, topLeft(0).dx);
      // Cards of one row share the taller one's height.
      expect(
        tester.getSize(find.byKey(const ValueKey('meal-food-2'))).height,
        tester.getSize(find.byKey(const ValueKey('meal-food-3'))).height,
      );

      final chicken = card(tester, 0);
      final gradient = chicken.gradient! as LinearGradient;
      expect(gradient.colors, [AppColors.foodMeatTint, AppColors.surface]);
      expect(gradient.stops, [0, MealFoodCard.gradientWhiteStop]);
      expect(gradient.begin, MealFoodCard.gradientBegin);
      expect(chicken.border, Border.all(color: AppColors.foodMeatBorder));
      expect(chicken.borderRadius, BorderRadius.circular(AppRadius.tileCard));
      expect(chicken.boxShadow, isNotEmpty);

      final icon = tester.widget<AppIconTile>(
        find.byKey(const ValueKey('meal-food-icon-0')),
      );
      expect(icon.icon, Icons.kebab_dining_rounded);
      expect(icon.color, AppColors.foodMeat);
      expect(icon.tint, AppColors.surface);
      expect(icon.size, 34);

      final chip = tester.widget<MealFoodCategoryPill>(
        find.byKey(const ValueKey('meal-food-category-0')),
      );
      expect(chip.label, 'Poultry');
      expect(chip.palette.border, AppColors.foodMeatBorder);
      expect(chip.showDot, isFalse);
      expect(
        tester
            .widget<AppIconTile>(find.byKey(const ValueKey('meal-food-icon-1')))
            .icon,
        Icons.rice_bowl_rounded,
      );
      expect(
        card(tester, 2).border,
        Border.all(color: AppColors.foodVegetableBorder),
      );
    });

    testWidgets('long names wrap to two lines instead of being cut', (
      tester,
    ) async {
      await pumpHost(tester, MealFoodsSection(foods: detected()));
      final name = find.byKey(const ValueKey('meal-food-name-2'));
      expect(find.text(longSalad), findsOneWidget);
      final paragraph = tester.renderObject<RenderParagraph>(
        find.descendant(of: name, matching: find.byType(RichText)),
      );
      expect(paragraph.didExceedMaxLines, isFalse);
      expect(
        paragraph.size.height,
        greaterThan(paragraph.text.style!.fontSize! * 1.5),
      );
      // A short name stays on one line, whole.
      final short = tester.renderObject<RenderParagraph>(
        find.descendant(
          of: find.byKey(const ValueKey('meal-food-name-0')),
          matching: find.byType(RichText),
        ),
      );
      expect(short.didExceedMaxLines, isFalse);
    });

    testWidgets('unknown category: neutral card without a chip', (
      tester,
    ) async {
      await pumpHost(tester, MealFoodsSection(foods: detected()));
      final mystery = card(tester, 4);
      expect(
        (mystery.gradient! as LinearGradient).colors.first,
        AppColors.neutralTint,
      );
      expect(mystery.border, Border.all(color: AppColors.border));
      expect(find.byKey(const ValueKey('meal-food-category-4')), findsNothing);
      expect(find.text('Mystery dish'), findsOneWidget);
      expect(
        tester
            .widget<AppIconTile>(find.byKey(const ValueKey('meal-food-icon-4')))
            .icon,
        Icons.restaurant_rounded,
      );
    });

    testWidgets('Arabic: English names fall back to the category; RTL grid', (
      tester,
    ) async {
      await pumpHost(
        tester,
        MealFoodsSection(
          foods: [
            ...detected(),
            const DetectedFood(
              name: 'أرز بسمتي',
              category: 'WHITE_RICE_REFINED_GRAINS',
            ),
          ],
        ),
        locale: const Locale('ar'),
      );
      expect(find.text('الأطعمة المكتشفة'), findsOneWidget);
      expect(find.text('6 أطعمة'), findsOneWidget);
      // English name in Arabic: the category stands in, and no chip repeats it.
      expect(find.text('Grilled chicken'), findsNothing);
      expect(find.byKey(const ValueKey('meal-food-category-0')), findsNothing);
      expect(
        tester
            .widget<BidiNameText>(
              find.byKey(const ValueKey('meal-food-name-0')),
            )
            .text,
        'دواجن',
      );
      // An Arabic name keeps its chip.
      expect(find.text('أرز بسمتي'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('meal-food-category-5')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('meal-food-pill-POULTRY')),
        findsOneWidget,
      );
      // First card at the start (right) edge.
      expect(
        tester.getTopLeft(find.byKey(const ValueKey('meal-food-0'))).dx,
        greaterThan(
          tester.getTopLeft(find.byKey(const ValueKey('meal-food-1'))).dx,
        ),
      );
      expect(tester.takeException(), isNull);
    });

    testWidgets('narrow screen renders without overflow', (tester) async {
      await pumpHost(tester, MealFoodsSection(foods: detected()));
      tester.view.physicalSize = const Size(320, 2400);
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
    });

    testWidgets('inline result uses the same grid', (tester) async {
      await pumpHost(
        tester,
        MealResults(meal: meal(foods: foods.sublist(0, 2))),
        locale: const Locale('ar'),
      );
      expect(find.byKey(const ValueKey('meal-food-grid')), findsOneWidget);
      expect(find.byType(MealFoodCard), findsNWidgets(2));
      expect(
        mealFoodCategoryStyle(
          'POULTRY',
          AppLocalizations.of(tester.element(find.byType(MealFoodCard).first)),
        ).label,
        'دواجن',
      );
    });
  });

  group('RecentMealRow', () {
    final now = DateTime(2026, 11, 25, 18);

    testWidgets('calories run and the linked chip in plain words', (
      tester,
    ) async {
      await pumpHost(
        tester,
        Material(
          child: RecentMealRow(
            meal: meal(name: 'Lunch', calories: 420, risk: 'ATTENTION'),
            now: now,
          ),
        ),
      );
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('recent-meal-calories-meal-1')),
            )
            .data,
        bidiValueUnitText('≈ 420', 'kcal'),
      );
      final chip = tester.widget<AppStatusChip>(
        find.byKey(const ValueKey('recent-meal-linked-meal-1')),
      );
      expect(chip.label, 'Linked to your reports');
      expect(chip.tone, AppStatusTone.low);
      expect(find.text('Attention'), findsNothing);
    });

    testWidgets('Arabic row: unnamed fallback, calories and chip', (
      tester,
    ) async {
      await pumpHost(
        tester,
        Material(
          child: RecentMealRow(
            meal: meal(calories: 420, risk: 'ATTENTION'),
            now: now,
          ),
        ),
        locale: const Locale('ar'),
      );
      expect(find.text('وجبة'), findsOneWidget);
      expect(find.text('≈ 420 سعرة'), findsOneWidget);
      expect(find.text('مرتبطة بتقاريرك'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });

    testWidgets('failed analysis shows a neutral "Not recognized" chip', (
      tester,
    ) async {
      await pumpHost(
        tester,
        Material(
          child: RecentMealRow(
            meal: meal(status: 'FAILED', calories: null, risk: 'ATTENTION'),
            now: now,
          ),
        ),
      );
      final chip = tester.widget<AppStatusChip>(
        find.byKey(const ValueKey('recent-meal-failed-meal-1')),
      );
      expect(chip.label, 'Not recognized');
      expect(chip.resolvedTone, AppStatusTone.neutral);
      expect(
        find.byKey(const ValueKey('recent-meal-linked-meal-1')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('recent-meal-calories-meal-1')),
        findsNothing,
      );
    });
  });
}
