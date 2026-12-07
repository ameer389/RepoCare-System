import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/models/glucose_comparison_models.dart';
import 'package:mobile/features/devices/presentation/controllers/glucose_comparison_controller.dart';
import 'package:mobile/features/devices/presentation/providers/glucose_data_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';

import '../glucose_data_fakes.dart';

// Synthetic values only.
void main() {
  group('GlucoseComparison.fromJson', () {
    test('reads both periods, A-minus-B deltas and typed notes', () {
      final c = GlucoseComparison.fromJson(syntheticPeriodComparisonJson())!;

      expect(c.compared, isTrue);
      expect(c.limited, isTrue);
      expect(c.a.label, 'A');
      expect(c.a.startDate, DateTime(2026, 11, 23));
      expect(c.b.endDate, DateTime(2026, 11, 22));
      expect(c.a.metrics!.tirPercent, 68);
      expect(c.deltas!.tirPp, 8);
      expect(c.deltas!.gmiPp, isNull);
      expect(c.changes.map((n) => n.code), ['TIR_ROSE', 'TBR_ROSE']);
      expect(c.limitations.map((n) => n.code), ['NOT_REPRESENTATIVE']);
    });

    test('no common source keeps the dates and has no metrics or deltas', () {
      final c = GlucoseComparison.fromJson(
        syntheticPeriodComparisonJson(compared: false),
      )!;

      expect(c.compared, isFalse);
      expect(c.a.metrics, isNull);
      expect(c.deltas, isNull);
      expect(c.a.startDate, DateTime(2026, 11, 23));
    });

    test('a "compared" response without metrics is rejected, never shown', () {
      final json = syntheticPeriodComparisonJson();
      (json['b'] as Map<String, dynamic>).remove('metrics');
      expect(GlucoseComparison.fromJson(json), isNull);
      expect(GlucoseComparison.fromJson(const {'status': 'COMPARED'}), isNull);
    });

    test('a request sends dates only in custom mode and never a source id '
        'with AUTO', () {
      const automatic = GlucoseComparisonRequest(
        days: 7,
        timeZone: 'Asia/Riyadh',
      );
      expect(automatic.toQuery(), {
        'days': 7,
        'timeZone': 'Asia/Riyadh',
        'source': 'AUTO',
      });
      final custom = GlucoseComparisonRequest(
        days: 14,
        timeZone: 'Asia/Riyadh',
        aStart: DateTime(2026, 11, 1),
        bStart: DateTime(2026, 6, 3),
        source: 'CARELINK_CSV',
        sourceId: 'd000',
      );
      expect(custom.toQuery(), {
        'days': 14,
        'timeZone': 'Asia/Riyadh',
        'source': 'CARELINK_CSV',
        'aStartDate': '2026-11-01',
        'bStartDate': '2026-06-03',
        'sourceId': 'd000',
      });
      expect(
        custom,
        GlucoseComparisonRequest(
          days: 14,
          timeZone: 'Asia/Riyadh',
          aStart: DateTime(2026, 11, 1),
          bStart: DateTime(2026, 6, 3),
          source: 'CARELINK_CSV',
          sourceId: 'd000',
        ),
      );
    });
  });

  group('ComparisonSelection', () {
    final today = DateTime(2026, 12, 1);

    test('custom periods are checked for missing dates, the future and '
        'overlap; adjacent periods are fine', () {
      const none = ComparisonSelection(custom: true);
      expect(none.problem(today), ComparisonProblem.missingDates);

      ComparisonSelection pick(DateTime a, DateTime b) =>
          ComparisonSelection(custom: true, aStart: a, bStart: b);
      expect(
        pick(DateTime(2026, 11, 26), DateTime(2026, 11, 1)).problem(today),
        ComparisonProblem.aInFuture,
      );
      expect(
        pick(DateTime(2026, 11, 1), DateTime(2026, 11, 26)).problem(today),
        ComparisonProblem.bInFuture,
      );
      expect(
        pick(DateTime(2026, 11, 10), DateTime(2026, 11, 4)).problem(today),
        ComparisonProblem.overlap,
      );
      final adjacent = pick(DateTime(2026, 11, 25), DateTime(2026, 11, 18));
      expect(adjacent.problem(today), isNull);
      expect(adjacent.aEnd, DateTime(2026, 12, 1));
      expect(adjacent.request('Asia/Riyadh', today)!.custom, isTrue);
    });

    test('a longer period moves a start that would end after today back to '
        'the last valid start', () {
      final container = ProviderContainer(
        overrides: [nightscoutUserIdProvider.overrideWith((ref) => 'u')],
      );
      addTearDown(container.dispose);
      final controller = container.read(comparisonSelectionProvider.notifier);
      controller.setCustom(true, today);
      expect(
        container.read(comparisonSelectionProvider).aStart,
        DateTime(2026, 11, 25),
      );

      controller.selectDays(30, today);
      final selection = container.read(comparisonSelectionProvider);
      expect(selection.aStart, DateTime(2026, 11, 2));
      expect(selection.aEnd, today);
      // Both starts now end after today; both move to 2 Nov and overlap,
      // which is reported rather than silently shifted further.
      expect(selection.bStart, DateTime(2026, 11, 2));
      expect(selection.problem(today), ComparisonProblem.overlap);
    });
  });
}
