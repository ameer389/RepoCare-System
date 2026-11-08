import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/lifecycle/route_lifecycle_listener.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/data/repositories/trends_repository.dart';
import 'package:mobile/features/trends/presentation/pages/trend_details_page.dart';
import 'package:mobile/features/trends/presentation/pages/trends_page.dart';
import 'package:mobile/features/trends/presentation/providers/trends_providers.dart';
import 'package:mobile/features/trends/presentation/widgets/trend_chart.dart';
import 'package:mobile/features/trends/presentation/widgets/trend_display_format.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets(
    'renders returned categories, summary, values and detail history',
    (tester) async {
      await tester.pumpWidget(_app(_data()));
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('trend-card-biomarker:LDL')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('trend-card-sensor:heartRate')),
        findsOneWidget,
      );
      expect(find.text('Backend LDL summary'), findsWidgets);
      expect(find.text('Backend title'), findsNothing);
      expect(find.text('Direction unavailable'), findsOneWidget);
      expect(find.text('118 mg/dL'), findsWidgets);
      final firstCard = find.byKey(const ValueKey('trend-card-biomarker:LDL'));
      expect(tester.getSize(firstCard).height, lessThan(250));
      expect(
        tester
            .getSize(
              find
                  .descendant(of: firstCard, matching: find.byType(TrendChart))
                  .first,
            )
            .height,
        56,
      );
      await tester.scrollUntilVisible(
        find.byKey(const ValueKey('trend-card-health-score:overall')),
        200,
      );
      expect(
        find.byKey(const ValueKey('trend-card-health-score:overall')),
        findsOneWidget,
      );
      await tester.drag(find.byType(ListView).first, const Offset(0, 1000));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Explore').first);
      await tester.pumpAndSettle();
      expect(find.text('Point history'), findsOneWidget);
      expect(find.text('Backend title'), findsOneWidget);
      expect(find.text('Report flag: High'), findsOneWidget);
      expect(find.text('View report'), findsWidgets);
      await tester.drag(find.byType(ListView).last, const Offset(0, -550));
      await tester.pumpAndSettle();
      await tester.tap(find.text('View report').last);
      await tester.pumpAndSettle();
      expect(find.text('Report destination'), findsOneWidget);
    },
  );

  testWidgets('empty backend response shows localized empty state only', (
    tester,
  ) async {
    await tester.pumpWidget(
      _app(
        GetTrendsResponse(
          biomarkerTrends: const [],
          sensorTrends: const [],
          healthScoreTrend: null,
          generatedAt: DateTime.utc(2026, 10, 12),
        ),
        locale: const Locale('ar'),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('لا توجد اتجاهات بعد'), findsOneWidget);
    expect(find.byType(TrendChart), findsNothing);
  });

  testWidgets(
    'Arabic cards render without overflow and bottom navigation works',
    (tester) async {
      await tester.pumpWidget(_app(_data(), locale: const Locale('ar')));
      await tester.pumpAndSettle();
      expect(find.text('الاتجاه غير محدد'), findsOneWidget);
      expect(find.text('Backend LDL summary'), findsWidgets);
      expect(
        tester
            .widget<Text>(find.text('Backend LDL summary').first)
            .textDirection,
        TextDirection.ltr,
      );
      expect(
        tester.widget<Text>(find.text('biomarker:LDL')).textDirection,
        TextDirection.ltr,
      );
      final latest = trendValueWithUnit(118, 'mg/dL', 'ar');
      expect(
        tester.widget<Text>(find.text(latest).first).textDirection,
        TextDirection.ltr,
      );
      expect(tester.takeException(), isNull);
      await tester.tap(find.text('الرئيسية'));
      await tester.pumpAndSettle();
      expect(find.text('Dashboard destination'), findsOneWidget);
    },
  );

  testWidgets('refreshes on return and app resume, not while covered', (
    tester,
  ) async {
    final repository = _Repo(_data());
    await tester.pumpWidget(_app(repository.data, repository: repository));
    await tester.pumpAndSettle();
    expect(repository.calls, 1);
    await tester.tap(find.text('Explore').first);
    await tester.pumpAndSettle();
    expect(repository.calls, 1);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
    await tester.pump();
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pumpAndSettle();
    expect(repository.calls, 2);
    GoRouter.of(
      tester.element(find.byType(TrendDetailsPage)),
    ).push(AppRoutes.reportDetails('rep_1'));
    await tester.pumpAndSettle();
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
    await tester.pump();
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pumpAndSettle();
    expect(repository.calls, 2);
    GoRouter.of(tester.element(find.text('Report destination'))).pop();
    await tester.pumpAndSettle();
    expect(repository.calls, 3);
    await tester.tap(find.byType(IconButton).first);
    await tester.pumpAndSettle();
    expect(repository.calls, 4);
    await tester.drag(find.byType(ListView).first, const Offset(0, 400));
    await tester.pumpAndSettle();
    expect(repository.calls, 5);
  });

  testWidgets('Arabic chart endpoints follow plotted left-to-right dates', (
    tester,
  ) async {
    final first = DateTime(2026, 1, 1);
    final last = DateTime(2026, 2, 1);
    final trend = _trend('date-test', 'SENSOR', TrendDirection.unknown, [
      TrendPoint(
        value: 10,
        unit: 'mg/dL',
        recordedDate: first,
        sourceType: 'SENSOR_READING',
        sourceId: null,
        flag: null,
        quality: null,
      ),
      TrendPoint(
        value: 20,
        unit: 'mg/dL',
        recordedDate: last,
        sourceType: 'SENSOR_READING',
        sourceId: null,
        flag: null,
        quality: null,
      ),
    ]);
    await tester.pumpWidget(
      MaterialApp(
        locale: const Locale('ar'),
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: Scaffold(
          body: SizedBox(
            width: 320,
            child: TrendChart(trend: trend, detailed: true),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    final firstLabel = find.byKey(const ValueKey('trend-first-date'));
    final lastLabel = find.byKey(const ValueKey('trend-last-date'));
    expect(tester.widget<Text>(firstLabel).data, trendDate(first, 'ar'));
    expect(tester.widget<Text>(lastLabel).data, trendDate(last, 'ar'));
    expect(tester.widget<Text>(firstLabel).textDirection, TextDirection.ltr);
    expect(
      tester.getTopLeft(firstLabel).dx,
      lessThan(tester.getTopLeft(lastLabel).dx),
    );
    final chart = tester.getRect(
      find
          .descendant(
            of: find.byType(TrendChart),
            matching: find.byType(GestureDetector),
          )
          .first,
    );
    await tester.tapAt(Offset(chart.left + 12, chart.top + 211));
    await tester.pump();
    expect(
      find.textContaining(trendValueWithUnit(10, 'mg/dL', 'ar')),
      findsOneWidget,
    );
    await tester.tapAt(Offset(chart.right - 12, chart.top + 39));
    await tester.pump();
    expect(
      find.textContaining(trendValueWithUnit(20, 'mg/dL', 'ar')),
      findsOneWidget,
    );
    expect(tester.takeException(), isNull);
  });

  testWidgets('long English trend name fits a narrow Arabic card', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 700);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    const name = 'Mean Corpuscular Hemoglobin Concentration';
    final pointA = TrendPoint(
      value: 37.5,
      unit: 'g/dL',
      recordedDate: DateTime(2026, 1, 1),
      sourceType: 'MEDICAL_REPORT',
      sourceId: 'rep_1',
      flag: null,
      quality: null,
    );
    final pointB = TrendPoint(
      value: 40,
      unit: 'g/dL',
      recordedDate: DateTime(2026, 2, 1),
      sourceType: 'MEDICAL_REPORT',
      sourceId: 'rep_2',
      flag: null,
      quality: null,
    );
    final trend = Trend(
      trendId: 'biomarker:MCHC',
      category: 'BIOMARKER',
      name: name,
      code: 'MCHC',
      unit: 'g/dL',
      direction: TrendDirection.unknown,
      points: [pointA, pointB],
      summary: const TrendSummary(
        title: '$name history',
        message:
            'The available results show a longer explanation from the backend that must wrap naturally.',
      ),
    );
    await tester.pumpWidget(
      _app(
        GetTrendsResponse(
          biomarkerTrends: [trend],
          sensorTrends: const [],
          healthScoreTrend: null,
          generatedAt: DateTime.utc(2026, 10, 12),
        ),
        locale: const Locale('ar'),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text(name), findsOneWidget);
    expect(find.text('37.5 g/dL'), findsNothing);
    expect(find.text('40 g/dL'), findsOneWidget);
    expect(tester.takeException(), isNull);
    await tester.ensureVisible(find.text('استكشاف'));
    await tester.tap(find.text('استكشاف'));
    await tester.pumpAndSettle();
    expect(find.byType(TrendDetailsPage), findsOneWidget);
    expect(
      tester.widget<Text>(find.text('$name history')).textDirection,
      TextDirection.ltr,
    );
    expect(
      tester.widget<Text>(find.text(trend.summary.message)).textDirection,
      TextDirection.ltr,
    );
    expect(tester.takeException(), isNull);
  });

  testWidgets(
    'detailed chart handles flat, zero, negative and same-day points',
    (tester) async {
      for (final values in <List<double>>[
        [0, 0],
        [-3, 0, 1000000],
        [0.001, 0.002, 0.001],
      ]) {
        final points = [
          for (var i = 0; i < values.length; i++)
            TrendPoint(
              value: values[i],
              unit: null,
              recordedDate: DateTime(2026, 1, i == 0 ? 1 : 2),
              sourceType: 'SENSOR_READING',
              sourceId: null,
              flag: null,
              quality: null,
            ),
        ];
        await tester.pumpWidget(
          MaterialApp(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: Scaffold(
              body: SizedBox(
                width: 320,
                child: TrendChart(
                  trend: _trend(
                    'test',
                    'SENSOR',
                    TrendDirection.unknown,
                    points,
                  ),
                  detailed: true,
                ),
              ),
            ),
          ),
        );
        await tester.pumpAndSettle();
        await tester.tap(
          find
              .descendant(
                of: find.byType(TrendChart),
                matching: find.byType(GestureDetector),
              )
              .first,
        );
        await tester.pump();
        expect(tester.takeException(), isNull);
      }
    },
  );

  testWidgets('selected chart point resets when refreshed points change', (
    tester,
  ) async {
    Trend chartTrend(List<double> values) =>
        _trend('sensor:test', 'SENSOR', TrendDirection.unknown, [
          for (var i = 0; i < values.length; i++)
            TrendPoint(
              value: values[i],
              unit: 'mg/dL',
              recordedDate: DateTime(2026, 1, i + 1),
              sourceType: 'SENSOR_READING',
              sourceId: null,
              flag: null,
              quality: null,
            ),
        ]);

    Widget chart(List<double> values) => MaterialApp(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: Scaffold(
        body: SizedBox(
          width: 320,
          child: TrendChart(
            key: const ValueKey('refresh-chart'),
            trend: chartTrend(values),
            detailed: true,
          ),
        ),
      ),
    );

    Finder chartTouchTarget() => find
        .descendant(
          of: find.byKey(const ValueKey('refresh-chart')),
          matching: find.byType(GestureDetector),
        )
        .first;

    await tester.pumpWidget(chart([10, 20, 30, 40, 50]));
    await tester.pumpAndSettle();
    var bounds = tester.getRect(chartTouchTarget());
    await tester.tapAt(Offset(bounds.right - 12, bounds.top + 39));
    await tester.pump();
    expect(find.textContaining('50 mg/dL'), findsOneWidget);
    expect(find.textContaining('\u2022'), findsOneWidget);

    await tester.pumpWidget(chart([100, 200]));
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    expect(find.textContaining('50 mg/dL'), findsNothing);
    expect(find.textContaining('\u2022'), findsNothing);

    bounds = tester.getRect(chartTouchTarget());
    await tester.tapAt(Offset(bounds.right - 12, bounds.top + 39));
    await tester.pump();
    expect(tester.takeException(), isNull);
    expect(find.textContaining('200 mg/dL'), findsOneWidget);
    expect(find.textContaining('\u2022'), findsOneWidget);
  });
}

Widget _app(
  GetTrendsResponse data, {
  Locale locale = const Locale('en'),
  _Repo? repository,
}) {
  final router = GoRouter(
    initialLocation: AppRoutes.trends,
    observers: [appRouteObserver],
    routes: [
      GoRoute(path: AppRoutes.trends, builder: (_, _) => const TrendsPage()),
      GoRoute(
        path: AppRoutes.dashboard,
        builder: (_, _) => const Scaffold(body: Text('Dashboard destination')),
      ),
      GoRoute(
        path: AppRoutes.trendDetailsPath,
        builder: (_, state) =>
            TrendDetailsPage(trendId: state.pathParameters['trendId']!),
      ),
      GoRoute(
        path: AppRoutes.reportDetailsPath,
        builder: (_, _) => const Scaffold(body: Text('Report destination')),
      ),
      GoRoute(
        path: AppRoutes.reportsUpload,
        builder: (_, _) => const Scaffold(body: Text('Upload destination')),
      ),
    ],
  );
  return ProviderScope(
    overrides: [
      trendsUserIdProvider.overrideWith((ref) => 'test-user'),
      trendsRepositoryProvider.overrideWithValue(repository ?? _Repo(data)),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncData(false),
      ),
    ],
    child: MaterialApp.router(
      routerConfig: router,
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

GetTrendsResponse _data() {
  final points = [
    TrendPoint(
      value: 112,
      unit: 'mg/dL',
      recordedDate: DateTime(2026, 1, 1),
      sourceType: 'MEDICAL_REPORT',
      sourceId: 'rep_1',
      flag: null,
      quality: null,
    ),
    TrendPoint(
      value: 118,
      unit: 'mg/dL',
      recordedDate: DateTime(2026, 2, 1),
      sourceType: 'MEDICAL_REPORT',
      sourceId: 'rep_2',
      flag: 'HIGH',
      quality: null,
    ),
  ];
  return GetTrendsResponse(
    biomarkerTrends: [
      _trend('biomarker:LDL', 'BIOMARKER', TrendDirection.unknown, points),
    ],
    sensorTrends: [
      _trend('sensor:heartRate', 'SENSOR', TrendDirection.stable, points),
    ],
    healthScoreTrend: _trend(
      'health-score:overall',
      'HEALTH_SCORE',
      TrendDirection.increasing,
      points,
    ),
    generatedAt: DateTime.utc(2026, 10, 12),
  );
}

Trend _trend(
  String id,
  String category,
  TrendDirection direction,
  List<TrendPoint> points,
) => Trend(
  trendId: id,
  category: category,
  name: id,
  code: id,
  unit: points.first.unit,
  direction: direction,
  points: points,
  summary: const TrendSummary(
    title: 'Backend title',
    message: 'Backend LDL summary',
  ),
);

class _Repo implements TrendsRepository {
  _Repo(this.data);
  final GetTrendsResponse data;
  int calls = 0;
  @override
  Future<GetTrendsResponse> getTrends() async {
    calls++;
    return data;
  }
}
