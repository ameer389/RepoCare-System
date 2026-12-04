import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_range_bar.dart';

import 'widget_test_harness.dart';

void main() {
  group('AppRangeBarMath (extracted from report details)', () {
    test('reference bounds land on the 20% / 80% zone boundaries', () {
      expect(
        AppRangeBarMath.markerFraction(
          value: 10,
          referenceMin: 10,
          referenceMax: 20,
        ),
        closeTo(0.2, 1e-9),
      );
      expect(
        AppRangeBarMath.markerFraction(
          value: 20,
          referenceMin: 10,
          referenceMax: 20,
        ),
        closeTo(0.8, 1e-9),
      );
      expect(
        AppRangeBarMath.markerFraction(
          value: 15,
          referenceMin: 10,
          referenceMax: 20,
        ),
        closeTo(0.5, 1e-9),
      );
    });

    test('out-of-range values clamp to the bar ends', () {
      expect(
        AppRangeBarMath.markerFraction(
          value: -100,
          referenceMin: 10,
          referenceMax: 20,
        ),
        0,
      );
      expect(
        AppRangeBarMath.markerFraction(
          value: 1000,
          referenceMin: 10,
          referenceMax: 20,
        ),
        1,
      );
    });

    test('marker only for RANGE rules with max > min and no comparator', () {
      bool can({
        double? value = 15,
        double? min = 10,
        double? max = 20,
        String rule = 'RANGE',
        String? comparator,
      }) => AppRangeBarMath.canPlaceMarker(
        value: value,
        referenceMin: min,
        referenceMax: max,
        referenceRule: rule,
        valueComparator: comparator,
      );

      expect(can(), isTrue);
      expect(can(rule: 'range'), isTrue);
      expect(can(comparator: 'EQ'), isTrue);
      expect(can(comparator: 'eq'), isTrue);
      expect(can(comparator: 'LT'), isFalse);
      expect(can(comparator: 'GTE'), isFalse);
      expect(can(rule: 'NONE'), isFalse);
      expect(can(rule: 'LT'), isFalse);
      expect(can(value: null), isFalse);
      expect(can(min: null), isFalse);
      expect(can(max: null), isFalse);
      expect(can(min: 20, max: 20), isFalse);
      expect(can(min: 20, max: 10), isFalse);
    });

    test('marker centre stays inside the bar', () {
      expect(
        AppRangeBarMath.markerCenterX(fraction: 0, width: 200, markerSize: 16),
        8,
      );
      expect(
        AppRangeBarMath.markerCenterX(fraction: 1, width: 200, markerSize: 16),
        192,
      );
      expect(
        AppRangeBarMath.markerCenterX(fraction: 5, width: 200, markerSize: 16),
        192,
      );
    });
  });

  AppRangeBarPainter painterOf(WidgetTester tester) {
    return tester
            .widget<CustomPaint>(
              find.byKey(const ValueKey('app-range-bar-paint')),
            )
            .painter!
        as AppRangeBarPainter;
  }

  Size paintSize(WidgetTester tester) =>
      tester.getSize(find.byKey(const ValueKey('app-range-bar-paint')));

  double markerX(WidgetTester tester) =>
      painterOf(tester).markerCenterX(paintSize(tester))!;

  Future<void> pumpBar(
    WidgetTester tester,
    double value, {
    TextDirection direction = TextDirection.ltr,
  }) {
    return pumpComponent(
      tester,
      AppRangeBar(
        value: value,
        referenceMin: 10,
        referenceMax: 20,
        flag: 'NORMAL',
      ),
      direction: direction,
    );
  }

  testWidgets('marker moves with the value', (tester) async {
    await pumpBar(tester, 10);
    final low = markerX(tester);
    await pumpBar(tester, 15);
    final mid = markerX(tester);
    await pumpBar(tester, 20);
    final high = markerX(tester);

    expect(mid, greaterThan(low));
    expect(high, greaterThan(mid));
  });

  testWidgets('marker keeps low-to-high direction in RTL', (tester) async {
    await pumpBar(tester, 10, direction: TextDirection.rtl);
    final low = markerX(tester);
    await pumpBar(tester, 20, direction: TextDirection.rtl);
    final high = markerX(tester);

    expect(high, greaterThan(low));
    expect(
      tester
          .widget<Directionality>(
            find
                .ancestor(
                  of: find.byKey(const ValueKey('app-range-bar-paint')),
                  matching: find.byType(Directionality),
                )
                .first,
          )
          .textDirection,
      TextDirection.ltr,
    );
  });

  testWidgets('marker clamps safely', (tester) async {
    await pumpBar(tester, -100);
    expect(markerX(tester), AppRangeBar.markerSize / 2);

    await pumpBar(tester, 1000);
    expect(
      markerX(tester),
      paintSize(tester).width - AppRangeBar.markerSize / 2,
    );
  });

  testWidgets('no reference → zones only, no marker claim', (tester) async {
    await pumpComponent(
      tester,
      const AppRangeBar(
        value: 3,
        referenceMin: null,
        referenceMax: null,
        referenceRule: 'NONE',
      ),
    );
    expect(painterOf(tester).normalizedPosition, isNull);
    expect(painterOf(tester).markerCenterX(paintSize(tester)), isNull);

    await pumpComponent(
      tester,
      const AppRangeBar(
        value: 5,
        referenceMin: 1,
        referenceMax: 10,
        valueComparator: 'LT',
      ),
    );
    expect(painterOf(tester).normalizedPosition, isNull);
  });

  test('marker colour follows the backend flag', () {
    expect(AppRangeBar.markerColorForFlag('NORMAL'), AppColors.normal);
    expect(AppRangeBar.markerColorForFlag('HIGH'), AppColors.highText);
    expect(AppRangeBar.markerColorForFlag('CRITICAL_LOW'), AppColors.low);
    expect(AppRangeBar.markerColorForFlag(null), AppColors.neutralMark);
  });

  group('AppRangeBar.large', () {
    Future<void> pumpLarge(
      WidgetTester tester, {
      TextDirection direction = TextDirection.ltr,
      double value = 15,
      String? lower = '10',
      String? upper = '20',
    }) {
      return pumpComponent(
        tester,
        AppRangeBar.large(
          value: value,
          referenceMin: 10,
          referenceMax: 20,
          flag: 'HIGH',
          lowerBoundLabel: lower,
          upperBoundLabel: upper,
        ),
        direction: direction,
      );
    }

    testWidgets('uses the thicker bar and the bigger marker', (tester) async {
      await pumpLarge(tester);
      final painter = painterOf(tester);
      expect(painter.markerSize, AppRangeBar.largeMarkerSize);
      expect(painter.barHeight, AppRangeBar.largeBarHeight);
      expect(paintSize(tester).height, AppRangeBar.largeMarkerSize);
      expect(painter.markerColor, AppColors.highText);
      expect(painter.normalizedPosition, closeTo(0.5, 1e-9));
    });

    for (final direction in bothDirections) {
      testWidgets('zone labels and bounds sit under their zones, LTR '
          '(${direction.name})', (tester) async {
        await pumpLarge(tester, direction: direction);
        final bar = tester.getRect(
          find.byKey(const ValueKey('app-range-bar-paint')),
        );
        final low = find.byKey(const ValueKey('app-range-bar-zone-low'));
        final normal = find.byKey(const ValueKey('app-range-bar-zone-normal'));
        final high = find.byKey(const ValueKey('app-range-bar-zone-high'));
        final lower = find.byKey(const ValueKey('app-range-bar-bound-lower'));
        final upper = find.byKey(const ValueKey('app-range-bar-bound-upper'));

        // Localized labels (Arabic in RTL, English in LTR).
        final rtl = direction == TextDirection.rtl;
        expect(tester.widget<Text>(low).data, rtl ? 'منخفض' : 'Low');
        expect(tester.widget<Text>(normal).data, rtl ? 'طبيعي' : 'Normal');
        expect(tester.widget<Text>(high).data, rtl ? 'مرتفع' : 'High');

        // Low → high from left to right, also in Arabic.
        expect(
          tester.getCenter(low).dx,
          closeTo(bar.left + bar.width * 0.1, 1),
        );
        expect(
          tester.getCenter(normal).dx,
          closeTo(bar.left + bar.width * 0.5, 1),
        );
        expect(
          tester.getCenter(high).dx,
          closeTo(bar.left + bar.width * 0.9, 1),
        );

        // Bounds centred on the 20% / 80% boundaries.
        expect(tester.widget<Text>(lower).data, '10');
        expect(tester.widget<Text>(upper).data, '20');
        expect(
          tester.getCenter(lower).dx,
          closeTo(bar.left + bar.width * AppRangeBarMath.lowZoneEnd, 1),
        );
        expect(
          tester.getCenter(upper).dx,
          closeTo(bar.left + bar.width * AppRangeBarMath.highZoneStart, 1),
        );
        expect(tester.getTopLeft(lower).dy, greaterThan(bar.bottom));
        expect(tester.takeException(), isNull);
      });
    }

    testWidgets('missing bound labels are not drawn', (tester) async {
      await pumpLarge(tester, lower: null, upper: null);
      expect(
        find.byKey(const ValueKey('app-range-bar-bound-lower')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('app-range-bar-bound-upper')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('app-range-bar-zone-low')),
        findsOneWidget,
      );
    });

    testWidgets('narrow widths do not overflow', (tester) async {
      await pumpComponent(
        tester,
        const SizedBox(
          width: 100,
          child: AppRangeBar.large(
            value: 15,
            referenceMin: 10,
            referenceMax: 20,
            lowerBoundLabel: '10',
            upperBoundLabel: '20',
          ),
        ),
      );
      expect(tester.takeException(), isNull);
    });

    testWidgets('the default bar has no labels', (tester) async {
      await pumpBar(tester, 15);
      expect(
        find.byKey(const ValueKey('app-range-bar-zone-low')),
        findsNothing,
      );
      expect(painterOf(tester).markerSize, AppRangeBar.markerSize);
    });
  });
}
