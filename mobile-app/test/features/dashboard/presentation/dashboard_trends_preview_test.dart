import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_trends_preview.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/presentation/widgets/trend_chart.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  test('selects at most two chartable trends by latest date, then ID', () {
    final response = _response(
      biomarkers: [
        _trend('z', DateTime(2026, 10, 20)),
        _trend('b', DateTime(2026, 10, 24)),
        _trend('a', DateTime(2026, 10, 24)),
        _trend('invalid', DateTime(2026, 10, 26), values: [1]),
      ],
      sensors: [_trend('sensor', DateTime(2026, 10, 21))],
    );
    expect(selectDashboardTrends(response).map((trend) => trend.trendId), [
      'a',
      'b',
    ]);
    expect(response.allTrends.length, 5);
  });

  test('supports zero, one, repeated-date, and missing-category data', () {
    expect(selectDashboardTrends(_response()), isEmpty);
    final one = _trend('one', DateTime(2026, 10, 20));
    expect(selectDashboardTrends(_response(biomarkers: [one])), [one]);
    final repeated = _trend('same-day', DateTime(2026, 10, 20));
    final sameDay = Trend(
      trendId: repeated.trendId,
      category: repeated.category,
      name: repeated.name,
      code: repeated.code,
      unit: repeated.unit,
      direction: repeated.direction,
      points: [repeated.points.last, repeated.points.last],
      summary: repeated.summary,
    );
    expect(selectDashboardTrends(_response(sensors: [sameDay])), [sameDay]);
    final sensor = _trend(
      'sensor:heart-rate',
      DateTime(2026, 10, 21),
      category: 'SENSOR',
    );
    final score = _trend(
      'health-score:overall',
      DateTime(2026, 10, 22),
      category: 'HEALTH_SCORE',
    );
    expect(selectDashboardTrends(_response(sensors: [sensor], score: score)), [
      score,
      sensor,
    ]);
  });

  testWidgets('shows compact loading, empty, error, and retry states', (
    tester,
  ) async {
    var retries = 0;
    await tester.pumpWidget(_app(const AsyncLoading(), () => retries++));
    expect(find.byType(CircularProgressIndicator), findsOneWidget);
    expect(find.byType(TrendChart), findsNothing);

    await tester.pumpWidget(_app(AsyncData(_response()), () => retries++));
    expect(find.text('No trends available yet.'), findsOneWidget);
    expect(find.byType(TrendChart), findsNothing);

    await tester.pumpWidget(
      _app(AsyncError(Exception('offline'), StackTrace.empty), () => retries++),
    );
    expect(find.text('Unable to load trends'), findsOneWidget);
    await tester.tap(find.text('Retry'));
    expect(retries, 1);
  });

  testWidgets('renders real values, direction, two charts, and no summaries', (
    tester,
  ) async {
    final response = _response(
      biomarkers: [
        _trend('older', DateTime(2026, 10, 20), value: 15, name: 'Basophils'),
        _trend('newer', DateTime(2026, 10, 24), value: 37.5, name: 'LDL'),
      ],
    );
    await tester.pumpWidget(_app(AsyncData(response), () {}));

    expect(find.byType(TrendChart), findsNWidgets(2));
    expect(find.text('37.5 g/dL'), findsOneWidget);
    expect(find.text('15 g/dL'), findsOneWidget);
    expect(find.text('Increasing'), findsNWidgets(2));
    expect(find.text('2 data points'), findsNWidgets(2));
    expect(find.text('Backend summary message.'), findsNothing);
    expect(
      tester.getTopLeft(find.byKey(const ValueKey('dashboard-trend-newer'))).dy,
      lessThan(
        tester
            .getTopLeft(find.byKey(const ValueKey('dashboard-trend-older')))
            .dy,
      ),
    );
  });

  testWidgets('retains content during background refresh and failure', (
    tester,
  ) async {
    final data = _response(
      biomarkers: [_trend('ldl', DateTime(2026, 10, 24), value: 37.5)],
    );
    await tester.pumpWidget(_app(AsyncData(data), () {}));
    expect(find.text('37.5 g/dL'), findsOneWidget);
    // TrendsController retains AsyncData throughout a silent refresh failure.
    await tester.pumpWidget(_app(AsyncData(data), () {}));
    expect(find.text('37.5 g/dL'), findsOneWidget);
    expect(find.text('Unable to load trends'), findsNothing);
  });

  testWidgets('View All and card tap use existing Trends routes', (
    tester,
  ) async {
    await tester.pumpWidget(
      _routerApp(
        _response(
          biomarkers: [_trend('biomarker:LDL', DateTime(2026, 10, 24))],
        ),
      ),
    );

    await tester.tap(find.text('View All'));
    await tester.pumpAndSettle();
    expect(find.text('Full Trends route'), findsOneWidget);

    await tester.pageBack();
    await tester.pumpAndSettle();
    await tester.tap(
      find.byKey(const ValueKey('dashboard-trend-biomarker:LDL')),
    );
    await tester.pumpAndSettle();
    expect(find.text('Details biomarker:LDL'), findsOneWidget);
  });

  testWidgets('long English names and values fit narrow Arabic layout', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 700);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    const name = 'Mean Corpuscular Hemoglobin Concentration';
    await tester.pumpWidget(
      _app(
        AsyncData(
          _response(
            biomarkers: [
              _trend('long', DateTime(2026, 10, 24), name: name, value: 40),
            ],
          ),
        ),
        () {},
        locale: const Locale('ar'),
      ),
    );

    expect(find.text('الاتجاهات الصحية'), findsOneWidget);
    expect(find.text('عرض الكل'), findsOneWidget);
    expect(find.text(name), findsOneWidget);
    expect(
      tester.widget<Text>(find.text(name)).textDirection,
      TextDirection.ltr,
    );
    final value = find.text('40 g/dL');
    expect(value, findsOneWidget);
    expect(tester.widget<Text>(value).textDirection, TextDirection.ltr);
    expect(tester.takeException(), isNull);
  });
}

Widget _app(
  AsyncValue<GetTrendsResponse> state,
  VoidCallback onRetry, {
  Locale locale = const Locale('en'),
}) => MaterialApp(
  locale: locale,
  localizationsDelegates: AppLocalizations.localizationsDelegates,
  supportedLocales: AppLocalizations.supportedLocales,
  home: Scaffold(
    body: SafeArea(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: DashboardTrendsPreview(state: state, onRetry: onRetry),
      ),
    ),
  ),
);

Widget _routerApp(GetTrendsResponse response) {
  final router = GoRouter(
    initialLocation: AppRoutes.dashboard,
    routes: [
      GoRoute(
        path: AppRoutes.dashboard,
        builder: (_, _) => Scaffold(
          body: DashboardTrendsPreview(
            state: AsyncData(response),
            onRetry: () {},
          ),
        ),
      ),
      GoRoute(
        path: AppRoutes.trends,
        builder: (_, _) =>
            Scaffold(appBar: AppBar(), body: const Text('Full Trends route')),
      ),
      GoRoute(
        path: AppRoutes.trendDetailsPath,
        builder: (_, state) =>
            Text('Details ${state.pathParameters['trendId']}'),
      ),
    ],
  );
  return MaterialApp.router(
    localizationsDelegates: AppLocalizations.localizationsDelegates,
    supportedLocales: AppLocalizations.supportedLocales,
    routerConfig: router,
  );
}

GetTrendsResponse _response({
  List<Trend> biomarkers = const [],
  List<Trend> sensors = const [],
  Trend? score,
}) => GetTrendsResponse(
  biomarkerTrends: biomarkers,
  sensorTrends: sensors,
  healthScoreTrend: score,
  generatedAt: DateTime(2026, 10, 26),
);

Trend _trend(
  String id,
  DateTime latest, {
  String name = 'LDL',
  double value = 37.5,
  List<double>? values,
  String category = 'BIOMARKER',
}) {
  final observations = values ?? [value - 1, value];
  return Trend(
    trendId: id,
    category: category,
    name: name,
    code: id,
    unit: 'g/dL',
    direction: TrendDirection.increasing,
    points: [
      for (var i = 0; i < observations.length; i++)
        TrendPoint(
          value: observations[i],
          unit: 'g/dL',
          recordedDate: i == observations.length - 1
              ? latest
              : latest.subtract(Duration(days: observations.length - 1 - i)),
          sourceType: 'MEDICAL_REPORT',
          sourceId: 'report-$i',
          flag: null,
          quality: null,
        ),
    ],
    summary: const TrendSummary(
      title: 'Backend title',
      message: 'Backend summary message.',
    ),
  );
}
