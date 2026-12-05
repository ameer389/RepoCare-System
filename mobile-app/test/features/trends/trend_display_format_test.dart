import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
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

  test('retains small meaningful values', () {
    final tiny = trendValue(0.000000123, 'en');
    expect(tiny, isNot('0'));
    expect(tiny, contains('E'));
  });

  test('wearable averages keep at most one decimal', () {
    expect(trendSensorValue(72.458333, 'en'), '72.5');
    expect(trendSensorValue(75, 'en'), '75');
    expect(trendSensorValue(36.04, 'ar'), '36');
  });

  test('value and unit form one isolated run, units normalized once', () {
    expect(trendValueWithUnit('37.5', 'g/dL'), bidiValueUnit('37.5', 'g/dL'));
    expect(trendValueWithUnit('40', 'percent'), bidiValueUnit('40', '%'));
    expect(trendValueWithUnit('40', '%'), bidiValueUnit('40', '%'));
    expect(trendValueWithUnit('15', null), bidiValueUnit('15', null));
  });
}
