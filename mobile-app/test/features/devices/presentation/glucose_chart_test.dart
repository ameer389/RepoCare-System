import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/models/glucose_models.dart';
import 'package:mobile/features/devices/presentation/widgets/glucose_chart.dart';
import 'package:mobile/l10n/app_localizations.dart';

// The glucose chart is provider-neutral and kept for the Glucose Insights screens.
void main() {
  final now = DateTime.utc(2026, 11, 22, 12);

  GlucoseReading at(int minute, double value) => GlucoseReading(
    recordedAt: now
        .subtract(const Duration(hours: 3))
        .add(Duration(minutes: minute)),
    value: value,
  );

  GlucoseHistory history(List<GlucoseReading> readings) => GlucoseHistory(
    period: GlucosePeriod.hours3,
    from: now.subtract(const Duration(hours: 3)),
    to: now,
    readings: readings,
    statistics: GlucoseStatistics(count: readings.length),
  );

  Widget app(GlucoseHistory data, {Locale locale = const Locale('en')}) {
    return MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: Scaffold(
        body: SizedBox(
          width: 360,
          child: GlucoseChart(history: data, now: now),
        ),
      ),
    );
  }

  group('chart gaps', () {
    test('readings further apart than 15 minutes are not joined', () {
      final segments = glucoseSegments([
        at(0, 100),
        at(5, 100),
        at(10, 100),
        at(40, 100),
        at(45, 100),
        at(90, 100),
      ]);
      expect(segments.map((s) => s.length), [3, 2, 1]);
    });

    test('exactly 15 minutes apart is still one line', () {
      expect(glucoseSegments([at(0, 100), at(15, 100)]), hasLength(1));
      expect(glucoseSegments([at(0, 100), at(16, 100)]), hasLength(2));
      expect(glucoseSegments(const []), isEmpty);
    });
  });

  testWidgets('tapping the chart shows the nearest real reading', (
    tester,
  ) async {
    await tester.pumpWidget(
      app(history([at(0, 110), at(90, 140), at(175, 180)])),
    );

    expect(find.byKey(const ValueKey('glucose-chart-selection')), findsNothing);
    final chart = find.byKey(const ValueKey('glucose-chart'));
    await tester.tapAt(tester.getTopRight(chart) + const Offset(-10, 50));
    await tester.pump();

    expect(
      find.byKey(const ValueKey('glucose-chart-selection')),
      findsOneWidget,
    );
    expect(find.textContaining('180 mg/dL'), findsOneWidget);
  });

  testWidgets('an empty history renders without a selection', (tester) async {
    await tester.pumpWidget(app(history(const [])));
    final chart = find.byKey(const ValueKey('glucose-chart'));
    expect(chart, findsOneWidget);

    await tester.tap(chart);
    await tester.pump();
    expect(find.byKey(const ValueKey('glucose-chart-selection')), findsNothing);
    expect(tester.takeException(), isNull);
  });

  testWidgets('renders in Arabic', (tester) async {
    await tester.pumpWidget(
      app(history([at(0, 110), at(30, 125)]), locale: const Locale('ar')),
    );
    expect(find.byKey(const ValueKey('glucose-chart')), findsOneWidget);
    expect(tester.takeException(), isNull);
  });
}
