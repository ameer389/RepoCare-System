import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/app_empty_state.dart';
import 'package:mobile/core/widgets/app_icon_tile.dart';
import 'package:mobile/core/widgets/app_sparkline.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';
import 'package:mobile/features/dashboard/domain/dashboard_vitals.dart';
import 'package:mobile/features/devices/data/models/google_health_models.dart';
import 'package:mobile/features/devices/data/models/nightscout_models.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_readings_card.dart';

import 'dashboard_test_support.dart';

void main() {
  final now = DateTime.utc(2026, 11, 20, 12);
  final readings = [
    reading('heartRate', 75, 'bpm'),
    reading('spo2', 98, 'percent'),
    reading('bodyTemperature', 33.5, 'celsius'),
  ];

  Widget card({
    HealthSummaryModel? summary,
    List<SensorReadingModel>? values,
    bool failed = false,
    VoidCallback? onRetry,
    List<double> trend = const [],
    DashboardExternalReadings external = DashboardExternalReadings.none,
    DateTime Function()? clock,
  }) {
    return DashboardReadingsCard(
      summary:
          summary ??
          dashboardSummary(
            connectedDevices: [device()],
            lastSensorSync: now
                .subtract(const Duration(minutes: 5))
                .toIso8601String(),
          ),
      readings: values ?? readings,
      readingsFailed: failed,
      onRetry: onRetry ?? () {},
      heartRateTrend: trend,
      external: external,
      clock: clock ?? () => now,
    );
  }

  // Synthetic Google Health + Nightscout values, all recent at [now].
  final allExternal = DashboardExternalReadings(
    googleHealthLinked: true,
    nightscoutLinked: true,
    heartRateSummaries: [
      HealthSampleSummaryValue(
        start: now.subtract(const Duration(hours: 2)),
        end: now.subtract(const Duration(hours: 1)),
        average: 66.4,
        origin: HealthDataOrigin.wearable,
      ),
    ],
    spo2Days: [
      DailyMetricValue(
        metric: 'spo2',
        date: DateTime(now.year, now.month, now.day),
        value: 96.6,
        origin: HealthDataOrigin.wearable,
      ),
    ],
    sleepSessions: [
      HealthSessionValue(
        sessionType: 'SLEEP',
        startTime: now.subtract(const Duration(hours: 11, minutes: 15)),
        endTime: now.subtract(const Duration(hours: 4)),
        origin: HealthDataOrigin.wearable,
      ),
    ],
    nightscout: NightscoutStatus.fromJson({
      'state': 'SYNCED',
      'latestReading': {
        'recordedAt': now
            .subtract(const Duration(minutes: 3))
            .toIso8601String(),
        'valueMgDl': 128,
      },
    }),
  );

  String detail(String type) =>
      (find
                  .byKey(ValueKey('dashboard-metric-$type-detail'))
                  .evaluate()
                  .single
                  .widget
              as Text)
          .data!;

  String source(String type) =>
      (find
                  .byKey(ValueKey('dashboard-metric-$type-source'))
                  .evaluate()
                  .single
                  .widget
              as Text)
          .data!;

  String metric(WidgetTester tester, String type) => tester
      .widget<BidiValueUnit>(
        find.descendant(
          of: find.byKey(ValueKey('dashboard-metric-$type')),
          matching: find.byType(BidiValueUnit),
        ),
      )
      .plainText;

  for (final locale in const [Locale('en'), Locale('ar')]) {
    testWidgets(
      'metrics render as isolated value+unit (${locale.languageCode})',
      (tester) async {
        await pumpDashboardSection(tester, card(), locale: locale);

        expect(metric(tester, 'heartRate'), bidiValueUnit('75', 'bpm'));
        expect(metric(tester, 'spo2'), bidiValueUnit('98', '%'));
        expect(metric(tester, 'bodyTemperature'), bidiValueUnit('33.5', '°C'));
        // The raw quality value is never shown.
        expect(find.textContaining('VALID'), findsNothing);
        expect(
          find.text(
            locale.languageCode == 'ar' ? 'قبل 5 دقائق' : '5 minutes ago',
          ),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('dashboard-sync-status-on')),
          findsOneWidget,
        );
        expect(tester.takeException(), isNull);
      },
    );
  }

  testWidgets('missing metrics have no tile and no placeholder', (
    tester,
  ) async {
    await pumpDashboardSection(
      tester,
      card(values: [reading('heartRate', 75, 'bpm')]),
    );
    expect(metric(tester, 'heartRate'), bidiValueUnit('75', 'bpm'));
    expect(find.byKey(const ValueKey('dashboard-metric-spo2')), findsNothing);
    expect(
      find.byKey(const ValueKey('dashboard-metric-bodyTemperature')),
      findsNothing,
    );
    expect(find.text('—'), findsNothing);
  });

  testWidgets('suspect or stale band readings are not shown', (tester) async {
    // The SpO₂ reading (2026-11-20T08:00Z) is 30 hours old at this clock.
    await pumpDashboardSection(
      tester,
      DashboardReadingsCard(
        summary: dashboardSummary(connectedDevices: [device()]),
        readings: [
          reading('heartRate', 75, 'bpm', quality: 'SUSPECT'),
          reading('spo2', 98, 'percent'),
        ],
        readingsFailed: false,
        onRetry: () {},
        clock: () => now.add(const Duration(hours: 26)),
      ),
    );
    expect(
      find.byKey(const ValueKey('dashboard-metric-heartRate')),
      findsNothing,
    );
    expect(find.byKey(const ValueKey('dashboard-metric-spo2')), findsNothing);
    expect(
      find.byKey(const ValueKey('dashboard-readings-none-recent')),
      findsOneWidget,
    );
    expect(find.text('No recent readings yet'), findsOneWidget);
  });

  for (final locale in const [Locale('en'), Locale('ar')]) {
    testWidgets('all sources: one tile per metric with its source '
        '(${locale.languageCode})', (tester) async {
      final ar = locale.languageCode == 'ar';
      await pumpDashboardSection(
        tester,
        card(external: allExternal),
        locale: locale,
      );

      // Band heart rate (4 h old) loses to Google Health's newer hour.
      expect(metric(tester, 'heartRate'), bidiValueUnit('66', 'bpm'));
      expect(source('heartRate'), 'Google Health');
      expect(
        detail('heartRate'),
        ar ? 'متوسط الساعة · قبل ساعة واحدة' : 'Hourly average · 1 hour ago',
      );
      // A recent band SpO₂ measurement is kept over the daily average.
      expect(metric(tester, 'spo2'), bidiValueUnit('98', '%'));
      expect(source('spo2'), ar ? 'سوار RepoCare' : 'RepoCare Band');
      expect(detail('spo2'), ar ? 'قبل 4 ساعات' : '4 hours ago');
      expect(metric(tester, 'bodyTemperature'), bidiValueUnit('33.5', '°C'));
      // Sleep: localized duration, never a bidi-isolated number.
      expect(find.text(ar ? 'مدة النوم' : 'Sleep duration'), findsOneWidget);
      expect(find.text(ar ? '7 س 15 د' : '7 h 15 min'), findsOneWidget);
      expect(source('sleep'), 'Google Health');
      expect(detail('sleep'), ar ? 'انتهى قبل 4 ساعات' : 'Ended 4 hours ago');
      // Glucose label (never "Raw Glucose").
      expect(metric(tester, 'glucose'), bidiValueUnit('128', 'mg/dL'));
      expect(find.text(ar ? 'السكر' : 'Glucose'), findsOneWidget);
      expect(source('glucose'), 'Nightscout');
      expect(detail('glucose'), ar ? 'قبل 3 دقائق' : '3 minutes ago');
      expect(find.textContaining('Raw'), findsNothing);
      expect(tester.takeException(), isNull);
    });
  }

  testWidgets('Google Health daily SpO2 is labelled as a daily average', (
    tester,
  ) async {
    await pumpDashboardSection(
      tester,
      card(
        values: const [],
        summary: dashboardSummary(),
        external: DashboardExternalReadings(
          googleHealthLinked: true,
          spo2Days: allExternal.spo2Days,
        ),
      ),
    );
    expect(metric(tester, 'spo2'), bidiValueUnit('97', '%'));
    expect(detail('spo2'), 'Daily average · Today');
    // Only Google Health is linked: no band sync status, no connect row.
    expect(
      find.byKey(const ValueKey('dashboard-readings-empty')),
      findsNothing,
    );
    expect(
      find.byKey(const ValueKey('dashboard-sync-status-off')),
      findsNothing,
    );
  });

  testWidgets('glucose expires on the open card without a refresh', (
    tester,
  ) async {
    var time = now;
    await pumpDashboardSection(
      tester,
      card(values: const [], external: allExternal, clock: () => time),
    );
    final glucose = find.byKey(const ValueKey('dashboard-metric-glucose'));
    expect(glucose, findsOneWidget);

    const elapsed = Duration(minutes: 12, seconds: 1);
    time = time.add(elapsed);
    await tester.pump(elapsed);
    expect(glucose, findsNothing);
    expect(
      find.byKey(const ValueKey('dashboard-metric-sleep')),
      findsOneWidget,
    );
  });

  testWidgets('connected source without readings shows a short note', (
    tester,
  ) async {
    await pumpDashboardSection(
      tester,
      card(
        values: const [],
        summary: dashboardSummary(),
        external: const DashboardExternalReadings(nightscoutLinked: true),
      ),
    );
    expect(
      find.byKey(const ValueKey('dashboard-readings-empty')),
      findsNothing,
    );
    expect(
      find.byKey(const ValueKey('dashboard-readings-none-recent')),
      findsOneWidget,
    );
  });

  testWidgets('band failure keeps the other sources\' tiles', (tester) async {
    await pumpDashboardSection(
      tester,
      card(values: const [], failed: true, external: allExternal),
    );
    expect(find.text('Unable to load latest readings'), findsOneWidget);
    expect(
      find.byKey(const ValueKey('dashboard-metric-glucose')),
      findsOneWidget,
    );
    expect(
      find.byKey(const ValueKey('dashboard-readings-none-recent')),
      findsNothing,
    );
  });

  for (final width in const [320.0, 400.0]) {
    testWidgets('five tiles fit a ${width.toInt()} px screen', (tester) async {
      await pumpDashboardSection(
        tester,
        card(external: allExternal),
        locale: const Locale('ar'),
        surface: Size(width, 1400),
      );
      expect(tester.takeException(), isNull);
      for (final type in const [
        'heartRate',
        'spo2',
        'bodyTemperature',
        'sleep',
        'glucose',
      ]) {
        final rect = tester.getRect(
          find.byKey(ValueKey('dashboard-metric-$type')),
        );
        expect(rect.left, greaterThanOrEqualTo(0));
        expect(rect.right, lessThanOrEqualTo(width));
      }
    });
  }

  testWidgets('disconnected source uses the neutral dot', (tester) async {
    await pumpDashboardSection(
      tester,
      card(
        summary: dashboardSummary(
          connectedDevices: [device(status: 'DISCONNECTED')],
        ),
      ),
    );
    expect(
      find.byKey(const ValueKey('dashboard-sync-status-off')),
      findsOneWidget,
    );
    expect(find.text('Not connected'), findsOneWidget);
  });

  testWidgets('failure keeps the card with an inline retry', (tester) async {
    var retries = 0;
    await pumpDashboardSection(
      tester,
      card(values: const [], failed: true, onRetry: () => retries++),
    );

    expect(
      find.byKey(const ValueKey('dashboard-readings-card')),
      findsOneWidget,
    );
    expect(find.text('Unable to load latest readings'), findsOneWidget);
    await tester.tap(find.text('Retry'));
    expect(retries, 1);
  });

  for (final locale in const [Locale('en'), Locale('ar')]) {
    testWidgets('no device and no readings shows a compact connect row '
        '(${locale.languageCode})', (tester) async {
      final log = await pumpDashboardSection(
        tester,
        card(summary: dashboardSummary(), values: const []),
        locale: locale,
      );
      final rtl = locale.languageCode == 'ar';

      final row = find.byKey(const ValueKey('dashboard-readings-empty'));
      expect(row, findsOneWidget);
      expect(find.byType(AppEmptyState), findsNothing);
      // One row: tile, text and button share a line, the row stays short.
      expect(tester.getSize(row).height, lessThan(64));
      final text = find.text(
        rtl ? 'لا توجد قراءات متصلة بعد' : 'No connected readings yet',
      );
      expect(text, findsOneWidget);
      final tile = tester.getRect(find.byType(AppIconTile));
      final button = tester.getRect(
        find.byKey(const ValueKey('dashboard-readings-connect')),
      );
      final rowRect = tester.getRect(row);
      // Tile at the start edge, button at the end edge.
      if (rtl) {
        expect(tile.right, rowRect.right);
        expect(button.left, rowRect.left);
      } else {
        expect(tile.left, rowRect.left);
        expect(button.right, rowRect.right);
      }
      // The Trends footer link stays.
      expect(
        find.byKey(const ValueKey('dashboard-readings-trends-link')),
        findsOneWidget,
      );
      expect(tester.takeException(), isNull);

      await tester.tap(
        find.byKey(const ValueKey('dashboard-readings-connect')),
      );
      await tester.pumpAndSettle();
      expect(log.last, AppRoutes.devices);
    });
  }

  testWidgets('sparkline uses real trend values and hides below two points', (
    tester,
  ) async {
    await pumpDashboardSection(tester, card(trend: const [70, 74, 72]));
    final sparkline = tester.widget<AppSparkline>(find.byType(AppSparkline));
    expect(sparkline.values, const [70, 74, 72]);
    expect(sparkline.effectiveMode, AppSparklineMode.line);

    await pumpDashboardSection(tester, card(trend: const [70, 74]));
    expect(
      tester.widget<AppSparkline>(find.byType(AppSparkline)).effectiveMode,
      AppSparklineMode.dashed,
    );

    await pumpDashboardSection(tester, card(trend: const [70]));
    expect(find.byType(AppSparkline), findsNothing);
  });

  testWidgets('Trends link opens the Trends route', (tester) async {
    final log = await pumpDashboardSection(tester, card());
    await tester.tap(
      find.byKey(const ValueKey('dashboard-readings-trends-link')),
    );
    await tester.pumpAndSettle();
    expect(log.last, AppRoutes.trends);
  });
}
