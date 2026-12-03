import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/app_empty_state.dart';
import 'package:mobile/core/widgets/app_icon_tile.dart';
import 'package:mobile/core/widgets/app_sparkline.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';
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
      now: now,
    );
  }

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

  testWidgets('missing metrics show "—" without a unit', (tester) async {
    await pumpDashboardSection(
      tester,
      card(values: [reading('heartRate', 75, 'bpm')]),
    );
    expect(metric(tester, 'spo2'), bidiValueUnit('—', null));
    expect(metric(tester, 'bodyTemperature'), bidiValueUnit('—', null));
  });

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
