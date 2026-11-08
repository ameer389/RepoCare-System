import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';
import 'package:mobile/features/dashboard/data/repositories/dashboard_repository.dart';
import 'package:mobile/features/dashboard/presentation/pages/health_score_details_page.dart';
import 'package:mobile/features/dashboard/presentation/providers/dashboard_providers.dart';
import 'package:mobile/features/dashboard/presentation/widgets/health_score_card.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('ring shows exact number and keeps out-of-100 semantics', (
    tester,
  ) async {
    final semantics = tester.ensureSemantics();
    for (final score in <int>[0, 1, 87, 100]) {
      await tester.pumpWidget(_app(_summary(score, 'GOOD'), details: false));
      await tester.pumpAndSettle();
      expect(find.text('$score'), findsOneWidget);
      expect(find.text('$score / 100'), findsNothing);
      final indicator = tester.widget<CircularProgressIndicator>(
        find.byType(CircularProgressIndicator),
      );
      expect(indicator.value, score / 100);
      expect(
        find.bySemanticsLabel(RegExp('Health Score: $score out of 100')),
        findsOneWidget,
      );
    }
    await tester.pumpWidget(_app(_summary(null, 'GOOD'), details: false));
    await tester.pumpAndSettle();
    expect(find.text('Score unavailable'), findsOneWidget);
    expect(find.text('0'), findsNothing);
    expect(
      find.bySemanticsLabel(RegExp('Health Score: Score unavailable')),
      findsOneWidget,
    );
    semantics.dispose();
  });

  testWidgets('Home summary is two lines above a compact status pill', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    final longSummary =
        'Your estimated score uses the available factors. '
        'Several recent report results may need attention. '
        'Review the complete report for more information and discuss questions with your clinician.';
    final summary = HealthSummaryModel(
      healthScore: 100,
      overallStatus: 'ATTENTION',
      latestSummary: longSummary,
    );
    await tester.pumpWidget(_app(summary, details: false));
    await tester.pumpAndSettle();
    final summaryFinder = find.byKey(
      const ValueKey('health-score-home-summary'),
    );
    final summaryText = tester.widget<Text>(summaryFinder);
    expect(summaryText.data, longSummary);
    expect(summaryText.maxLines, 2);
    expect(summaryText.overflow, TextOverflow.ellipsis);
    expect(
      tester.renderObject<RenderParagraph>(summaryFinder).didExceedMaxLines,
      isTrue,
    );
    expect(
      find.byKey(const ValueKey('health-score-home-fallback')),
      findsNothing,
    );
    final statusFinder = find.textContaining('Overall status: Needs attention');
    expect(
      tester.getTopLeft(summaryFinder).dy,
      lessThan(tester.getTopLeft(statusFinder).dy),
    );
    expect(
      tester
          .getSize(find.byKey(const ValueKey('health-score-status-pill')))
          .width,
      lessThan(
        tester.getSize(find.byKey(const ValueKey('heart-score-card'))).width,
      ),
    );
    expect(tester.takeException(), isNull);

    await tester.pumpWidget(_app(summary, details: true));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text(longSummary), 200);
    final detailsText = tester.widget<Text>(find.text(longSummary));
    expect(detailsText.maxLines, isNull);
    expect(detailsText.overflow, isNot(TextOverflow.ellipsis));
  });

  testWidgets('empty Home summary uses one localized scope fallback', (
    tester,
  ) async {
    await tester.pumpWidget(
      _app(
        HealthSummaryModel(
          healthScore: null,
          overallStatus: 'GOOD',
          latestSummary: '',
        ),
        details: false,
      ),
    );
    await tester.pumpAndSettle();
    expect(
      find.byKey(const ValueKey('health-score-home-summary')),
      findsNothing,
    );
    expect(
      find.byKey(const ValueKey('health-score-home-fallback')),
      findsOneWidget,
    );
    expect(find.text('Overall status: No attention flagged'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('Home uses neutral label for an unknown status', (tester) async {
    await tester.pumpWidget(
      _app(
        HealthSummaryModel(
          healthScore: 100,
          overallStatus: 'NEW_STATUS',
          latestSummary: '',
        ),
        details: false,
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('100'), findsOneWidget);
    expect(find.text('Overall status: Status unavailable'), findsOneWidget);
    expect(find.text('No attention flagged'), findsNothing);
  });

  testWidgets(
    'Arabic Home keeps English summary LTR and status RTL on narrow phone',
    (tester) async {
      tester.view.physicalSize = const Size(320, 800);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      final summary = _summary(100, 'ATTENTION');
      await tester.pumpWidget(
        _app(
          summary,
          details: false,
          locale: const Locale('ar'),
          textScale: 1.5,
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('النتيجة الصحية'), findsOneWidget);
      final summaryFinder = find.byKey(
        const ValueKey('health-score-home-summary'),
      );
      expect(
        Directionality.of(tester.element(summaryFinder)),
        TextDirection.ltr,
      );
      final statusFinder = find.textContaining('الحالة العامة:');
      expect(
        Directionality.of(tester.element(statusFinder)),
        TextDirection.rtl,
      );
      expect(tester.widget<Text>(summaryFinder).data, summary.latestSummary);
      final semantics = tester.ensureSemantics();
      expect(
        find.bySemanticsLabel(RegExp('النتيجة الصحية: 100 من 100')),
        findsOneWidget,
      );
      semantics.dispose();
      expect(tester.takeException(), isNull);
    },
  );

  testWidgets('direct Details load shows loading, error, then retry', (
    tester,
  ) async {
    final repository = _PageRepository();
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          dashboardRepositoryProvider.overrideWith((ref) => repository),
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
    await tester.pump();
    expect(find.byType(CircularProgressIndicator), findsOneWidget);
    repository.first.completeError(StateError('offline'));
    await tester.pumpAndSettle();
    expect(find.text('Unable to load Health Score'), findsOneWidget);
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.text('87'), findsOneWidget);
    expect(find.text('Health Score'), findsOneWidget);
    expect(repository.calls, 2);
  });
  testWidgets(
    'score and status remain independent for all valid combinations',
    (tester) async {
      for (final (score, status, expected) in <(int?, String, String)>[
        (100, 'ATTENTION', '100'),
        (100, 'INCOMPLETE', '100'),
        (87, 'GOOD', '87'),
        (0, 'GOOD', '0'),
        (null, 'GOOD', 'Score unavailable'),
        (null, 'ATTENTION', 'Score unavailable'),
        (null, 'INCOMPLETE', 'Score unavailable'),
      ]) {
        await tester.pumpWidget(_app(_summary(score, status), details: false));
        await tester.pumpAndSettle();
        expect(find.text(expected), findsOneWidget);
        expect(
          find.textContaining('Overall status: ${_statusLabel(status)}'),
          findsOneWidget,
        );
      }
    },
  );

  testWidgets(
    'details show three actual components and grouped attention evidence',
    (tester) async {
      await _largePhone(tester);
      await tester.pumpWidget(_app(_summary(100, 'ATTENTION'), details: true));
      await tester.pumpAndSettle();
      expect(find.text('100'), findsOneWidget);
      expect(find.text('Needs attention'), findsOneWidget);
      expect(find.text('BMI'), findsNWidgets(2));
      expect(find.text('Blood Lipids'), findsOneWidget);
      expect(find.text('Blood Glucose'), findsOneWidget);
      expect(find.text('Points: 100'), findsNWidgets(3));
      await tester.scrollUntilVisible(
        find.text('Items needing attention'),
        250,
      );
      expect(find.text('Results: 3'), findsOneWidget);
      expect(find.text('CBC'), findsOneWidget);
      expect(find.text('Invented finding'), findsNothing);
    },
  );

  testWidgets(
    'unavailable components show reason and source actions only when valid',
    (tester) async {
      await _largePhone(tester);
      final summary = HealthSummaryModel(
        overallStatus: 'GOOD',
        latestSummary: '',
        scoreBasis: const [
          ScoreBasisItemModel(
            component: 'BMI',
            status: 'UNAVAILABLE',
            reason: 'MISSING_PROFILE_DATA',
          ),
          ScoreBasisItemModel(
            component: 'LIPIDS',
            status: 'UNAVAILABLE',
            reason: 'NO_RECENT_RESULT',
          ),
          ScoreBasisItemModel(
            component: 'GLUCOSE',
            status: 'UNAVAILABLE',
            reason: 'RESULT_NOT_SCORABLE',
            sourceType: 'MEDICAL_REPORT',
            sourceReportId: null,
          ),
        ],
      );
      await tester.pumpWidget(_app(summary, details: true));
      await tester.pumpAndSettle();
      expect(find.text('Score unavailable'), findsOneWidget);
      expect(find.text('No attention flagged'), findsOneWidget);
      expect(find.text('Points: 0'), findsNothing);
      expect(
        find.text('Profile information needed for this factor.'),
        findsOneWidget,
      );
      expect(
        find.text('No recent usable result is available for this factor.'),
        findsOneWidget,
      );
      expect(
        find.text('The latest result cannot be used for this score.'),
        findsOneWidget,
      );
      expect(find.text('View report'), findsNothing);
      expect(find.text('Latest summary'), findsNothing);
      await tester.scrollUntilVisible(find.text('Upload report'), 200);
      await tester.tap(find.text('Upload report'));
      await tester.pumpAndSettle();
      expect(find.text('Upload route'), findsOneWidget);
    },
  );

  testWidgets('source report and profile links use existing routes', (
    tester,
  ) async {
    await _largePhone(tester);
    await tester.pumpWidget(_app(_summary(null, 'ATTENTION'), details: true));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('View report').first, 200);
    await tester.tap(find.text('View report').first);
    await tester.pumpAndSettle();
    expect(find.text('Report lipid-1'), findsOneWidget);
  });

  testWidgets('attention group links to its own source report', (tester) async {
    await _largePhone(tester);
    await tester.pumpWidget(_app(_summary(null, 'ATTENTION'), details: true));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Results: 3'), 200);
    await tester.scrollUntilVisible(find.text('View report').last, 200);
    await tester.tap(find.text('View report').last);
    await tester.pumpAndSettle();
    expect(find.text('Report cbc-1'), findsOneWidget);
  });

  testWidgets(
    'profile evidence links to Profile and empty attention stays empty',
    (tester) async {
      await _largePhone(tester);
      final summary = HealthSummaryModel(
        healthScore: null,
        overallStatus: 'ATTENTION',
        latestSummary: '',
        attentionItems: const [
          AttentionItemModel(type: 'PROFILE_BMI', count: 1),
        ],
      );
      await tester.pumpWidget(_app(summary, details: true));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(find.text('View profile'), 200);
      await tester.tap(find.text('View profile'));
      await tester.pumpAndSettle();
      expect(find.text('Profile route'), findsOneWidget);

      await tester.pumpWidget(
        _app(
          HealthSummaryModel(overallStatus: 'ATTENTION', latestSummary: ''),
          details: true,
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('Items needing attention'), findsNothing);
      expect(find.text('Latest summary'), findsNothing);
    },
  );

  testWidgets('unknown status and reason use neutral labels', (tester) async {
    await tester.pumpWidget(
      _app(
        HealthSummaryModel(
          overallStatus: 'NEW_STATUS',
          latestSummary: '',
          scoreBasis: const [
            ScoreBasisItemModel(
              component: 'NEW_COMPONENT',
              status: 'NEW_STATUS',
              reason: 'NEW_REASON',
            ),
          ],
        ),
        details: true,
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Status unavailable'), findsOneWidget);
    expect(
      find.text('This factor is unavailable for the score.'),
      findsOneWidget,
    );
    expect(find.text('No attention flagged'), findsNothing);
  });

  testWidgets(
    'Arabic layout keeps backend English summary LTR on narrow phone',
    (tester) async {
      tester.view.physicalSize = const Size(330, 800);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      final summary = _summary(null, 'ATTENTION');
      await tester.pumpWidget(
        _app(
          summary,
          details: true,
          locale: const Locale('ar'),
          textScale: 1.5,
        ),
      );
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(find.text(summary.latestSummary), 200);
      final summaryText = tester.widget<Text>(find.text(summary.latestSummary));
      expect(summaryText.data, summary.latestSummary);
      expect(
        Directionality.of(tester.element(find.text(summary.latestSummary))),
        TextDirection.ltr,
      );
      expect(tester.takeException(), isNull);
    },
  );
}

String _statusLabel(String status) => switch (status) {
  'GOOD' => 'No attention flagged',
  'ATTENTION' => 'Needs attention',
  _ => 'Insufficient status data',
};

HealthSummaryModel _summary(int? score, String status) => HealthSummaryModel(
  healthScore: score,
  overallStatus: status,
  latestSummary: 'Your recent results may need attention. Review the report.',
  scoreBasis: const [
    ScoreBasisItemModel(
      component: 'BMI',
      status: 'USED',
      points: 100,
      sourceType: 'PROFILE',
    ),
    ScoreBasisItemModel(
      component: 'LIPIDS',
      status: 'USED',
      points: 100,
      sourceType: 'MEDICAL_REPORT',
      sourceReportId: 'lipid-1',
      reportDate: '2026-05-15',
    ),
    ScoreBasisItemModel(
      component: 'GLUCOSE',
      status: 'USED',
      points: 100,
      sourceType: 'MEDICAL_REPORT',
      sourceReportId: 'glucose-1',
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

Widget _app(
  HealthSummaryModel summary, {
  required bool details,
  Locale locale = const Locale('en'),
  double textScale = 1,
}) {
  final router = GoRouter(
    initialLocation: '/',
    routes: [
      GoRoute(
        path: '/',
        builder: (_, _) => Scaffold(
          body: SingleChildScrollView(
            child: details
                ? HealthScoreDetailsContent(summary: summary)
                : Padding(
                    padding: const EdgeInsets.all(16),
                    child: HealthScoreCard(summary: summary),
                  ),
          ),
        ),
      ),
      GoRoute(
        path: AppRoutes.reportsUpload,
        builder: (_, _) => const Scaffold(body: Text('Upload route')),
      ),
      GoRoute(
        path: AppRoutes.reportDetailsPath,
        builder: (_, state) =>
            Scaffold(body: Text('Report ${state.pathParameters['reportId']}')),
      ),
      GoRoute(
        path: AppRoutes.profile,
        builder: (_, _) => const Scaffold(body: Text('Profile route')),
      ),
      GoRoute(
        path: AppRoutes.healthScoreDetails,
        builder: (_, _) =>
            Scaffold(body: HealthScoreDetailsContent(summary: summary)),
      ),
    ],
  );
  return MaterialApp.router(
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
  );
}

Future<void> _largePhone(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 1200);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

class _PageRepository implements DashboardRepository {
  final first = Completer<HealthSummaryModel>();
  int calls = 0;

  @override
  Future<HealthSummaryModel> getHealthSummary() {
    calls++;
    return calls == 1 ? first.future : Future.value(_summary(87, 'GOOD'));
  }

  @override
  Future<GetLatestSensorReadingsResponse> getLatestSensorReadings() async =>
      const GetLatestSensorReadingsResponse(latestReadings: []);
}
