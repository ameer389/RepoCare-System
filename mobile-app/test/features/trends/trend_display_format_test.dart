import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/trends/presentation/widgets/trend_display_format.dart';

void main() {
  test(
    'formats whole, decimal, signed, and large values without padded zeros',
    () {
      expect(trendValue(15, 'en'), '15');
      expect(trendValue(37.5, 'en'), '37.5');
      expect(trendValue(12.30, 'en'), '12.3');
      expect(trendValue(0.70, 'en'), '0.7');
      expect(trendValue(0, 'en'), '0');
      expect(trendValue(-12.3, 'en'), '-12.3');
      expect(trendValue(1234567.89, 'en'), '1,234,567.89');
    },
  );

  test('retains small meaningful values and formats units once', () {
    final tiny = trendValue(0.000000123, 'en');
    expect(tiny, isNot('0'));
    expect(tiny, contains('E'));
    expect(trendValueWithUnit(37.5, 'g/dL', 'en'), '37.5 g/dL');
    expect(trendValueWithUnit(40, '%', 'en'), '40%');
    expect(trendValueWithUnit(15, null, 'en'), '15');
    expect(trendValueWithUnit(37.5, 'g/dL', 'ar'), endsWith(' g/dL'));
  });

  test('backend text direction follows the actual source language', () {
    expect(
      trendBackendDirection('Basophils values moved up and down.'),
      TextDirection.ltr,
    );
    expect(trendBackendDirection('نتائج التحاليل'), TextDirection.rtl);
  });
}
