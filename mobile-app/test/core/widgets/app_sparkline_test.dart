import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/app_sparkline.dart';

import 'widget_test_harness.dart';

void main() {
  group('mode resolution', () {
    test('1 point → single dot', () {
      expect(AppSparkline.resolveMode(1, null), AppSparklineMode.dotsOnly);
      expect(
        AppSparkline.resolveMode(1, AppSparklineMode.line),
        AppSparklineMode.dotsOnly,
      );
    });

    test('2 points → dashed, never a solid line', () {
      expect(AppSparkline.resolveMode(2, null), AppSparklineMode.dashed);
      expect(
        AppSparkline.resolveMode(2, AppSparklineMode.line),
        AppSparklineMode.dashed,
      );
    });

    test('≥3 points → line unless dotsOnly is requested', () {
      expect(AppSparkline.resolveMode(3, null), AppSparklineMode.line);
      expect(AppSparkline.resolveMode(7, null), AppSparklineMode.line);
      expect(
        AppSparkline.resolveMode(3, AppSparklineMode.dotsOnly),
        AppSparklineMode.dotsOnly,
      );
    });
  });

  group('point layout', () {
    const size = Size(140, 36);

    AppSparklinePainter painter(List<double> values) => AppSparklinePainter(
      values: values,
      color: Colors.red,
      mode: AppSparkline.resolveMode(values.length, null),
    );

    test('1 point is centred, so no line can be drawn', () {
      final points = painter([42]).pointsFor(size);
      expect(points, [const Offset(70, 18)]);
    });

    test('2 points sit at different x (never a vertical line)', () {
      final points = painter([97, 98]).pointsFor(size);
      expect(points, hasLength(2));
      expect(points.first.dx, lessThan(points.last.dx));
      // Higher value is drawn higher (smaller y).
      expect(points.last.dy, lessThan(points.first.dy));
    });

    test('≥3 points run oldest→newest left→right', () {
      final points = painter([8, 26, 18]).pointsFor(size);
      expect(points, hasLength(3));
      expect(points[0].dx, lessThan(points[1].dx));
      expect(points[1].dx, lessThan(points[2].dx));
      expect(points[1].dy, lessThan(points[0].dy));
    });

    test('dotsOnly keeps every dot on the centre line', () {
      final points = const AppSparklinePainter(
        values: [44, 41, 46],
        color: Colors.grey,
        mode: AppSparklineMode.dotsOnly,
      ).pointsFor(size);
      expect(points.map((p) => p.dy).toSet(), {18});
    });

    test('near-flat series stays nearly flat (12.3 → 12 → 12)', () {
      final points = painter([12.3, 12, 12]).pointsFor(size);
      final drawable = size.height - 2 * (3.5 + 2.2);
      expect(points[1].dy - points[0].dy, lessThan(drawable * 0.25));
      expect(points[1].dy, points[2].dy);
    });

    test('a clear rise uses most of the height (10.9 → 14.3 → 15 → 15)', () {
      final points = painter([10.9, 14.3, 15, 15]).pointsFor(size);
      final drawable = size.height - 2 * (3.5 + 2.2);
      expect(points[0].dy - points[2].dy, greaterThan(drawable * 0.65));
      expect(points[1].dy, lessThan(points[0].dy));
    });

    test('dot colours are used per dot and repaint on change', () {
      const a = AppSparklinePainter(
        values: [1, 2, 3],
        color: Colors.blue,
        mode: AppSparklineMode.line,
      );
      const b = AppSparklinePainter(
        values: [1, 2, 3],
        color: Colors.blue,
        mode: AppSparklineMode.line,
        dotColors: [Colors.red, Colors.green, Colors.amber],
      );
      expect(b.shouldRepaint(a), isTrue);
      expect(b.shouldRepaint(b), isFalse);
    });

    test('flat series is drawn on the centre line', () {
      final points = painter([5, 5, 5]).pointsFor(size);
      expect(points.map((p) => p.dy).toSet(), {18});
    });
  });

  for (final direction in bothDirections) {
    testWidgets('renders 1, 2 and ≥3 points in ${direction.name}', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        const Column(
          children: [
            AppSparkline(values: [1], color: Colors.red),
            AppSparkline(values: [1, 2], color: Colors.red),
            AppSparkline(values: [1, 3, 2], color: Colors.red, fill: true),
            AppSparkline(values: [], color: Colors.red),
          ],
        ),
        direction: direction,
      );
      expect(tester.takeException(), isNull);

      final modes = tester
          .widgetList<AppSparkline>(find.byType(AppSparkline))
          .map((w) => w.effectiveMode)
          .toList();
      expect(modes.take(3), [
        AppSparklineMode.dotsOnly,
        AppSparklineMode.dashed,
        AppSparklineMode.line,
      ]);
    });
  }
}
