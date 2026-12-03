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
}
