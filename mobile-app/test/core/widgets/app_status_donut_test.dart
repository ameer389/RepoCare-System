import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_status_donut.dart';

import 'widget_test_harness.dart';

void main() {
  const normal = AppStatusDonutSegment(value: 3, color: AppColors.normal);
  const high = AppStatusDonutSegment(value: 2, color: AppColors.high);
  const low = AppStatusDonutSegment(value: 1, color: AppColors.low);
  const fullTurn = math.pi * 2;
  const gap = AppStatusDonut.gapRadians;

  List<AppDonutArc> arcs(List<AppStatusDonutSegment> segments, int total) =>
      AppStatusDonutPainter.arcsFor(
        segments: segments,
        total: total,
        trackColor: AppColors.neutralTint,
      );

  group('AppStatusDonutPainter.arcsFor', () {
    test('segments are proportional and separated by small gaps', () {
      final result = arcs([normal, high, low], 6);

      expect(result.map((a) => a.color), [
        AppColors.normal,
        AppColors.high,
        AppColors.low,
      ]);
      expect(result[0].sweep, closeTo(fullTurn * 3 / 6 - gap, 1e-9));
      expect(result[1].sweep, closeTo(fullTurn * 2 / 6 - gap, 1e-9));
      expect(result[2].sweep, closeTo(fullTurn * 1 / 6 - gap, 1e-9));
      // Starts at the top (half a gap in) and runs clockwise.
      expect(result[0].start, closeTo(gap / 2, 1e-9));
      expect(result[1].start, closeTo(fullTurn * 3 / 6 + gap / 2, 1e-9));
      expect(result[2].start, closeTo(fullTurn * 5 / 6 + gap / 2, 1e-9));
    });

    test('zero-value segments are skipped', () {
      final result = arcs([
        normal,
        const AppStatusDonutSegment(value: 0, color: AppColors.high),
        low,
      ], 4);
      expect(result.map((a) => a.color), [AppColors.normal, AppColors.low]);
    });

    test('a single segment fills the ring without a gap', () {
      final result = arcs([normal], 3);
      expect(result, hasLength(1));
      expect(result.single.sweep, closeTo(fullTurn, 1e-9));
      expect(result.single.start, 0);
    });

    test('a shortfall to the total is drawn in the track colour', () {
      final result = arcs([normal], 4);
      expect(result.map((a) => a.color), [
        AppColors.normal,
        AppColors.neutralTint,
      ]);
      expect(result[0].sweep, closeTo(fullTurn * 3 / 4 - gap, 1e-9));
      expect(result[1].sweep, closeTo(fullTurn * 1 / 4 - gap, 1e-9));
    });

    test('nothing to draw → no arcs (full track)', () {
      expect(arcs(const [], 0), isEmpty);
      expect(arcs(const [], 5), isEmpty);
      expect(
        arcs(const [AppStatusDonutSegment(value: 0, color: Colors.red)], 2),
        isEmpty,
      );
    });

    test('the total never shrinks below the segment sum', () {
      final result = arcs([normal, high], 1);
      final covered = result.fold<double>(0, (sum, a) => sum + a.sweep);
      expect(covered + 2 * gap, closeTo(fullTurn, 1e-9));
    });
  });

  for (final direction in bothDirections) {
    testWidgets('renders the total, the label and stays a fixed size '
        '(${direction.name})', (tester) async {
      await pumpComponent(
        tester,
        const Center(
          child: AppStatusDonut(
            segments: [normal, high, low],
            total: 6,
            label: 'results',
            semanticLabel: '6 results',
          ),
        ),
        direction: direction,
      );

      expect(find.text('6'), findsOneWidget);
      expect(find.text('results'), findsOneWidget);
      expect(
        tester.getSize(find.byKey(const ValueKey('app-status-donut-paint'))),
        const Size(92, 92),
      );
      final painter =
          tester
                  .widget<CustomPaint>(
                    find.byKey(const ValueKey('app-status-donut-paint')),
                  )
                  .painter!
              as AppStatusDonutPainter;
      expect(painter.strokeWidth, AppStatusDonut.defaultStrokeWidth);
      expect(painter.arcs, hasLength(3));
      expect(find.bySemanticsLabel('6 results'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });
  }
}
