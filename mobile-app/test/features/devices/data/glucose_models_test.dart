import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/models/glucose_models.dart';

void main() {
  group('GlucoseReading and trend', () {
    test('parses provider directions; unknown or missing means no trend', () {
      const directions = {
        'TripleUp': GlucoseTrend.tripleUp,
        'DoubleUp': GlucoseTrend.doubleUp,
        'SingleUp': GlucoseTrend.singleUp,
        'FortyFiveUp': GlucoseTrend.fortyFiveUp,
        'Flat': GlucoseTrend.flat,
        'FortyFiveDown': GlucoseTrend.fortyFiveDown,
        'SingleDown': GlucoseTrend.singleDown,
        'DoubleDown': GlucoseTrend.doubleDown,
        'TripleDown': GlucoseTrend.tripleDown,
      };
      for (final MapEntry(:key, :value) in directions.entries) {
        expect(GlucoseTrend.fromJson(key), value);
      }
      expect(GlucoseTrend.fromJson('NONE'), isNull);
      expect(GlucoseTrend.fromJson(null), isNull);
    });

    test('also accepts canonical trend names from the backend', () {
      const canonical = {
        'TRIPLE_UP': GlucoseTrend.tripleUp,
        'DOUBLE_UP': GlucoseTrend.doubleUp,
        'SINGLE_UP': GlucoseTrend.singleUp,
        'FORTY_FIVE_UP': GlucoseTrend.fortyFiveUp,
        'FLAT': GlucoseTrend.flat,
        'FORTY_FIVE_DOWN': GlucoseTrend.fortyFiveDown,
        'SINGLE_DOWN': GlucoseTrend.singleDown,
        'DOUBLE_DOWN': GlucoseTrend.doubleDown,
        'TRIPLE_DOWN': GlucoseTrend.tripleDown,
      };
      for (final MapEntry(:key, :value) in canonical.entries) {
        expect(GlucoseTrend.fromJson(key), value);
      }
      for (final Object unknown in [
        'flat',
        'NOT_COMPUTABLE',
        'RATE_OUT_OF_RANGE',
        '',
        3,
      ]) {
        expect(GlucoseTrend.fromJson(unknown), isNull);
      }
      final reading = GlucoseReading.fromJson({
        'recordedAt': '2026-12-01T09:50:00Z',
        'value': 128.0,
        'unit': 'mg/dL',
        'direction': 'FORTY_FIVE_DOWN',
      });
      expect(reading?.trend, GlucoseTrend.fortyFiveDown);
    });

    test('drops entries without a time, a finite value or mg/dL', () {
      Map<String, dynamic> json(
        Object? at,
        Object? value, [
        Object? unit = 'mg/dL',
      ]) => {'recordedAt': at, 'value': value, 'unit': unit};
      expect(
        GlucoseReading.fromJson(json('2026-11-22T10:00:00Z', 120)),
        isNotNull,
      );
      expect(GlucoseReading.fromJson(json(null, 120)), isNull);
      expect(
        GlucoseReading.fromJson(json('2026-11-22T10:00:00Z', null)),
        isNull,
      );
      expect(
        GlucoseReading.fromJson(json('2026-11-22T10:00:00Z', '120')),
        isNull,
      );
      expect(
        GlucoseReading.fromJson(json('2026-11-22T10:00:00Z', double.nan)),
        isNull,
      );
      expect(
        GlucoseReading.fromJson(json('2026-11-22T10:00:00Z', 6.7, 'mmol/L')),
        isNull,
      );
    });
  });

  group('GlucoseHistory', () {
    test('sorts readings chronologically, drops invalid ones, keeps stats', () {
      final history = GlucoseHistory.fromJson({
        'period': '3h',
        'from': '2026-11-22T09:00:00Z',
        'to': '2026-11-22T12:00:00Z',
        'readings': [
          {'recordedAt': '2026-11-22T11:00:00Z', 'value': 150, 'unit': 'mg/dL'},
          {'recordedAt': '2026-11-22T10:00:00Z', 'value': 110, 'unit': 'mg/dL'},
          {'recordedAt': 'bad', 'value': 1},
        ],
        'statistics': {
          'count': 2,
          'min': 110,
          'max': 150,
          'average': 130,
          'inRangePercent': 100,
          'belowRangePercent': 0,
          'aboveRangePercent': 0,
          'rangeLowMgDl': 70,
          'rangeHighMgDl': 180,
          'coveragePercent': 5.6,
        },
      }, GlucosePeriod.hours3)!;
      expect(history.period, GlucosePeriod.hours3);
      expect(history.readings.map((r) => r.value), [110, 150]);
      expect(history.statistics.count, 2);
      expect(history.statistics.average, 130);
      expect(history.statistics.coveragePercent, 5.6);
      expect(
        () => history.readings.add(history.readings.first),
        throwsUnsupportedError,
      );
    });

    test('an invalid window is rejected; missing statistics are empty', () {
      expect(
        GlucoseHistory.fromJson({
          'from': '2026-11-22T12:00:00Z',
          'to': '2026-11-22T09:00:00Z',
        }, GlucosePeriod.hours3),
        isNull,
      );
      expect(GlucoseHistory.fromJson({}, GlucosePeriod.hours3), isNull);
      final empty = GlucoseHistory.fromJson({
        'from': '2026-11-22T09:00:00Z',
        'to': '2026-11-22T12:00:00Z',
      }, GlucosePeriod.hours3)!;
      expect(empty.readings, isEmpty);
      expect(empty.statistics.count, 0);
      expect(empty.statistics.min, isNull);
      expect(empty.statistics.rangeLowMgDl, 70);
      expect(empty.statistics.rangeHighMgDl, 180);
    });

    test('periods map to the API values with a 24h default', () {
      expect(GlucosePeriod.values.map((p) => p.apiValue), [
        '3h',
        '6h',
        '12h',
        '24h',
      ]);
      expect(GlucosePeriod.defaultPeriod, GlucosePeriod.hours24);
    });
  });
}
