import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/utils/chart_scale.dart';

void main() {
  test('near-flat data gets a span of 10% of the largest value', () {
    // RDW-CV 12.3 → 12 → 12: range 0.3, 10% of 12.3 = 1.23 wins.
    final w = chartValueWindow(12, 12.3);
    expect(w.high - w.low, closeTo(1.23, 1e-9));
    expect((w.low + w.high) / 2, closeTo(12.15, 1e-9));
    // The 0.3 drop uses under a quarter of the height.
    final drop =
        chartValueFraction(12.3, 12, 12.3) - chartValueFraction(12, 12, 12.3);
    expect(drop, lessThan(0.25));
  });

  test('a clear rise keeps most of the height', () {
    // Hemoglobin 10.9 → 15: range 4.1 × 1.4 = 5.74 wins.
    final w = chartValueWindow(10.9, 15);
    expect(w.high - w.low, closeTo(5.74, 1e-9));
    final rise =
        chartValueFraction(15, 10.9, 15) - chartValueFraction(10.9, 10.9, 15);
    expect(rise, closeTo(1 / 1.4, 1e-9));
  });

  test('flat and zero series sit on the middle line', () {
    expect(chartValueFraction(5, 5, 5), 0.5);
    expect(chartValueFraction(0, 0, 0), 0.5);
    expect(chartValueFraction(-3, -3, -3), 0.5);
  });
}
