import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/app_sparkline.dart';
import 'package:mobile/core/widgets/app_trend_chart.dart';

import 'widget_test_harness.dart';

List<AppTrendChartPoint> pts(List<double> values, {List<DateTime?>? dates}) => [
  for (var i = 0; i < values.length; i++)
    AppTrendChartPoint(value: values[i], date: dates?[i], color: Colors.red),
];

void main() {
  group('geometry', () {
    const size = Size(300, 120);

    test('one point is centred', () {
      final g = AppTrendChartGeometry(points: pts([5]), size: size);
      expect(g.offsets().single, g.plotRect.center);
    });

    test('oldest → newest runs left → right; higher is higher', () {
      final g = AppTrendChartGeometry(points: pts([10, 30, 20]), size: size);
      final o = g.offsets();
      expect(o[0].dx, lessThan(o[1].dx));
      expect(o[1].dx, lessThan(o[2].dx));
      expect(o[1].dy, lessThan(o[0].dy));
      expect(o[0].dx, g.plotRect.left);
      expect(o[2].dx, g.plotRect.right);
    });

    test('x follows dates, but repeated dates never stack vertically', () {
      final day = DateTime(2026, 1, 1);
      final byDate = AppTrendChartGeometry(
        points: pts(
          [1, 2, 3],
          dates: [
            day,
            day.add(const Duration(days: 1)),
            day.add(const Duration(days: 4)),
          ],
        ),
        size: size,
      );
      expect(byDate.usesDates, isTrue);
      final o = byDate.offsets();
      expect(o[1].dx - o[0].dx, lessThan(o[2].dx - o[1].dx));

      final sameDay = AppTrendChartGeometry(
        points: pts([1, 2], dates: [day, day]),
        size: size,
      );
      expect(sameDay.usesDates, isFalse);
      final s = sameDay.offsets();
      expect(s[0].dx, isNot(s[1].dx));
    });

    test('near-flat data looks flat; a clear rise does not', () {
      final flat = AppTrendChartGeometry(
        points: pts([12.3, 12, 12]),
        size: size,
      );
      final f = flat.offsets();
      expect(f[1].dy - f[0].dy, lessThan(flat.plotRect.height * 0.25));
      expect(f[1].dy, f[2].dy);

      final rise = AppTrendChartGeometry(
        points: pts([10.9, 14.3, 15, 15]),
        size: size,
      );
      final r = rise.offsets();
      expect(r[0].dy - r[2].dy, greaterThan(rise.plotRect.height * 0.65));
      // Centred on the data: the same margin above and below.
      expect(
        r[2].dy - rise.plotRect.top,
        closeTo(rise.plotRect.bottom - r[0].dy, 1e-6),
      );
    });

    test('grid lines sit on the highest, middle and lowest value', () {
      final g = AppTrendChartGeometry(points: pts([10, 20]), size: size);
      expect(g.gridLines(), {g.yFor(20), g.yFor(15), g.yFor(10)});
      final flat = AppTrendChartGeometry(points: pts([4, 4]), size: size);
      expect(flat.gridLines(), hasLength(1));
    });

    test('flat series sits on the middle line', () {
      final g = AppTrendChartGeometry(points: pts([4, 4, 4]), size: size);
      expect(g.offsets().map((o) => o.dy).toSet(), {g.plotRect.center.dy});
    });

    test('nearest index by x', () {
      final g = AppTrendChartGeometry(points: pts([1, 2, 3]), size: size);
      expect(g.nearestIndex(0), 0);
      expect(g.nearestIndex(size.width / 2), 1);
      expect(g.nearestIndex(size.width), 2);
    });
  });

  group('painter', () {
    test('never draws a line for one point or line none', () {
      AppTrendChartPainter painter(int count, AppTrendChartLine line) =>
          AppTrendChartPainter(
            points: pts([for (var i = 0; i < count; i++) i.toDouble()]),
            padding: EdgeInsets.zero,
            lineColor: Colors.blue,
            line: line,
            fill: true,
            onDark: false,
            showGrid: false,
          );
      expect(painter(1, AppTrendChartLine.solid).drawsLine, isFalse);
      expect(painter(3, AppTrendChartLine.none).drawsLine, isFalse);
      expect(painter(2, AppTrendChartLine.dashed).drawsLine, isTrue);
      expect(painter(3, AppTrendChartLine.solid).drawsLine, isTrue);
    });
  });

  for (final direction in bothDirections) {
    group('widget (${direction.name})', () {
      testWidgets('first and last value tags; min / max labels', (
        tester,
      ) async {
        await pumpComponent(
          tester,
          const SizedBox(
            width: 320,
            child: AppTrendChart(
              points: [
                AppTrendChartPoint(value: 10, color: Colors.red),
                AppTrendChartPoint(value: 30, color: Colors.red),
                AppTrendChartPoint(value: 20, color: Colors.red),
              ],
              lineColor: Colors.blue,
              height: 200,
              showGrid: true,
              minLabel: '10',
              maxLabel: '30',
              firstValueLabel: '10 mg/dL',
              lastValueLabel: '20 mg/dL',
            ),
          ),
          direction: direction,
        );
        final first = find.byKey(AppTrendChart.firstValueKey);
        final last = find.byKey(AppTrendChart.lastValueKey);
        expect(
          find.descendant(of: first, matching: find.text('10 mg/dL')),
          findsOneWidget,
        );
        expect(
          find.descendant(of: last, matching: find.text('20 mg/dL')),
          findsOneWidget,
        );
        // Time runs left → right in both directions.
        expect(tester.getCenter(first).dx, lessThan(tester.getCenter(last).dx));
        expect(find.byKey(AppTrendChart.minLabelKey), findsOneWidget);
        expect(find.byKey(AppTrendChart.maxLabelKey), findsOneWidget);
        expect(tester.takeException(), isNull);
      });

      testWidgets('single point shows only one tag', (tester) async {
        await pumpComponent(
          tester,
          const SizedBox(
            width: 320,
            child: AppTrendChart(
              points: [AppTrendChartPoint(value: 10, color: Colors.red)],
              lineColor: Colors.blue,
              firstValueLabel: 'first',
              lastValueLabel: 'only',
            ),
          ),
          direction: direction,
        );
        expect(find.byKey(AppTrendChart.firstValueKey), findsNothing);
        expect(find.text('only'), findsOneWidget);
      });

      testWidgets('tap and drag select a point and show its tooltip', (
        tester,
      ) async {
        await pumpComponent(
          tester,
          SizedBox(
            width: 320,
            child: AppTrendChart(
              points: pts([10, 20, 30]),
              lineColor: Colors.blue,
              height: 200,
              tooltipText: (i) => 'point $i',
            ),
          ),
          direction: direction,
        );
        expect(find.byKey(AppTrendChart.tooltipKey), findsNothing);
        final rect = tester.getRect(find.byKey(AppTrendChart.paintKey));
        await tester.tapAt(Offset(rect.left + 5, rect.center.dy));
        await tester.pumpAndSettle();
        expect(find.text('point 0'), findsOneWidget);
        await tester.dragFrom(
          Offset(rect.left + 20, rect.center.dy),
          Offset(rect.width, 0),
        );
        await tester.pumpAndSettle();
        expect(find.text('point 2'), findsOneWidget);
        expect(find.text('point 0'), findsNothing);
      });
    });
  }

  testWidgets('not interactive without tooltip text', (tester) async {
    await pumpComponent(
      tester,
      SizedBox(
        width: 320,
        child: AppTrendChart(points: pts([1, 2]), lineColor: Colors.blue),
      ),
    );
    await tester.tap(find.byKey(AppTrendChart.paintKey));
    await tester.pump();
    expect(find.byKey(AppTrendChart.tooltipKey), findsNothing);
  });

  testWidgets('selection resets when points change', (tester) async {
    Widget chart(List<double> values) => SizedBox(
      width: 320,
      child: AppTrendChart(
        points: pts(values),
        lineColor: Colors.blue,
        tooltipText: (i) => 'value ${values[i]}',
      ),
    );
    await pumpComponent(tester, chart([1, 2, 3]));
    final rect = tester.getRect(find.byKey(AppTrendChart.paintKey));
    await tester.tapAt(Offset(rect.right - 5, rect.center.dy));
    await tester.pumpAndSettle();
    expect(find.text('value 3.0'), findsOneWidget);
    await pumpComponent(tester, chart([4, 5]));
    await tester.pumpAndSettle();
    expect(find.byKey(AppTrendChart.tooltipKey), findsNothing);
  });

  testWidgets('tooltip appears without animation when motion is reduced', (
    tester,
  ) async {
    await tester.pumpWidget(
      MediaQuery(
        data: const MediaQueryData(disableAnimations: true),
        child: Directionality(
          textDirection: TextDirection.ltr,
          child: Center(
            child: SizedBox(
              width: 300,
              child: AppTrendChart(
                points: pts([1, 2]),
                lineColor: Colors.blue,
                tooltipText: (i) => 'tip $i',
              ),
            ),
          ),
        ),
      ),
    );
    final rect = tester.getRect(find.byKey(AppTrendChart.paintKey));
    await tester.tapAt(Offset(rect.left + 2, rect.center.dy));
    await tester.pump();
    expect(tester.hasRunningAnimations, isFalse);
    expect(find.text('tip 0'), findsOneWidget);
  });

  testWidgets('legend renders its items', (tester) async {
    await pumpComponent(
      tester,
      const AppChartLegend(
        items: [
          AppChartLegendItem(color: Colors.green, label: 'In range'),
          AppChartLegendItem(color: Colors.red, label: 'High'),
        ],
      ),
    );
    expect(find.text('In range'), findsOneWidget);
    expect(find.text('High'), findsOneWidget);
  });

  group('AppSparkline.lastDotColor', () {
    test('is passed to the painter and repaints on change', () {
      const a = AppSparklinePainter(
        values: [1, 2, 3],
        color: Colors.blue,
        mode: AppSparklineMode.line,
      );
      const b = AppSparklinePainter(
        values: [1, 2, 3],
        color: Colors.blue,
        mode: AppSparklineMode.line,
        lastDotColor: Colors.red,
      );
      expect(b.shouldRepaint(a), isTrue);
    });

    testWidgets('renders with a filled last dot', (tester) async {
      await pumpComponent(
        tester,
        const AppSparkline(
          values: [1, 2, 3],
          color: Colors.blue,
          lastDotColor: Colors.red,
        ),
      );
      final paint = tester.widget<CustomPaint>(
        find.byKey(const ValueKey('app-sparkline-paint')),
      );
      expect((paint.painter! as AppSparklinePainter).lastDotColor, Colors.red);
      expect(tester.takeException(), isNull);
    });
  });
}
