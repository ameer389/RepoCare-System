import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_quick_actions.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/presentation/providers/meal_providers.dart';

import 'dashboard_test_support.dart';

void main() {
  Future<NavLog> pump(
    WidgetTester tester, {
    List<MealAnalysis>? meals,
    bool failMeals = false,
    Locale locale = const Locale('en'),
  }) {
    return pumpDashboardSection(
      tester,
      const DashboardQuickActions(),
      locale: locale,
      mealUserId: meals != null || failMeals ? 'user-1' : null,
      overrides: [
        if (meals != null || failMeals)
          mealRepositoryProvider.overrideWithValue(
            FakeMealRepository(meals ?? const [], fail: failMeals),
          ),
      ],
    );
  }

  testWidgets('upload action opens the upload route', (tester) async {
    final log = await pump(tester);
    expect(find.text('Upload a report'), findsOneWidget);
    expect(find.text('PDF or photo'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('dashboard-quick-upload')));
    await tester.pumpAndSettle();
    expect(log.last, AppRoutes.reportsUpload);
  });

  testWidgets('meal action opens the meals route', (tester) async {
    final log = await pump(tester);
    await tester.tap(find.byKey(const ValueKey('dashboard-quick-meal')));
    await tester.pumpAndSettle();
    expect(log.last, AppRoutes.meals);
  });

  testWidgets('both actions have the same size', (tester) async {
    await pump(
      tester,
      meals: [meal('m1', DateTime(2026, 11, 20), calories: 420)],
    );
    final upload = tester.getSize(
      find.byKey(const ValueKey('dashboard-quick-upload')),
    );
    final mealCard = tester.getSize(
      find.byKey(const ValueKey('dashboard-quick-meal')),
    );
    expect(upload, mealCard);
  });

  testWidgets('meal subtitle without a last meal', (tester) async {
    await pump(tester);
    expect(find.text('Analyze a meal photo'), findsOneWidget);

    await pump(tester, failMeals: true);
    expect(find.text('Analyze a meal photo'), findsOneWidget);

    // Latest meal has no estimate → generic subtitle.
    await pump(
      tester,
      meals: [
        meal('old', DateTime(2026, 11, 1), calories: 300),
        meal('new', DateTime(2026, 11, 20)),
      ],
    );
    expect(find.text('Analyze a meal photo'), findsOneWidget);
  });

  testWidgets('meal subtitle shows the latest meal calories (en / ar)', (
    tester,
  ) async {
    final meals = [
      meal('old', DateTime(2026, 11, 1), calories: 300),
      meal('new', DateTime(2026, 11, 20), calories: 420),
    ];
    await pump(tester, meals: meals);
    expect(find.text('Last meal ≈ ${bidiIsolate('420')} kcal'), findsOneWidget);

    await pump(tester, meals: meals, locale: const Locale('ar'));
    expect(find.text('آخر وجبة ≈ ${bidiIsolate('420')} سعرة'), findsOneWidget);
    expect(find.text('صوّر وجبتك'), findsOneWidget);
    expect(find.text('ارفع تقريرًا'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
