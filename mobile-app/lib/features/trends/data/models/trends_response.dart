/// Calendar dates are kept as local calendar dates. No UTC conversion is applied.
class TrendPoint {
  const TrendPoint({
    required this.value,
    required this.unit,
    required this.recordedDate,
    required this.sourceType,
    required this.sourceId,
    required this.flag,
    required this.quality,
  });

  final double value;
  final String? unit;
  final DateTime recordedDate;
  final String sourceType;
  final String? sourceId;
  final String? flag;
  final String? quality;

  factory TrendPoint.fromJson(Map<String, dynamic> json) {
    final value = json['value'];
    final date = json['recordedDate'];
    final sourceType = json['sourceType'];
    if (value is! num ||
        !value.toDouble().isFinite ||
        date is! String ||
        !RegExp(r'^\d{4}-\d{2}-\d{2}$').hasMatch(date) ||
        sourceType is! String ||
        sourceType.isEmpty) {
      throw const FormatException('Invalid trend point');
    }
    final parts = date.split('-').map(int.parse).toList();
    final parsed = DateTime(parts[0], parts[1], parts[2]);
    if (parsed.year != parts[0] ||
        parsed.month != parts[1] ||
        parsed.day != parts[2]) {
      throw const FormatException('Invalid trend calendar date');
    }
    return TrendPoint(
      value: value.toDouble(),
      unit: json['unit'] as String?,
      recordedDate: parsed,
      sourceType: sourceType,
      sourceId: json['sourceId'] as String?,
      flag: json['flag'] as String?,
      quality: json['quality'] as String?,
    );
  }
}

enum TrendDirection { increasing, decreasing, stable, fluctuating, unknown }

class TrendSummary {
  const TrendSummary({required this.title, required this.message});
  final String title;
  final String message;

  factory TrendSummary.fromJson(Map<String, dynamic> json) => TrendSummary(
    title: _requiredString(json, 'title'),
    message: _requiredString(json, 'message'),
  );
}

class Trend {
  const Trend({
    required this.trendId,
    required this.category,
    required this.name,
    required this.code,
    required this.unit,
    required this.direction,
    required this.points,
    required this.summary,
  });

  final String trendId;
  final String category;
  final String name;
  final String code;
  final String? unit;
  final TrendDirection direction;
  final List<TrendPoint> points;
  final TrendSummary summary;

  factory Trend.fromJson(Map<String, dynamic> json) {
    final rawPoints = json['points'];
    final rawSummary = json['summary'];
    if (rawPoints is! List || rawSummary is! Map<String, dynamic>) {
      throw const FormatException('Invalid trend');
    }
    final rawDirection = _requiredString(json, 'direction');
    return Trend(
      trendId: _requiredString(json, 'trendId'),
      category: _requiredString(json, 'category'),
      name: _requiredString(json, 'name'),
      code: _requiredString(json, 'code'),
      unit: json['unit'] as String?,
      direction:
          TrendDirection.values
              .where((v) => v.name.toUpperCase() == rawDirection)
              .firstOrNull ??
          TrendDirection.unknown,
      points: List.unmodifiable(
        rawPoints.map((p) => TrendPoint.fromJson(_map(p))),
      ),
      summary: TrendSummary.fromJson(rawSummary),
    );
  }
}

class GetTrendsResponse {
  const GetTrendsResponse({
    required this.biomarkerTrends,
    required this.sensorTrends,
    required this.healthScoreTrend,
    required this.generatedAt,
  });
  final List<Trend> biomarkerTrends;
  final List<Trend> sensorTrends;
  final Trend? healthScoreTrend;
  final DateTime generatedAt;
  List<Trend> get allTrends => [
    ...biomarkerTrends,
    ...sensorTrends,
    ?healthScoreTrend,
  ];

  factory GetTrendsResponse.fromJson(Map<String, dynamic> json) {
    final biomarkers = json['biomarkerTrends'];
    final sensors = json['sensorTrends'];
    final generated = json['generatedAt'];
    if (biomarkers is! List || sensors is! List || generated is! String) {
      throw const FormatException('Invalid trends response');
    }
    final generatedAt = DateTime.tryParse(generated);
    if (generatedAt == null) throw const FormatException('Invalid generatedAt');
    return GetTrendsResponse(
      biomarkerTrends: List.unmodifiable(
        biomarkers.map((t) => Trend.fromJson(_map(t))),
      ),
      sensorTrends: List.unmodifiable(
        sensors.map((t) => Trend.fromJson(_map(t))),
      ),
      healthScoreTrend: json['healthScoreTrend'] == null
          ? null
          : Trend.fromJson(_map(json['healthScoreTrend'])),
      generatedAt: generatedAt,
    );
  }
}

Map<String, dynamic> _map(Object? value) {
  if (value is Map<String, dynamic>) {
    return value;
  }
  throw const FormatException('Invalid trends object');
}

String _requiredString(Map<String, dynamic> json, String key) {
  final value = json[key];
  if (value is! String || value.trim().isEmpty) {
    throw FormatException('Missing $key');
  }
  return value;
}
