import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/devices/data/models/glucose_meal_models.dart';
import 'package:mobile/features/devices/presentation/pages/log_meal_page.dart';
import 'package:mobile/features/devices/presentation/pages/meal_detail_page.dart';
import 'package:mobile/features/devices/presentation/pages/my_meals_page.dart';
import 'package:mobile/features/devices/presentation/providers/glucose_meal_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';
import 'package:mobile/features/devices/presentation/widgets/glucose_meals_section.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../glucose_meal_fakes.dart';

// Synthetic meals and values only.
final _now = DateTime.utc(2026, 3, 10, 12, 30);

Map<String, dynamic> _suggestion({String token = 'token-1', Object? link}) => {
  'token': token,
  'provider': 'NIGHTSCOUT',
  'eventAt': '2026-03-10T12:10:00Z',
  'carbsGrams': 60.0,
  'linkCandidate': link,
};

Widget _app(
  FakeGlucoseMealsRepository repository,
  Widget child, {
  Locale? locale,
}) {
  var ids = 0;
  return ProviderScope(
    overrides: [
      glucoseMealsRepositoryProvider.overrideWithValue(repository),
      nightscoutUserIdProvider.overrideWithValue('user-a'),
      nightscoutClockProvider.overrideWithValue(() => _now),
      mealRequestIdProvider.overrideWithValue(() => 'request-${++ids}-fixed'),
    ],
    child: MaterialApp.router(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      routerConfig: GoRouter(
        routes: [
          GoRoute(path: '/', builder: (_, _) => child),
          GoRoute(
            path: AppRoutes.devicesGlucoseMealDetailPath,
            builder: (_, state) => Scaffold(
              body: Text(
                'detail:${state.pathParameters['logId']}',
                key: const ValueKey('test-detail-route'),
              ),
            ),
          ),
          GoRoute(
            path: AppRoutes.devicesGlucoseMealsLog,
            builder: (_, _) => const Scaffold(body: Text('log route')),
          ),
          GoRoute(
            path: AppRoutes.devicesGlucoseMeals,
            builder: (_, _) => const Scaffold(body: Text('meals route')),
          ),
        ],
      ),
    ),
  );
}

Future<void> _pump(
  WidgetTester tester,
  FakeGlucoseMealsRepository repository,
  Widget child, {
  Locale? locale,
  Size size = const Size(430, 2400),
}) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  await tester.pumpWidget(_app(repository, child, locale: locale));
  await tester.pumpAndSettle();
}

Widget _section() =>
    const Scaffold(body: SingleChildScrollView(child: GlucoseMealsSection()));

void main() {
  group('Glucose Insights entry', () {
    testWidgets('is hidden when the backend has no meal feature', (
      tester,
    ) async {
      await _pump(
        tester,
        FakeGlucoseMealsRepository(
          promptsError: const MealException(MealErrorKind.notAvailable),
        ),
        _section(),
      );
      expect(find.byKey(const ValueKey('glucose-meals')), findsNothing);
    });

    testWidgets('offers Log meal and My meals without any suggestion', (
      tester,
    ) async {
      await _pump(tester, FakeGlucoseMealsRepository(), _section());
      expect(find.byKey(const ValueKey('meals-log')), findsOneWidget);
      expect(find.byKey(const ValueKey('meals-my-meals')), findsOneWidget);
      expect(find.byKey(const ValueKey('meals-suggestion')), findsNothing);
      expect(find.byKey(const ValueKey('meals-question')), findsNothing);
    });

    testWidgets('a recorded carbohydrate suggestion can be declined or '
        'skipped and then disappears', (tester) async {
      final repository = FakeGlucoseMealsRepository(
        promptsJson: {
          'promptsEnabled': true,
          'suggestions': [_suggestion(), _suggestion(token: 'token-2')],
        },
      );
      await _pump(tester, repository, _section());

      expect(
        find.text(
          '60 g carbohydrates recorded 20 minutes ago. What did you eat?',
        ),
        findsOneWidget,
      );
      expect(find.textContaining('not verified nutrition'), findsOneWidget);
      expect(find.text('1 more recent entry'), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('meals-suggestion-not-meal')));
      await tester.pumpAndSettle();
      expect(repository.calls, contains('decide:token-1:NOT_A_MEAL'));
      expect(find.text('1 more recent entry'), findsNothing);

      await tester.tap(find.byKey(const ValueKey('meals-suggestion-skip')));
      await tester.pumpAndSettle();
      expect(repository.calls, contains('decide:token-2:SKIPPED'));
      expect(find.byKey(const ValueKey('meals-suggestion')), findsNothing);
    });

    testWidgets('a unique nearby manual log is offered for linking', (
      tester,
    ) async {
      final repository = FakeGlucoseMealsRepository(
        promptsJson: {
          'promptsEnabled': true,
          'suggestions': [
            _suggestion(
              link: {
                'logId': 'manual-0001-log',
                'mealId': 'meal-1-0000',
                'mealName': 'Synthetic burger',
                'eatenAt': '2026-03-10T12:00:00Z',
              },
            ),
          ],
        },
      );
      await _pump(tester, repository, _section());
      expect(find.textContaining('Synthetic burger'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('meals-suggestion-link')));
      await tester.pumpAndSettle();
      expect(repository.calls, contains('link:token-1:manual-0001-log'));
    });

    testWidgets('the retrospective question can be skipped once', (
      tester,
    ) async {
      final repository = FakeGlucoseMealsRepository(
        promptsJson: {
          'promptsEnabled': true,
          'suggestions': const [],
          'question': {
            'logId': 'log-0001-synthetic',
            'mealName': 'Synthetic shawarma',
            'kind': 'HIGH',
            'from': '2026-03-10T13:00:00Z',
            'to': '2026-03-10T15:00:00Z',
          },
        },
      );
      await _pump(tester, repository, _section());
      expect(
        find.textContaining(
          'We observed higher glucose after Synthetic shawarma',
        ),
        findsOneWidget,
      );
      expect(find.textContaining('Did you eat anything else'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('meals-question-skip')));
      await tester.pumpAndSettle();
      expect(repository.calls, contains('skip:log-0001-synthetic'));
      expect(find.byKey(const ValueKey('meals-question')), findsNothing);
    });

    testWidgets('a low question uses neutral wording', (tester) async {
      await _pump(
        tester,
        FakeGlucoseMealsRepository(
          promptsJson: {
            'promptsEnabled': true,
            'suggestions': const [],
            'question': {
              'logId': 'log-0001-synthetic',
              'mealName': 'Synthetic salad',
              'kind': 'LOW',
              'from': '2026-03-10T13:00:00Z',
              'to': '2026-03-10T13:30:00Z',
            },
          },
        ),
        _section(),
      );
      expect(
        find.textContaining('other food, activity, insulin or anything else'),
        findsOneWidget,
      );
    });
  });

  group('Log meal', () {
    testWidgets('a manual meal without carbohydrates is created and a retry '
        'reuses the same request id', (tester) async {
      final repository = FakeGlucoseMealsRepository()
        ..createLogErrors = [const MealException(MealErrorKind.network)];
      await _pump(tester, repository, const LogMealPage());

      await tester.enterText(
        find.byKey(const ValueKey('log-meal-search')),
        'Synthetic soup',
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('log-meal-create')));
      await tester.pumpAndSettle();
      expect(repository.calls, contains('create-meal:Synthetic soup'));
      expect(find.byKey(const ValueKey('log-meal-selected')), findsOneWidget);
      expect(find.textContaining('never counted as zero'), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('log-meal-save')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('log-meal-error')), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('log-meal-save')));
      await tester.pump();
      expect(repository.createdLogs, hasLength(2));
      expect(repository.createdLogs[0]['carbsGrams'], isNull);
      expect(
        repository.createdLogs[0]['requestId'],
        repository.createdLogs[1]['requestId'],
      );
      expect(repository.createdLogs[0]['suggestionToken'], isNull);
      expect(repository.createdLogs[0]['eatenAt'], _now);
    });

    testWidgets('confirming a suggestion prefills the recorded amount and time '
        'and labels an edited amount', (tester) async {
      final repository = FakeGlucoseMealsRepository(
        meals: const [
          MealItem(
            mealId: 'meal-1-0000',
            name: 'Synthetic shawarma',
            archived: false,
          ),
        ],
      );
      final suggestion = MealSuggestion.fromJson(_suggestion())!;
      await _pump(tester, repository, LogMealPage(suggestion: suggestion));

      expect(find.byKey(const ValueKey('log-meal-recorded')), findsOneWidget);
      expect(find.text('From the recorded entry'), findsOneWidget);
      await tester.tap(
        find.byKey(const ValueKey('log-meal-choose-meal-1-0000')),
      );
      await tester.pumpAndSettle();
      await tester.enterText(
        find.byKey(const ValueKey('log-meal-carbs')),
        '75',
      );
      await tester.pumpAndSettle();
      expect(find.textContaining('Entered by you'), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('log-meal-save')));
      await tester.pumpAndSettle();
      expect(find.text('detail:request-1-fixed'), findsOneWidget);
      expect(repository.createdLogs.single['suggestionToken'], 'token-1');
      expect(repository.createdLogs.single['carbsGrams'], 75.0);
      expect(
        repository.createdLogs.single['eatenAt'],
        DateTime.utc(2026, 3, 10, 12, 10),
      );
    });
  });

  group('Meal detail', () {
    testWidgets('shows the observed values, overlap labels, the usable peak '
        'and a factual insight without dose advice', (tester) async {
      final repository = FakeGlucoseMealsRepository(
        responseJson: syntheticResponseJson(
          insulin: [
            {
              'provider': 'NIGHTSCOUT',
              'sourceId': 'site-1',
              'mealLinkedBoluses': 1,
              'mealLinkedUnits': 5.0,
              'otherBoluses': 2,
              'otherUnits': 0.8,
            },
          ],
        ),
      );
      await _pump(
        tester,
        repository,
        const MealDetailPage(logId: 'log-0001-synthetic'),
      );

      expect(
        find.text('You recorded Synthetic shawarma with 60 g carbohydrates.'),
        findsOneWidget,
      );
      expect(
        find.textContaining(
          'to an observed peak of 210 mg/dL in the 120 minutes '
          'before the next recorded intake',
        ),
        findsOneWidget,
      );
      expect(
        find.textContaining('Shown, not compared: after another intake'),
        findsNWidgets(3),
      );
      expect(find.textContaining('Comparable'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('meal-detail-usable-peak')),
        findsOneWidget,
      );
      expect(
        find.textContaining('includes time after another intake'),
        findsOneWidget,
      );
      expect(find.textContaining('this is not a total dose'), findsOneWidget);
      expect(find.text('60 g carbohydrates (recorded)'), findsOneWidget);
      expect(find.byKey(const ValueKey('meal-curve')), findsOneWidget);
      // Comparison and recurrence.
      expect(
        find.textContaining(
          'A sustained high was observed in 4 of 5 comparable',
        ),
        findsOneWidget,
      );
      // Numerator, denominator, horizon and the occasions left out.
      expect(
        find.textContaining('each observed for 4 hours after the meal'),
        findsOneWidget,
      );
      expect(
        find.textContaining('2 other occasions were not counted'),
        findsOneWidget,
      );
      // Delivered insulin evidence as recorded, without any judgement.
      expect(
        find.text(
          'A delivered meal bolus of 5.0 U was recorded by Nightscout.',
        ),
        findsOneWidget,
      );
      expect(
        find.textContaining('+1 h: average 182 mg/dL from 5'),
        findsOneWidget,
      );
      // Nothing about doses, ratios or what to change.
      for (final banned in [
        'increase',
        'decrease',
        'ratio',
        'too low',
        'should',
      ]) {
        expect(find.textContaining(banned), findsNothing, reason: banned);
      }
    });

    testWidgets('a partial window shows pending milestones and imported data '
        'is never live', (tester) async {
      await _pump(
        tester,
        FakeGlucoseMealsRepository(
          responseJson: syntheticResponseJson(
            measurement: 'PARTIAL',
            provider: 'CARELINK_CSV',
            pending: true,
            withNextIntake: false,
            context: 'NO_KNOWN_OVERLAP',
          ),
          comparisonJson: syntheticComparisonJson(
            status: 'INSUFFICIENT',
            recurrence: 'INSUFFICIENT_EVIDENCE',
          ),
        ),
        const MealDetailPage(logId: 'log-0001-synthetic'),
      );
      expect(find.byKey(const ValueKey('meal-detail-PARTIAL')), findsOneWidget);
      expect(find.text('Pending'), findsNWidgets(3));
      expect(find.textContaining('imported history, not live'), findsOneWidget);
      expect(
        find.textContaining(
          'No other intake is recorded, but this has not been confirmed',
        ),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('meal-comparison-insufficient')),
        findsOneWidget,
      );
      expect(
        find.textContaining('Not enough comparable occasions yet to look'),
        findsOneWidget,
      );
    });

    testWidgets('an occasion older than the comparison history is not '
        'compared, and its own response stays visible', (tester) async {
      for (final locale in [const Locale('en'), const Locale('ar')]) {
        await _pump(
          tester,
          FakeGlucoseMealsRepository(
            responseJson: syntheticResponseJson(),
            comparisonJson: {
              ...syntheticComparisonJson(
                status: 'REFERENCE_OUTSIDE_HORIZON',
                recurrence: 'INSUFFICIENT_EVIDENCE',
              ),
              'groupSize': 0,
              'analyzed': 0,
            },
          ),
          const MealDetailPage(logId: 'log-0001-synthetic'),
          locale: locale,
        );
        expect(
          find.byKey(const ValueKey('meal-comparison-outside-horizon')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('meal-comparison-insufficient')),
          findsNothing,
        );
        expect(
          find.byKey(const ValueKey('meal-comparison-hour-1')),
          findsNothing,
        );
        expect(
          find.byKey(const ValueKey('meal-recurrence-high')),
          findsNothing,
        );
        expect(
          find.byKey(const ValueKey('meal-detail-AVAILABLE')),
          findsOneWidget,
        );
        expect(tester.takeException(), isNull);
      }
      expect(find.textContaining('180'), findsWidgets);
    });

    testWidgets('a user who reported no additional food is told other factors '
        'may still have contributed', (tester) async {
      await _pump(
        tester,
        FakeGlucoseMealsRepository(
          responseJson: syntheticResponseJson(
            context: 'NO_KNOWN_OVERLAP',
            noFood: true,
            withNextIntake: false,
            sourceEvidence: 'INVALIDATED',
          ),
        ),
        const MealDetailPage(logId: 'log-0001-synthetic'),
      );
      expect(
        find.textContaining('Other factors may still have contributed'),
        findsWidgets,
      );
      expect(
        find.byKey(const ValueKey('meal-detail-evidence-changed')),
        findsOneWidget,
      );
    });

    testWidgets('context can be added voluntarily', (tester) async {
      final repository = FakeGlucoseMealsRepository(
        responseJson: syntheticResponseJson(context: 'NO_KNOWN_OVERLAP'),
      );
      await _pump(
        tester,
        repository,
        const MealDetailPage(logId: 'log-0001-synthetic'),
      );
      await tester.ensureVisible(
        find.byKey(const ValueKey('meal-detail-add-context')),
      );
      await tester.tap(find.byKey(const ValueKey('meal-detail-add-context')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('meals-answer-OTHER_FACTOR')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('meals-factor-ACTIVITY')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('meals-context-save')));
      await tester.pumpAndSettle();
      expect(
        repository.calls,
        contains(
          'context:log-0001-synthetic:OTHER_FACTOR:false:ACTIVITY:false',
        ),
      );
    });

    testWidgets('a failure is shown and can be retried', (tester) async {
      final repository = FakeGlucoseMealsRepository()
        ..responseError = const MealException(MealErrorKind.network);
      await _pump(
        tester,
        repository,
        const MealDetailPage(logId: 'log-0001-synthetic'),
      );
      expect(find.byKey(const ValueKey('meal-detail-failed')), findsOneWidget);
      repository.responseError = null;
      await tester.tap(find.text('Try again'));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('meal-detail')), findsOneWidget);
    });
  });

  group('My meals', () {
    testWidgets('lists logs and turns prompts off', (tester) async {
      final repository = FakeGlucoseMealsRepository(
        logs: [
          MealLogItem(
            logId: 'log-0001-synthetic',
            mealId: 'meal-1-0000',
            mealName: 'Synthetic shawarma',
            eatenAt: DateTime.utc(2026, 3, 10, 12),
            carbsGrams: 60,
          ),
          MealLogItem(
            logId: 'log-0002-synthetic',
            mealId: 'meal-2-0000',
            mealName: 'Synthetic soup',
            eatenAt: DateTime.utc(2026, 3, 9, 19),
          ),
        ],
      );
      await _pump(tester, repository, const MyMealsPage());
      expect(find.text('Synthetic shawarma'), findsOneWidget);
      expect(find.textContaining('Carbohydrates not recorded'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('my-meals-prompts')));
      await tester.pumpAndSettle();
      expect(repository.calls, contains('prompts-enabled:false'));
    });
  });

  testWidgets('Arabic right-to-left on a narrow screen renders without '
      'overflow', (tester) async {
    final repository = FakeGlucoseMealsRepository(
      promptsJson: {
        'promptsEnabled': true,
        'suggestions': [_suggestion()],
      },
      responseJson: syntheticResponseJson(),
    );
    await _pump(
      tester,
      repository,
      _section(),
      locale: const Locale('ar'),
      size: const Size(320, 2400),
    );
    expect(find.text('الوجبات'), findsOneWidget);
    expect(tester.takeException(), isNull);

    await _pump(
      tester,
      repository,
      const MealDetailPage(logId: 'log-0001-synthetic'),
      locale: const Locale('ar'),
      size: const Size(320, 4000),
    );
    expect(find.textContaining('شاورما'), findsNothing);
    expect(find.byKey(const ValueKey('meal-detail')), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
