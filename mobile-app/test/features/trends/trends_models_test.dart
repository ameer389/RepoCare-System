import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';

void main() {
  test('parses all categories, nullable fields, and preserves point order', () {
    final response = GetTrendsResponse.fromJson({
      'biomarkerTrends': [trendJson('biomarker:LDL', 'BIOMARKER', 'UNKNOWN')],
      'sensorTrends': [trendJson('sensor:heartRate', 'SENSOR', 'STABLE')],
      'healthScoreTrend': trendJson(
        'health-score:overall',
        'HEALTH_SCORE',
        'FUTURE_VALUE',
      ),
      'generatedAt': '2026-10-12T10:00:00Z',
    });
    expect(response.allTrends.length, 3);
    final biomarker = response.biomarkerTrends.single;
    expect(biomarker.direction, TrendDirection.unknown);
    expect(biomarker.points.map((p) => p.value), [0, -0.001]);
    expect(
      biomarker.points.first.recordedDate.toIso8601String().substring(0, 10),
      '2026-01-01',
    );
    expect(biomarker.points.first.unit, isNull);
    expect(biomarker.points.first.sourceId, isNull);
    expect(biomarker.points.first.flag, isNull);
    expect(biomarker.points.first.quality, isNull);
    expect(response.healthScoreTrend!.direction, TrendDirection.unknown);
  });

  test('empty response remains empty', () {
    final response = GetTrendsResponse.fromJson({
      'biomarkerTrends': [],
      'sensorTrends': [],
      'healthScoreTrend': null,
      'generatedAt': '2026-10-12T10:00:00Z',
    });
    expect(response.allTrends, isEmpty);
  });

  test('rejects malformed required data and impossible dates', () {
    final invalid = trendJson('a', 'BIOMARKER', 'UNKNOWN');
    invalid.remove('summary');
    expect(() => Trend.fromJson(invalid), throwsFormatException);
    final point = pointJson('2026-02-30', 1);
    expect(() => TrendPoint.fromJson(point), throwsFormatException);
  });
}

Map<String, dynamic> pointJson(String date, num value) => {
  'value': value,
  'unit': null,
  'recordedDate': date,
  'sourceType': 'MEDICAL_REPORT',
  'sourceId': null,
  'flag': null,
  'quality': null,
};

Map<String, dynamic> trendJson(String id, String category, String direction) =>
    {
      'trendId': id,
      'category': category,
      'name': id,
      'code': id,
      'unit': null,
      'direction': direction,
      'points': [pointJson('2026-01-01', 0), pointJson('2026-01-01', -0.001)],
      'summary': {'title': 'Backend title', 'message': 'Backend message'},
    };
