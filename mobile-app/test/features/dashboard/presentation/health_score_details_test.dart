import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_score_rings.dart';
import 'package:mobile/core/widgets/app_sparkline.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';
import 'package:mobile/features/dashboard/data/repositories/dashboard_repository.dart';
import 'package:mobile/features/dashboard/presentation/pages/health_score_details_page.dart';
import 'package:mobile/features/dashboard/presentation/providers/dashboard_providers.dart';
import 'package:mobile/features/dashboard/presentation/widgets/health_score_presentation.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/data/repositories/trends_repository.dart';
import 'package:mobile/features/trends/presentation/providers/trends_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  group('hero', () {
    testWidgets('rings like the dashboard, larger, with the score', (
      tester,
    ) async {
      await _pumpContent(tester, _summary(87, 'GOOD'));
      final rings = tester.widget<AppScoreRings>(
        find.byKey(const ValueKey('health-score-rings')),
      );
      expect(rings.score, 87);
      expect(rings.size, 180);
      expect(rings.rings.map((r) => r.color), [
        AppColors.ringBmi,
        AppColors.ringLipids,
        AppColors.ringGlucose,
      ]);
      expect(rings.rings.map((r) => r.fraction), [1.0, 0.6, 0.9]);
      final hero = find.byKey(const ValueKey('health-score-hero'));
      expect(
        find.descendant(of: hero, matching: find.text('87')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: hero, matching: find.text('No attention flagged')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('health-score-incomplete')),
        findsNothing,
      );
    });

    testWidgets('incomplete: one block says why, without the status line', (
      tester,
    ) async {
      final log = await _pumpContent(tester, _unavailableSummary());
      final hero = find.byKey(const ValueKey('health-score-hero'));
      expect(
        find.descendant(of: hero, matching: find.text('—')),
        findsOneWidget,
      );
      final block = find.byKey(const ValueKey('health-score-incomplete'));
      expect(block, findsOneWidget);
      expect(
        find.descendant(
          of: block,
          matching: find.text("Your score can't be calculated yet"),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: block,
          matching: find.text('Missing: BMI, Blood Lipids, Blood Glucose'),
        ),
        findsOneWidget,
      );
      // The overall status ("Insufficient status data") is not shown.
      expect(find.byKey(const ValueKey('health-score-status')), findsNothing);
      expect(find.text('Insufficient status data'), findsNothing);
      // A lab factor is missing → upload a report.
      final action = find.descendant(
        of: block,
        matching: find.byKey(ScoreIncompleteExplanation.actionKey),
      );
      expect(
        find.descendant(of: action, matching: find.text('Upload a report')),
        findsOneWidget,
      );
      await tester.tap(action);
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.reportsUpload);
    });

    testWidgets('incomplete (Arabic): same wording as the dashboard', (
      tester,
    ) async {
      final log = await _pumpContent(
        tester,
        const HealthSummaryModel(
          overallStatus: 'ATTENTION',
          latestSummary: '',
          scoreBasis: [
            ScoreBasisItemModel(
              component: 'BMI',
              status: 'UNAVAILABLE',
              reason: 'MISSING_PROFILE_DATA',
            ),
            ScoreBasisItemModel(
              component: 'LIPIDS',
              status: 'USED',
              points: 80,
            ),
            ScoreBasisItemModel(
              component: 'GLUCOSE',
              status: 'USED',
              points: 90,
            ),
          ],
        ),
        locale: const Locale('ar'),
      );
      final block = find.byKey(const ValueKey('health-score-incomplete'));
      expect(
        find.descendant(
          of: block,
          matching: find.text('لا يمكن حساب الدرجة بعد'),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: block,
          matching: find.text('ينقصها: مؤشر كتلة الجسم'),
        ),
        findsOneWidget,
      );
      // "توجد نتائج تستدعي الانتباه" is no longer shown without a score.
      expect(find.byKey(const ValueKey('health-score-status')), findsNothing);
      // Only BMI is missing → complete the profile.
      final action = find.byKey(ScoreIncompleteExplanation.actionKey);
      expect(
        find.descendant(of: action, matching: find.text('إكمال الملف')),
        findsOneWidget,
      );
      await tester.tap(action);
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.profileEdit);
      expect(tester.takeException(), isNull);
    });

    testWidgets('status labels for every status', (tester) async {
      for (final (status, label) in [
        ('GOOD', 'No attention flagged'),
        ('ATTENTION', 'Needs attention'),
        ('INCOMPLETE', 'Insufficient status data'),
        ('NEW_STATUS', 'Status unavailable'),
      ]) {
        await _pumpContent(tester, _summary(70, status));
        expect(
          find.descendant(
            of: find.byKey(const ValueKey('health-score-status')),
            matching: find.text(label),
          ),
          findsOneWidget,
        );
      }
    });
  });

  group('score history', () {
    testWidgets('shown only with at least two points', (tester) async {
      await _pumpContent(
        tester,
        _summary(87, 'GOOD'),
        scoreTrend: _scoreTrend([72, 80, 87]),
      );
      final card = find.byKey(const ValueKey('health-score-history'));
      expect(card, findsOneWidget);
      expect(
        find.descendant(of: card, matching: find.text('Score over time')),
        findsOneWidget,
      );
      final sparkline = tester.widget<AppSparkline>(
        find.descendant(of: card, matching: find.byType(AppSparkline)),
      );
      expect(sparkline.values, [72, 80, 87]);
      expect(sparkline.color, AppColors.brand);
      expect(
        find.descendant(
          of: card,
          matching: find.text(bidiValueUnit('87', null)),
        ),
        findsOneWidget,
      );

      await _pumpContent(
        tester,
        _summary(87, 'GOOD'),
        scoreTrend: _scoreTrend([87]),
      );
      expect(card, findsNothing);
      await _pumpContent(tester, _summary(87, 'GOOD'));
      expect(card, findsNothing);
    });

    testWidgets('page reads the Trends provider; a failure hides the card', (
      tester,
    ) async {
      await _pumpPage(tester, trends: _TrendsRepo(_scoreTrend([70, 87])));
      expect(
        find.byKey(const ValueKey('health-score-history')),
        findsOneWidget,
      );

      await _pumpPage(tester, trends: _TrendsRepo(null, fail: true));
      expect(find.byKey(const ValueKey('health-score-history')), findsNothing);
      expect(find.byKey(const ValueKey('health-score-hero')), findsOneWidget);
    });
  });

  group('breakdown', () {
    testWidgets('one card per factor in ring order with bar and sentence', (
      tester,
    ) async {
      await _pumpContent(tester, _summary(87, 'GOOD'));
      final cards = [
        for (final c in ['BMI', 'LIPIDS', 'GLUCOSE'])
          find.byKey(ValueKey('health-score-factor-$c')),
      ];
      for (final card in cards) {
        expect(card, findsOneWidget);
      }
      // Ring order even though the backend sent GLUCOSE first.
      expect(
        tester.getTopLeft(cards[0]).dy,
        lessThan(tester.getTopLeft(cards[1]).dy),
      );
      expect(
        tester.getTopLeft(cards[1]).dy,
        lessThan(tester.getTopLeft(cards[2]).dy),
      );
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('health-score-points-LIPIDS')),
            )
            .data,
        '60',
      );
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('health-score-sentence-LIPIDS')),
            )
            .data,
        'This factor contributes ${bidiLtrIsolate('60')} out of 100',
      );
      final bar = tester.widget<FractionallySizedBox>(
        find.descendant(
          of: find.byKey(const ValueKey('health-score-bar-LIPIDS')),
          matching: find.byType(FractionallySizedBox),
        ),
      );
      expect(bar.widthFactor, 0.6);
      expect(find.text('Included'), findsNWidgets(3));
      expect(find.text('Used'), findsNothing);
    });

    testWidgets('unavailable factors: "—", what we need, matching action', (
      tester,
    ) async {
      final log = await _pumpContent(tester, _unavailableSummary());
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('health-score-points-GLUCOSE')),
            )
            .data,
        '—',
      );
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('health-score-sentence-GLUCOSE')),
            )
            .data,
        'Unavailable — we need a blood glucose test to calculate it',
      );
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('health-score-sentence-BMI')),
            )
            .data,
        'Unavailable — we need your height and weight in your profile to '
        'calculate it',
      );
      // Nothing to provide: the reason sentence instead.
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('health-score-sentence-LIPIDS')),
            )
            .data,
        'Available for adults aged 20 and over.',
      );
      expect(find.text('Unavailable'), findsNWidgets(3));
      expect(
        tester
            .widget<FractionallySizedBox>(
              find.descendant(
                of: find.byKey(const ValueKey('health-score-bar-BMI')),
                matching: find.byType(FractionallySizedBox),
              ),
            )
            .widthFactor,
        0,
      );
      await tester.tap(
        find.byKey(const ValueKey('health-score-action-GLUCOSE')),
      );
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.reportsUpload);
    });

    testWidgets('Arabic "need" sentence', (tester) async {
      await _pumpContent(
        tester,
        _unavailableSummary(),
        locale: const Locale('ar'),
      );
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('health-score-sentence-GLUCOSE')),
            )
            .data,
        'غير متاح — نحتاج تحليل سكر الدم لحسابه',
      );
      expect(tester.takeException(), isNull);
    });

    testWidgets('source lines and actions: report and profile', (tester) async {
      final log = await _pumpContent(tester, _summary(87, 'GOOD'));
      final lipids = find.byKey(const ValueKey('health-score-factor-LIPIDS'));
      expect(
        find.descendant(
          of: lipids,
          matching: find.text('From a report · ${bidiIsolate('May 15, 2026')}'),
        ),
        findsOneWidget,
      );
      final bmi = find.byKey(const ValueKey('health-score-factor-BMI'));
      expect(
        find.descendant(of: bmi, matching: find.text('From your profile')),
        findsOneWidget,
      );
      await tester.tap(
        find.byKey(const ValueKey('health-score-action-LIPIDS')),
      );
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.reportDetails('lipid-1'));

      // Included profile factor → "View profile" → profile page.
      final log2 = await _pumpContent(tester, _summary(87, 'GOOD'));
      final viewProfile = find.byKey(const ValueKey('health-score-action-BMI'));
      expect(
        find.descendant(of: viewProfile, matching: find.text('View profile')),
        findsOneWidget,
      );
      await tester.tap(viewProfile);
      await tester.pumpAndSettle();
      expect(log2.last, AppRoutes.profile);
    });

    for (final (locale, label) in const [
      (Locale('en'), 'Complete profile'),
      (Locale('ar'), 'إكمال الملف'),
    ]) {
      testWidgets('missing profile data → same action as the hero '
          '(${locale.languageCode})', (tester) async {
        for (final source in [null, 'PROFILE']) {
          final log = await _pumpContent(
            tester,
            HealthSummaryModel(
              overallStatus: 'INCOMPLETE',
              latestSummary: '',
              scoreBasis: [
                ScoreBasisItemModel(
                  component: 'BMI',
                  status: 'UNAVAILABLE',
                  reason: 'MISSING_PROFILE_DATA',
                  sourceType: source,
                ),
                const ScoreBasisItemModel(
                  component: 'LIPIDS',
                  status: 'USED',
                  points: 80,
                ),
                const ScoreBasisItemModel(
                  component: 'GLUCOSE',
                  status: 'USED',
                  points: 90,
                ),
              ],
            ),
            locale: locale,
          );
          final factorAction = find.byKey(
            const ValueKey('health-score-action-BMI'),
          );
          expect(
            find.descendant(of: factorAction, matching: find.text(label)),
            findsOneWidget,
          );
          // The hero button says the same thing.
          expect(
            find.descendant(
              of: find.byKey(ScoreIncompleteExplanation.actionKey),
              matching: find.text(label),
            ),
            findsOneWidget,
          );
          await tester.ensureVisible(factorAction);
          await tester.tap(factorAction);
          await tester.pumpAndSettle();
          expect(log.last, AppRoutes.profileEdit);
          expect(tester.takeException(), isNull);
        }
      });
    }

    testWidgets('no components: missing information', (tester) async {
      await _pumpContent(
        tester,
        const HealthSummaryModel(
          overallStatus: 'INCOMPLETE',
          latestSummary: '',
        ),
      );
      expect(find.text('Missing information'), findsOneWidget);
    });
  });

  group('attention', () {
    testWidgets('rows: panel icon, localized panel, count + date, opens the '
        'report', (tester) async {
      final log = await _pumpContent(tester, _summary(87, 'ATTENTION'));
      final row = find.byKey(const ValueKey('health-score-attention-1'));
      await tester.ensureVisible(row);
      expect(
        find.descendant(of: row, matching: find.text('Complete Blood Count')),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: row,
          matching: find.text(
            '3 results need attention · ${bidiIsolate('Jun 20, 2026')}',
          ),
        ),
        findsOneWidget,
      );
      expect(find.text('Report results needing attention'), findsNothing);
      await tester.tap(row);
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.reportDetails('cbc-1'));
    });

    testWidgets('profile row opens the profile; none → no section', (
      tester,
    ) async {
      final log = await _pumpContent(tester, _summary(87, 'ATTENTION'));
      final row = find.byKey(const ValueKey('health-score-attention-0'));
      await tester.ensureVisible(row);
      await tester.tap(row);
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.profile);

      await _pumpContent(tester, _unavailableSummary());
      expect(
        find.byKey(const ValueKey('health-score-attention')),
        findsNothing,
      );
    });

    testWidgets('Arabic count is plural-aware', (tester) async {
      await _pumpContent(
        tester,
        _summary(87, 'ATTENTION'),
        locale: const Locale('ar'),
      );
      expect(find.textContaining('3 نتائج تستدعي الانتباه'), findsOneWidget);
    });
  });

  group('latest summary and disclaimer', () {
    testWidgets('English summary shown in English only', (tester) async {
      await _pumpContent(tester, _summary(87, 'GOOD'));
      expect(
        find.byKey(const ValueKey('health-score-latest-summary')),
        findsOneWidget,
      );
      expect(find.text(_englishSummary), findsOneWidget);

      await _pumpContent(
        tester,
        _summary(87, 'GOOD'),
        locale: const Locale('ar'),
      );
      expect(
        find.byKey(const ValueKey('health-score-latest-summary')),
        findsNothing,
      );
      expect(find.text(_englishSummary), findsNothing);
    });

    testWidgets('Arabic summary shown in Arabic', (tester) async {
      const arabic = 'نتائجك الأخيرة ضمن النطاق في معظمها.';
      await _pumpContent(
        tester,
        _summary(87, 'GOOD', latestSummary: arabic),
        locale: const Locale('ar'),
      );
      expect(find.text(arabic), findsOneWidget);
    });

    testWidgets('disclaimer is always shown', (tester) async {
      await _pumpContent(tester, _unavailableSummary());
      final note = find.byKey(const ValueKey('health-score-disclaimer'));
      await tester.ensureVisible(note);
      expect(
        find.descendant(
          of: note,
          matching: find.textContaining('not a complete medical assessment'),
        ),
        findsOneWidget,
      );
    });
  });

  group('page states', () {
    testWidgets('skeleton, error with retry, then content', (tester) async {
      final repository = _DashboardRepo();
      await _pumpPage(tester, dashboard: repository, settle: false);
      await tester.pump();
      expect(
        find.byKey(const ValueKey('health-score-skeleton')),
        findsOneWidget,
      );
      expect(find.text('Health Score'), findsOneWidget);
      repository.first.completeError(StateError('offline'));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('health-score-error')), findsOneWidget);
      expect(find.text('Unable to load Health Score'), findsOneWidget);
      await tester.tap(find.text('Retry'));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('health-score-hero')), findsOneWidget);
      expect(repository.calls, 2);
    });

    testWidgets('Arabic narrow phone with large text: no overflow', (
      tester,
    ) async {
      await _pumpContent(
        tester,
        _unavailableSummary(),
        locale: const Locale('ar'),
        surface: const Size(330, 2400),
        textScale: 1.3,
      );
      expect(find.byKey(const ValueKey('health-score-hero')), findsOneWidget);
      // One block (title, every missing factor, the button) instead of the
      // status line.
      expect(find.text('لا يمكن حساب الدرجة بعد'), findsOneWidget);
      expect(
        find.text('ينقصها: مؤشر كتلة الجسم، دهون الدم، سكر الدم'),
        findsOneWidget,
      );
      expect(find.text('ارفع تقريرًا'), findsOneWidget);
      expect(find.text('توجد نتائج تستدعي الانتباه'), findsNothing);
      expect(tester.takeException(), isNull);
    });
  });
}

// ---- Fixtures ----

const _englishSummary =
    'Your recent results may need attention. Review the report.';

HealthSummaryModel _summary(
  int? score,
  String status, {
  String latestSummary = _englishSummary,
}) => HealthSummaryModel(
  healthScore: score,
  overallStatus: status,
  latestSummary: latestSummary,
  scoreBasis: const [
    ScoreBasisItemModel(
      component: 'GLUCOSE',
      status: 'USED',
      points: 90,
      sourceType: 'MEDICAL_REPORT',
      sourceReportId: 'glucose-1',
    ),
    ScoreBasisItemModel(
      component: 'BMI',
      status: 'USED',
      points: 100,
      sourceType: 'PROFILE',
    ),
    ScoreBasisItemModel(
      component: 'LIPIDS',
      status: 'USED',
      points: 60,
      sourceType: 'MEDICAL_REPORT',
      sourceReportId: 'lipid-1',
      reportDate: '2026-05-15',
    ),
  ],
  attentionItems: const [
    AttentionItemModel(type: 'PROFILE_BMI', count: 1),
    AttentionItemModel(
      type: 'MEDICAL_REPORT',
      panel: 'CBC',
      count: 3,
      sourceReportId: 'cbc-1',
      reportDate: '2026-06-20',
    ),
  ],
);

HealthSummaryModel _unavailableSummary() => const HealthSummaryModel(
  overallStatus: 'INCOMPLETE',
  latestSummary: '',
  scoreBasis: [
    ScoreBasisItemModel(
      component: 'BMI',
      status: 'UNAVAILABLE',
      reason: 'MISSING_PROFILE_DATA',
    ),
    ScoreBasisItemModel(
      component: 'LIPIDS',
      status: 'UNAVAILABLE',
      reason: 'AGE_NOT_ELIGIBLE',
    ),
    ScoreBasisItemModel(
      component: 'GLUCOSE',
      status: 'UNAVAILABLE',
      reason: 'NO_RECENT_RESULT',
    ),
  ],
);

Trend _scoreTrend(List<double> values) => Trend(
  trendId: 'health-score:overall',
  category: 'HEALTH_SCORE',
  name: 'Health Score',
  code: 'HEALTH_SCORE',
  unit: null,
  direction: TrendDirection.increasing,
  points: [
    for (var i = 0; i < values.length; i++)
      TrendPoint(
        value: values[i],
        unit: null,
        recordedDate: DateTime(2026, 9 + i, 1),
        sourceType: 'HEALTH_SUMMARY',
        sourceId: null,
        flag: null,
        quality: null,
      ),
  ],
  summary: const TrendSummary(title: 'Score', message: 'Score history'),
);

// ---- Harness ----

class _NavLog {
  final List<String> locations = [];
  String? get last => locations.isEmpty ? null : locations.last;
}

Future<_NavLog> _pumpContent(
  WidgetTester tester,
  HealthSummaryModel summary, {
  Trend? scoreTrend,
  Locale locale = const Locale('en'),
  Size surface = const Size(420, 2400),
  double textScale = 1,
}) async {
  tester.view.physicalSize = surface;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  final log = _NavLog();
  final router = GoRouter(
    initialLocation: '/',
    routes: [
      GoRoute(
        path: '/',
        builder: (_, _) => Scaffold(
          body: SingleChildScrollView(
            padding: const EdgeInsets.all(18),
            child: HealthScoreDetailsContent(
              summary: summary,
              scoreTrend: scoreTrend,
            ),
          ),
        ),
      ),
      for (final path in [
        AppRoutes.reportsUpload,
        AppRoutes.reportDetailsPath,
        AppRoutes.profile,
        AppRoutes.profileEdit,
      ])
        GoRoute(
          path: path,
          builder: (_, state) {
            log.locations.add(state.uri.toString());
            return Scaffold(body: Text('route:${state.uri}'));
          },
        ),
    ],
  );
  addTearDown(router.dispose);
  await tester.pumpWidget(const SizedBox.shrink());
  await tester.pumpWidget(
    MaterialApp.router(
      locale: locale,
      builder: (context, child) => MediaQuery(
        data: MediaQuery.of(
          context,
        ).copyWith(textScaler: TextScaler.linear(textScale)),
        child: child!,
      ),
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      routerConfig: router,
    ),
  );
  await tester.pumpAndSettle();
  return log;
}

Future<void> _pumpPage(
  WidgetTester tester, {
  DashboardRepository? dashboard,
  TrendsRepository? trends,
  bool settle = true,
}) async {
  tester.view.physicalSize = const Size(420, 2400);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  await tester.pumpWidget(const SizedBox.shrink());
  await tester.pumpWidget(
    ProviderScope(
      overrides: [
        dashboardRepositoryProvider.overrideWith(
          (ref) => dashboard ?? _DashboardRepo(immediate: true),
        ),
        trendsUserIdProvider.overrideWith((ref) => 'test-user'),
        trendsRepositoryProvider.overrideWithValue(trends ?? _TrendsRepo(null)),
        profileOptionalDetailsBadgeProvider.overrideWith(
          (ref) => const AsyncData(false),
        ),
      ],
      child: const MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: HealthScoreDetailsPage(),
      ),
    ),
  );
  if (settle) await tester.pumpAndSettle();
}

class _DashboardRepo implements DashboardRepository {
  _DashboardRepo({this.immediate = false});

  final bool immediate;
  final first = Completer<HealthSummaryModel>();
  int calls = 0;

  @override
  Future<HealthSummaryModel> getHealthSummary() {
    calls++;
    return calls == 1 && !immediate
        ? first.future
        : Future.value(_summary(87, 'GOOD'));
  }

  @override
  Future<GetLatestSensorReadingsResponse> getLatestSensorReadings() async =>
      const GetLatestSensorReadingsResponse(latestReadings: []);
}

class _TrendsRepo implements TrendsRepository {
  _TrendsRepo(this.scoreTrend, {this.fail = false});

  final Trend? scoreTrend;
  final bool fail;

  @override
  Future<GetTrendsResponse> getTrends() async {
    if (fail) throw StateError('trends offline');
    return GetTrendsResponse(
      biomarkerTrends: const [],
      sensorTrends: const [],
      healthScoreTrend: scoreTrend,
      generatedAt: DateTime(2026, 12, 4),
    );
  }
}
