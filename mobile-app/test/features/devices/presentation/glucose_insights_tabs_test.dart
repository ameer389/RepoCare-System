import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'dart:ui' show Tristate;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/devices/data/glucose_data_exception.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/models/glucose_comparison_models.dart';
import 'package:mobile/features/devices/data/models/glucose_meal_models.dart';
import 'package:mobile/features/devices/data/nightscout_exception.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/presentation/pages/glucose_comparison_page.dart';
import 'package:mobile/features/devices/presentation/pages/glucose_data_sources_page.dart';
import 'package:mobile/features/devices/presentation/pages/glucose_insights_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/glucose_data_providers.dart';
import 'package:mobile/features/devices/presentation/providers/glucose_meal_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';
import 'package:mobile/features/devices/presentation/widgets/glucose_chart.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../glucose_data_fakes.dart';
import '../glucose_meal_fakes.dart';
import '../nightscout_fakes.dart';

// The three views of Glucose Insights, Data Sources and the period
// comparison. Every value, date and identifier here is synthetic.
final _now = DateTime.utc(2026, 12, 1, 9, 56);

DateTime _today() {
  final local = _now.toLocal();
  return DateTime(local.year, local.month, local.day);
}

String _iso(DateTime d) =>
    '${d.year.toString().padLeft(4, '0')}-${d.month.toString().padLeft(2, '0')}-${d.day.toString().padLeft(2, '0')}';

Map<String, dynamic> _nightscoutSource() => {
  'provider': 'NIGHTSCOUT',
  'sourceId': 'site-1',
  'kind': 'SYNC',
  'readings': {
    'coverageFrom': '2026-11-01T00:00:00Z',
    'coverageTo': '2026-12-01T09:50:00Z',
    'lastSuccessAt': '2026-12-01T09:55:00Z',
  },
};

FakeGlucoseDataRepository _csvOnly({
  Map<String, dynamic>? Function(GlucoseComparisonRequest)? comparison,
  Map<String, dynamic>? Function(int, String)? analytics,
  List<Map<String, dynamic>>? sources,
}) {
  final dataTo = DateTime.utc(2026, 11, 29, 20, 55);
  return FakeGlucoseDataRepository(
    sourcesJson: {
      'sources': sources ?? [csvSourceJson(to: '2026-11-29T20:55:00Z')],
    },
    readings: [
      for (var i = 0; i < 24; i++)
        (dataTo.subtract(Duration(minutes: 5 * i)), 110.0 + i, 'CARELINK_CSV'),
    ],
    dataFrom: DateTime.utc(2026, 11, 1),
    dataTo: dataTo,
    comparisonJson: comparison,
    analyticsJson: analytics,
  );
}

class _NoDevices implements DevicesRepository {
  const _NoDevices();

  @override
  Future<GetDevicesResponse> getDevices() async => const GetDevicesResponse();
}

Future<void> _pump(
  WidgetTester tester, {
  required FakeGlucoseDataRepository glucose,
  FakeNightscoutRepository? nightscout,
  FakeGlucoseMealsRepository? meals,
  String initial = AppRoutes.devicesGlucoseInsights,
  Locale? locale,
  double textScale = 1,
  Size size = const Size(430, 2600),
  bool settle = true,
}) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  final router = GoRouter(
    initialLocation: initial,
    routes: [
      GoRoute(
        path: AppRoutes.devices,
        builder: (_, _) => const Scaffold(body: Text('devices route')),
      ),
      GoRoute(
        path: AppRoutes.devicesGlucoseInsights,
        builder: (_, _) => const GlucoseInsightsPage(),
      ),
      GoRoute(
        path: AppRoutes.devicesGlucoseInsightsSources,
        builder: (_, _) => const GlucoseDataSourcesPage(),
      ),
      GoRoute(
        path: AppRoutes.devicesGlucoseInsightsCompare,
        builder: (_, _) => const GlucoseComparisonPage(),
      ),
      for (final path in [
        AppRoutes.devicesGlucoseInsightsImport,
        AppRoutes.devicesGlucoseInsightsGuide,
        AppRoutes.devicesGlucoseInsightsCareLinkGuide,
        AppRoutes.devicesGlucoseMeals,
        AppRoutes.devicesGlucoseMealsLog,
        AppRoutes.devicesGlucoseMealDetailPath,
      ])
        GoRoute(
          path: path,
          builder: (_, _) =>
              Scaffold(appBar: AppBar(), body: Text('route $path')),
        ),
    ],
  );
  await tester.pumpWidget(
    ProviderScope(
      overrides: [
        nightscoutRepositoryProvider.overrideWith(
          (ref) => nightscout ?? FakeNightscoutRepository(),
        ),
        glucoseDataRepositoryProvider.overrideWith((ref) => glucose),
        glucoseMealsRepositoryProvider.overrideWithValue(
          meals ?? FakeGlucoseMealsRepository(),
        ),
        nightscoutUserIdProvider.overrideWith((ref) => 'user-1'),
        nightscoutClockProvider.overrideWith(
          (ref) =>
              () => _now,
        ),
        careLinkDeviceOffsetProvider.overrideWith(
          (ref) => const Duration(hours: 3),
        ),
        devicesRepositoryProvider.overrideWith((ref) => const _NoDevices()),
        profileOptionalDetailsBadgeProvider.overrideWith(
          (ref) => const AsyncValue.data(false),
        ),
      ],
      child: MaterialApp.router(
        routerConfig: router,
        locale: locale,
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        builder: (context, child) => MediaQuery(
          data: MediaQuery.of(
            context,
          ).copyWith(textScaler: TextScaler.linear(textScale)),
          child: child!,
        ),
      ),
    ),
  );
  if (settle) {
    await tester.pumpAndSettle();
  } else {
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));
  }
}

Future<void> _tab(WidgetTester tester, String name) async {
  await tester.tap(find.byKey(ValueKey('glucose-tab-$name')));
  await tester.pumpAndSettle();
}

Iterable<String> _compareCalls(FakeGlucoseDataRepository glucose) =>
    glucose.calls.where((c) => c.startsWith('compare:'));

void main() {
  group('views', () {
    testWidgets('three views with Overview first; each view and Data Sources '
        'are reachable and the chosen view is kept on return', (tester) async {
      final glucose = _csvOnly();
      await _pump(tester, glucose: glucose);

      expect(
        find.byKey(const ValueKey('glucose-insights-tabs')),
        findsOneWidget,
      );
      expect(find.text('Overview'), findsOneWidget);
      expect(find.text('Trends'), findsOneWidget);
      expect(find.text('Meals'), findsOneWidget);
      expect(find.byKey(const ValueKey('glucose-overview')), findsOneWidget);
      expect(find.byType(GlucoseChart), findsOneWidget);

      await _tab(tester, 'trends');
      expect(find.byKey(const ValueKey('glucose-trends')), findsOneWidget);
      expect(find.byKey(const ValueKey('glucose-analytics')), findsOneWidget);
      expect(
        find.byKey(const ValueKey('glucose-compare-open')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('glucose-overview')), findsNothing);

      await _tab(tester, 'meals');
      expect(find.byKey(const ValueKey('glucose-meals-tab')), findsOneWidget);
      expect(find.byKey(const ValueKey('meals-log')), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('glucose-data-sources-open')));
      await tester.pumpAndSettle();
      expect(find.byType(GlucoseDataSourcesPage), findsOneWidget);
      expect(
        find.byKey(const ValueKey('carelink-import-entry')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('nightscout-connect-form')),
        findsOneWidget,
      );

      await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('glucose-meals-tab')), findsOneWidget);
    });

    testWidgets('Compare periods keeps the Trends period and source, and '
        'Trends is still selected after returning', (tester) async {
      final glucose = _csvOnly(
        comparison: (request) =>
            syntheticPeriodComparisonJson(days: request.days),
      );
      await _pump(tester, glucose: glucose);
      await _tab(tester, 'trends');

      await tester.tap(find.byKey(const ValueKey('glucose-compare-open')));
      await tester.pumpAndSettle();
      expect(find.byType(GlucoseComparisonPage), findsOneWidget);
      // Trends shows 14 days by default: the comparison starts with 14 (the
      // 7-day request before it is the Overview highlight's).
      expect(_compareCalls(glucose).last, 'compare:14:-:-:AUTO');
      // The 14-day segment is the selected tab.
      final semantics = tester.ensureSemantics();
      await tester.pump();
      expect(
        tester
            .getSemantics(find.byKey(const ValueKey('glucose-compare-days-14')))
            .flagsCollection
            .isSelected,
        Tristate.isTrue,
      );
      semantics.dispose();

      await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('glucose-trends')), findsOneWidget);
    });

    testWidgets('with meals and Nightscout switched off, stored CSV history '
        'stays visible and every view says what is unavailable', (
      tester,
    ) async {
      await _pump(
        tester,
        glucose: _csvOnly(),
        nightscout: FakeNightscoutRepository(
          statusError: const NightscoutException(
            NightscoutErrorKind.notAvailable,
          ),
        ),
        meals: FakeGlucoseMealsRepository(
          promptsError: const MealException(MealErrorKind.notAvailable),
        ),
      );

      expect(find.byType(GlucoseChart), findsOneWidget);
      expect(
        find.byKey(const ValueKey('glucose-overview-prompts')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('glucose-overview-nightscout-unknown')),
        findsNothing,
      );

      await _tab(tester, 'meals');
      expect(
        find.byKey(const ValueKey('glucose-meals-unavailable')),
        findsOneWidget,
      );

      await tester.tap(find.byKey(const ValueKey('glucose-data-sources-open')));
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('nightscout-not-available')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('carelink-import-entry')),
        findsOneWidget,
      );
    });

    testWidgets('without any data every view is honest and meals can still '
        'be logged', (tester) async {
      final glucose = FakeGlucoseDataRepository();
      await _pump(tester, glucose: glucose);

      expect(
        find.byKey(const ValueKey('glucose-overview-no-data')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('glucose-highlights')), findsNothing);
      expect(find.byType(GlucoseChart), findsNothing);
      // No comparison is requested for an account without data.
      expect(_compareCalls(glucose), isEmpty);

      await tester.tap(find.byKey(const ValueKey('glucose-overview-import')));
      await tester.pumpAndSettle();
      expect(
        find.text('route ${AppRoutes.devicesGlucoseInsightsImport}'),
        findsOneWidget,
      );
      await tester.pageBack();
      await tester.pumpAndSettle();

      await _tab(tester, 'trends');
      expect(
        find.byKey(const ValueKey('glucose-trends-no-data')),
        findsOneWidget,
      );
      await _tab(tester, 'meals');
      expect(find.byKey(const ValueKey('meals-log')), findsOneWidget);
    });

    testWidgets('with Nightscout and a CSV import, Overview shows the latest '
        'Nightscout reading and lists both sources', (tester) async {
      await _pump(
        tester,
        glucose: _csvOnly(
          sources: [
            _nightscoutSource(),
            csvSourceJson(to: '2026-11-29T20:55:00Z'),
          ],
        ),
        nightscout: FakeNightscoutRepository(statusJson: nightscoutStatus()),
      );

      expect(find.byKey(const ValueKey('nightscout-latest')), findsOneWidget);
      expect(find.text('128 mg/dL'), findsOneWidget);
      expect(find.text('Source: Nightscout'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('glucose-overview-nightscout-synced')),
        findsOneWidget,
      );
      final sources = find.byKey(const ValueKey('glucose-sources'));
      expect(
        find.descendant(
          of: sources,
          matching: find.textContaining('Nightscout'),
        ),
        findsWidgets,
      );
      expect(
        find.descendant(
          of: sources,
          matching: find.textContaining('CareLink CSV import'),
        ),
        findsWidgets,
      );
    });

    testWidgets('a suggestion on Overview and on Meals is one prompt: '
        'deciding it once removes it from both', (tester) async {
      final meals = FakeGlucoseMealsRepository(
        promptsJson: {
          'promptsEnabled': true,
          'suggestions': [
            {
              'token': 'token-1',
              'provider': 'NIGHTSCOUT',
              'eventAt': '2026-12-01T09:30:00Z',
              'carbsGrams': 45.0,
            },
          ],
        },
      );
      await _pump(tester, glucose: _csvOnly(), meals: meals);

      expect(find.byKey(const ValueKey('meals-suggestion')), findsOneWidget);
      await tester.ensureVisible(
        find.byKey(const ValueKey('meals-suggestion-not-meal')),
      );
      await tester.tap(find.byKey(const ValueKey('meals-suggestion-not-meal')));
      await tester.pumpAndSettle();
      expect(meals.calls.where((c) => c.startsWith('decide:')), [
        'decide:token-1:NOT_A_MEAL',
      ]);
      expect(find.byKey(const ValueKey('meals-suggestion')), findsNothing);

      await _tab(tester, 'meals');
      expect(find.byKey(const ValueKey('meals-suggestion')), findsNothing);
    });
  });

  group('highlights', () {
    testWidgets('a lows pattern comes first; a period change states both '
        'values and rising lows and opens the same comparison', (tester) async {
      final glucose = _csvOnly(
        comparison: (request) =>
            syntheticPeriodComparisonJson(days: request.days),
        analytics: (days, zone) => syntheticAnalyticsJson(
          days: days,
          timeZone: zone,
          readings: 4000,
          sufficiency: 'REPRESENTATIVE',
          patternStatus: 'DETECTED',
          findings: [
            {
              'kind': 'LOW',
              'thresholdMgDl': 70.0,
              'blockStartHour': 0,
              'blockEndHour': 3,
              'eligibleDays': 12,
              'affectedDays': 4,
              'episodes': 5,
              'medianEpisodeMinutes': 30.0,
            },
          ],
        ),
      );
      await _pump(tester, glucose: glucose);

      final low = find.byKey(const ValueKey('glucose-highlight-pattern-low'));
      final change = find.byKey(const ValueKey('glucose-highlight-change'));
      expect(low, findsOneWidget);
      expect(change, findsOneWidget);
      expect(tester.getTopLeft(low).dy, lessThan(tester.getTopLeft(change).dy));
      expect(
        find.descendant(
          of: low,
          matching: find.text(
            'Lows (below 70) starting 00:00–03:00 on 4 of 12 days',
          ),
        ),
        findsOneWidget,
      );
      expect(
        find.text(
          'Time in range rose from 60.0% to 68.0% (+8.0 percentage points).',
        ),
        findsOneWidget,
      );
      expect(
        find.text('Time below range increased from 1.2% to 1.5%.'),
        findsOneWidget,
      );
      expect(find.text('Limited comparison: see the details.'), findsOneWidget);

      await tester.ensureVisible(change);
      await tester.tap(change);
      await tester.pumpAndSettle();
      expect(find.byType(GlucoseComparisonPage), findsOneWidget);
      // The same question is asked once: Overview and the comparison share it.
      expect(_compareCalls(glucose), ['compare:7:-:-:AUTO']);

      await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
      await tester.pumpAndSettle();
      await tester.ensureVisible(low);
      await tester.tap(low);
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('glucose-trends')), findsOneWidget);
    });

    testWidgets('nothing supported: an honest empty state, no placeholders', (
      tester,
    ) async {
      await _pump(
        tester,
        glucose: _csvOnly(
          comparison: (request) => syntheticPeriodComparisonJson(
            days: request.days,
            notes: [
              {'code': 'TIR_SIMILAR', 'a': 61.0, 'b': 60.5, 'difference': 0.5},
            ],
          ),
        ),
      );

      expect(
        find.byKey(const ValueKey('glucose-highlights-empty')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('glucose-highlight-change')),
        findsNothing,
      );
    });
  });

  group('comparison', () {
    testWidgets('shows both periods as A minus B in percentage points, rising '
        'lows, withheld GMI, pattern evidence and limitations', (tester) async {
      final glucose = _csvOnly(
        comparison: (request) => syntheticPeriodComparisonJson(
          days: request.days,
          patternChanges: [
            {
              'kind': 'LOW',
              'thresholdMgDl': 70.0,
              'blockStartHour': 0,
              'blockEndHour': 3,
              'a': {'status': 'DETECTED', 'eligibleDays': 6, 'affectedDays': 4},
              'b': {'status': 'INSUFFICIENT_EVIDENCE', 'eligibleDays': 2},
            },
          ],
        ),
      );
      await _pump(
        tester,
        glucose: glucose,
        initial: AppRoutes.devicesGlucoseInsightsCompare,
      );

      expect(
        find.text('A (selected): Nov 23, 2026 – Nov 29, 2026'),
        findsOneWidget,
      );
      expect(
        find.text('B (reference): Nov 16, 2026 – Nov 22, 2026'),
        findsOneWidget,
      );
      expect(find.text('Changes are A minus B.'), findsOneWidget);
      expect(find.text('Change: +8.0 percentage points'), findsOneWidget);
      expect(
        find.text('Time below range increased from 1.2% to 1.5%.'),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('glucose-compare-row-tbr')),
          matching: find.text('A 1.5% · B 1.2% · change +0.3 pp'),
        ),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('glucose-compare-gmi-withheld')),
        findsOneWidget,
      );
      expect(find.text('A: on 4 of 6 eligible days'), findsOneWidget);
      expect(
        find.text('B: not enough data to tell (2 eligible days)'),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('glucose-compare-limitations')),
          matching: find.textContaining('14-day, 70% coverage'),
        ),
        findsOneWidget,
      );
      // Described, never judged.
      for (final word in ['improv', 'better', 'worse', 'score']) {
        expect(
          find.descendant(
            of: find.byKey(const ValueKey('glucose-compare-summary')),
            matching: find.textContaining(word),
          ),
          findsNothing,
          reason: word,
        );
      }
      expect(
        find.byKey(const ValueKey('glucose-compare-disclaimer')),
        findsOneWidget,
      );
      expect(_compareCalls(glucose), ['compare:7:-:-:AUTO']);
    });

    testWidgets('presets and an exact source send the matching request', (
      tester,
    ) async {
      final glucose = _csvOnly(
        comparison: (request) =>
            syntheticPeriodComparisonJson(days: request.days),
        sources: [
          _nightscoutSource(),
          csvSourceJson(to: '2026-11-29T20:55:00Z'),
        ],
      );
      await _pump(
        tester,
        glucose: glucose,
        initial: AppRoutes.devicesGlucoseInsightsCompare,
      );

      await tester.tap(find.byKey(const ValueKey('glucose-compare-days-30')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('glucose-compare-source-1')));
      await tester.pumpAndSettle();

      expect(_compareCalls(glucose), [
        'compare:7:-:-:AUTO',
        'compare:30:-:-:AUTO',
        'compare:30:-:-:CARELINK_CSV:d000',
      ]);
    });

    testWidgets('custom periods: derived ends, a local overlap check and the '
        'chosen dates in the request', (tester) async {
      final glucose = _csvOnly(
        comparison: (request) => syntheticPeriodComparisonJson(
          days: request.days,
          mode: request.custom ? 'CUSTOM' : 'AUTOMATIC',
          aStart: request.aStart,
          bStart: request.bStart,
        ),
      );
      await _pump(
        tester,
        glucose: glucose,
        initial: AppRoutes.devicesGlucoseInsightsCompare,
      );

      await tester.tap(
        find.byKey(const ValueKey('glucose-compare-mode-custom')),
      );
      await tester.pumpAndSettle();
      final a = _today().subtract(const Duration(days: 6));
      final b = a.subtract(const Duration(days: 7));
      expect(
        _compareCalls(glucose).last,
        'compare:7:${_iso(a)}:${_iso(b)}:AUTO',
      );

      // The date picker offers starts whose period ends by today.
      await tester.tap(find.byKey(const ValueKey('glucose-compare-a-start')));
      await tester.pumpAndSettle();
      expect(find.text('Period A (selected) starts'), findsWidgets);
      await tester.tap(find.text('OK'));
      await tester.pumpAndSettle();

      // Overlapping periods are explained and never sent.
      final container = ProviderScope.containerOf(
        tester.element(find.byType(GlucoseComparisonPage)),
      );
      final before = _compareCalls(glucose).length;
      container
          .read(comparisonSelectionProvider.notifier)
          .setBStart(a.subtract(const Duration(days: 3)));
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('glucose-compare-problem')),
        findsOneWidget,
      );
      expect(
        find.text(
          'The two periods share days. Choose periods that do not overlap.',
        ),
        findsOneWidget,
      );
      expect(_compareCalls(glucose).length, before);

      // A distant, earlier B is fine; A is still the first period.
      final distant = DateTime(2026, 6, 1);
      container.read(comparisonSelectionProvider.notifier).setBStart(distant);
      await tester.pumpAndSettle();
      expect(
        _compareCalls(glucose).last,
        'compare:7:${_iso(a)}:${_iso(distant)}:AUTO',
      );
      expect(
        find.text('B (reference): Jun 1, 2026 – Jun 7, 2026'),
        findsOneWidget,
      );
    });

    testWidgets('a slower, older response never replaces the newer choice', (
      tester,
    ) async {
      final glucose = _csvOnly(
        comparison: (request) => syntheticPeriodComparisonJson(
          days: request.days,
          tirA: 50.0 + request.days,
        ),
      );
      final gate = Completer<void>();
      glucose.comparisonGates[const GlucoseComparisonRequest(
            days: 7,
            timeZone: 'Asia/Riyadh',
          )] =
          gate;
      await _pump(
        tester,
        glucose: glucose,
        initial: AppRoutes.devicesGlucoseInsightsCompare,
        settle: false,
      );
      expect(
        find.byKey(const ValueKey('glucose-compare-loading')),
        findsOneWidget,
      );

      await tester.tap(find.byKey(const ValueKey('glucose-compare-days-14')));
      await tester.pumpAndSettle();
      gate.complete();
      await tester.pumpAndSettle();

      expect(find.text('64.0%'), findsWidgets);
      expect(find.text('57.0%'), findsNothing);
    });

    testWidgets('no common source says why and what each source holds', (
      tester,
    ) async {
      await _pump(
        tester,
        glucose: _csvOnly(
          comparison: (request) => syntheticPeriodComparisonJson(
            days: request.days,
            compared: false,
            candidates: [
              {
                'provider': 'NIGHTSCOUT',
                'sourceId': 'site-1',
                'kind': 'SYNC',
                'readingsA': 2016,
                'readingsB': 0,
                'common': false,
                'selected': false,
              },
            ],
          ),
        ),
        initial: AppRoutes.devicesGlucoseInsightsCompare,
      );

      expect(
        find.byKey(const ValueKey('glucose-compare-no-common')),
        findsOneWidget,
      );
      expect(find.textContaining('Sources are never combined'), findsOneWidget);
      expect(
        find.text('Nightscout: 2016 readings in A, 0 in B'),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('glucose-compare-tir')), findsNothing);
    });

    testWidgets('a period the server rejects is explained and can be retried', (
      tester,
    ) async {
      final glucose =
          _csvOnly(
              comparison: (request) =>
                  syntheticPeriodComparisonJson(days: request.days),
            )
            ..comparisonError = const GlucoseDataException(
              GlucoseDataErrorKind.periodInFuture,
            );
      await _pump(
        tester,
        glucose: glucose,
        initial: AppRoutes.devicesGlucoseInsightsCompare,
      );

      expect(
        find.byKey(const ValueKey('glucose-compare-failed')),
        findsOneWidget,
      );
      expect(find.textContaining('would end after today'), findsOneWidget);

      glucose.comparisonError = null;
      await tester.tap(find.byKey(const ValueKey('glucose-compare-retry')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('glucose-compare-tir')), findsOneWidget);
    });
  });

  testWidgets('Arabic on a narrow phone with large text: every view and the '
      'comparison render without overflow', (tester) async {
    final glucose = _csvOnly(
      comparison: (request) =>
          syntheticPeriodComparisonJson(days: request.days),
    );
    await _pump(
      tester,
      glucose: glucose,
      locale: const Locale('ar'),
      textScale: 1.3,
      size: const Size(320, 4000),
    );
    expect(tester.takeException(), isNull);
    expect(find.text('نظرة عامة'), findsOneWidget);

    for (final tab in ['trends', 'meals', 'overview']) {
      await _tab(tester, tab);
      expect(tester.takeException(), isNull, reason: tab);
    }
    await _tab(tester, 'trends');
    await tester.tap(find.byKey(const ValueKey('glucose-compare-open')));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    expect(find.text('التغييرات = أ ناقص ب.'), findsOneWidget);
  });

  for (final (locale, labels) in const [
    ('en', ['Latest vs previous', 'Choose dates']),
    ('ar', ['الأحدث مقابل السابقة', 'اختيار التواريخ']),
  ]) {
    for (final textScale in const [1.0, 1.3]) {
      testWidgets('both comparison options fit a narrow phone in full '
          '($locale, text x$textScale)', (tester) async {
        await _pump(
          tester,
          glucose: _csvOnly(
            comparison: (request) => syntheticPeriodComparisonJson(),
          ),
          initial: AppRoutes.devicesGlucoseInsightsCompare,
          locale: Locale(locale),
          textScale: textScale,
          size: const Size(320, 2400),
        );
        expect(tester.takeException(), isNull);

        for (final (key, label) in [
          ('glucose-compare-mode-auto', labels[0]),
          ('glucose-compare-mode-custom', labels[1]),
        ]) {
          final text = find.descendant(
            of: find.byKey(ValueKey(key)),
            matching: find.text(label),
          );
          expect(text, findsOneWidget);
          final paragraph = tester.renderObject<RenderParagraph>(text);
          expect(paragraph.didExceedMaxLines, isFalse, reason: label);
        }
      });
    }
  }
}
