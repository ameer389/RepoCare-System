import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/presentation/widgets/meal_widgets.dart';
import 'package:mobile/l10n/app_localizations.dart';

final sample = MealAnalysis.fromJson({
  'mealId': 'meal-1',
  'mealName': null,
  'status': 'COMPLETED',
  'detectedFoods': [
    {'name': 'Chicken', 'confidence': null},
    {'name': 'Rice', 'confidence': null},
  ],
  'estimatedCalories': 520,
  'nutritionSummary': 'Actual backend summary',
  'riskLevel': 'UNKNOWN',
  'createdAt': '2026-11-25T12:15:00Z',
  'updatedAt': '2026-11-25T12:15:00Z',
});

Widget host(Widget child, {Locale locale = const Locale('en')}) => MaterialApp(
  locale: locale,
  localizationsDelegates: AppLocalizations.localizationsDelegates,
  supportedLocales: AppLocalizations.supportedLocales,
  home: Scaffold(body: SingleChildScrollView(child: child)),
);

void main() {
  testWidgets('example photo gives camera guidance', (tester) async {
    await tester.pumpWidget(host(const MealPhoto(example: true)));
    expect(find.text('EXAMPLE'), findsOneWidget);
    expect(find.textContaining('Photograph your meal'), findsOneWidget);
  });

  testWidgets('results show backend fields and no unsupported metrics', (
    tester,
  ) async {
    await tester.pumpWidget(host(MealResults(meal: sample)));
    expect(find.text('Actual backend summary'), findsOneWidget);
    expect(find.text('Chicken'), findsOneWidget);
    expect(find.text('Rice'), findsOneWidget);
    expect(find.textContaining('520'), findsOneWidget);
    expect(find.textContaining('Protein grams'), findsNothing);
    expect(find.textContaining('HIGH'), findsNothing);
    expect(find.textContaining('Photos aren’t shown'), findsOneWidget);
  });

  testWidgets('categories, notes and attention use backend text', (
    tester,
  ) async {
    const arabicNote = 'تقرير \u20662026-06-20\u2069: نص تجريبي طويل';
    final meal = MealAnalysis.fromJson({
      ...sampleJson(),
      'detectedFoods': [
        {'name': 'Grilled chicken', 'category': 'POULTRY', 'confidence': null},
        {
          'name': 'Unknown food',
          'category': 'FUTURE_VALUE',
          'confidence': null,
        },
      ],
      'mealNotes': [
        {
          'key': 'K',
          'kind': 'LIMIT',
          'text': arabicNote,
          'biomarker': 'HBA1C',
          'reportDate': '2026-06-20',
          'source': 'Backend source',
        },
        {
          'key': 'P',
          'kind': 'POSITIVE',
          'text': 'Positive backend note',
          'biomarker': 'HBA1C',
          'reportDate': '2026-06-20',
          'source': 'Positive source',
        },
      ],
      'riskLevel': 'ATTENTION',
    });
    await tester.pumpWidget(
      host(MealResults(meal: meal), locale: const Locale('ar')),
    );
    expect(find.text(arabicNote), findsOneWidget);
    expect(find.text('Backend source', findRichText: true), findsNothing);
    expect(find.textContaining('Backend source'), findsOneWidget);
    expect(find.text('Positive backend note'), findsOneWidget);
    expect(find.text('دواجن'), findsOneWidget);
    expect(find.text('أخرى'), findsOneWidget);
    expect(find.text('انتباه'), findsOneWidget);
    expect(find.textContaining('%'), findsNothing);
  });

  testWidgets('positive notes show without attention badge', (tester) async {
    final meal = MealAnalysis.fromJson({
      ...sampleJson(),
      'riskLevel': 'NO_ATTENTION',
      'mealNotes': [
        {
          'key': 'P',
          'kind': 'POSITIVE',
          'text': 'Backend positive',
          'biomarker': 'HBA1C',
          'reportDate': '2026-06-20',
          'source': 'Backend source',
        },
      ],
    });
    await tester.pumpWidget(host(MealResults(meal: meal)));
    expect(find.text('Backend positive'), findsOneWidget);
    expect(find.text('Attention'), findsNothing);
  });

  testWidgets('failed result hides calories and supports Arabic', (
    tester,
  ) async {
    final failed = MealAnalysis.fromJson({
      'mealId': 'meal-2',
      'mealName': null,
      'status': 'FAILED',
      'detectedFoods': [],
      'estimatedCalories': null,
      'nutritionSummary': 'Stored English summary',
      'riskLevel': 'UNKNOWN',
      'createdAt': '2026-11-25T12:15:00Z',
      'updatedAt': '2026-11-25T12:15:00Z',
    });
    await tester.pumpWidget(
      host(MealResults(meal: failed), locale: const Locale('ar')),
    );
    expect(find.text('فشل التحليل'), findsWidgets);
    expect(find.text('Stored English summary'), findsOneWidget);
    expect(find.text('السعرات الحرارية المقدرة'), findsNothing);
    expect(
      tester
          .widget<Directionality>(find.byType(Directionality).first)
          .textDirection,
      TextDirection.rtl,
    );
  });
}

Map<String, dynamic> sampleJson() => {
  'mealId': sample.mealId,
  'mealName': sample.mealName,
  'status': sample.status,
  'detectedFoods': [
    {'name': 'Chicken', 'confidence': null},
  ],
  'estimatedCalories': sample.estimatedCalories,
  'nutritionSummary': sample.nutritionSummary,
  'riskLevel': sample.riskLevel,
  'createdAt': '2026-11-25T12:15:00Z',
  'updatedAt': '2026-11-25T12:15:00Z',
};
