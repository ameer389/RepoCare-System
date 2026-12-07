import 'google_health_models.dart' show asJsonMap;

// Provider-neutral glucose types shared by glucose views such as GlucoseChart.
// Parsing is strict and conservative: a missing or malformed field becomes
// null or is dropped. No value is ever guessed, filled in, or defaulted to a
// plausible reading.

// A provider-reported trend for exactly one reading. Never inferred.
enum GlucoseTrend {
  tripleUp,
  doubleUp,
  singleUp,
  fortyFiveUp,
  flat,
  fortyFiveDown,
  singleDown,
  doubleDown,
  tripleDown;

  // Accepts the Nightscout direction names (`DoubleUp`) and the canonical
  // RepoCare names (`DOUBLE_UP`). Anything else (including `NONE`,
  // `NOT_COMPUTABLE` or `RATE_OUT_OF_RANGE`) means no trend.
  static GlucoseTrend? fromJson(Object? value) {
    return switch (value) {
      'TripleUp' || 'TRIPLE_UP' => tripleUp,
      'DoubleUp' || 'DOUBLE_UP' => doubleUp,
      'SingleUp' || 'SINGLE_UP' => singleUp,
      'FortyFiveUp' || 'FORTY_FIVE_UP' => fortyFiveUp,
      'Flat' || 'FLAT' => flat,
      'FortyFiveDown' || 'FORTY_FIVE_DOWN' => fortyFiveDown,
      'SingleDown' || 'SINGLE_DOWN' => singleDown,
      'DoubleDown' || 'DOUBLE_DOWN' => doubleDown,
      'TripleDown' || 'TRIPLE_DOWN' => tripleDown,
      _ => null,
    };
  }
}

class GlucoseReading {
  const GlucoseReading({
    required this.recordedAt,
    required this.value,
    this.trend,
  });

  // Null for an entry without a valid time or a finite mg/dL value.
  static GlucoseReading? fromJson(Map<String, dynamic> json) {
    final recordedAt = _instant(json['recordedAt']);
    final value = _number(json['value']);
    final unit = json['unit'];
    if (recordedAt == null ||
        value == null ||
        (unit != null && unit != 'mg/dL')) {
      return null;
    }
    return GlucoseReading(
      recordedAt: recordedAt,
      value: value,
      trend: GlucoseTrend.fromJson(json['direction']),
    );
  }

  final DateTime recordedAt;
  // mg/dL, exactly as stored.
  final double value;
  final GlucoseTrend? trend;
}

enum GlucosePeriod {
  hours3('3h', Duration(hours: 3)),
  hours6('6h', Duration(hours: 6)),
  hours12('12h', Duration(hours: 12)),
  hours24('24h', Duration(hours: 24));

  const GlucosePeriod(this.apiValue, this.duration);

  final String apiValue;
  final Duration duration;

  static const GlucosePeriod defaultPeriod = hours24;
}

// Computed by the backend from stored readings only.
class GlucoseStatistics {
  const GlucoseStatistics({
    required this.count,
    this.min,
    this.max,
    this.average,
    this.standardDeviation,
    this.belowRangePercent,
    this.inRangePercent,
    this.aboveRangePercent,
    this.rangeLowMgDl = 70,
    this.rangeHighMgDl = 180,
    this.coveragePercent,
  });

  factory GlucoseStatistics.fromJson(Map<String, dynamic> json) {
    return GlucoseStatistics(
      count: _int(json['count']) ?? 0,
      min: _number(json['min']),
      max: _number(json['max']),
      average: _number(json['average']),
      standardDeviation: _number(json['standardDeviation']),
      belowRangePercent: _number(json['belowRangePercent']),
      inRangePercent: _number(json['inRangePercent']),
      aboveRangePercent: _number(json['aboveRangePercent']),
      rangeLowMgDl: _int(json['rangeLowMgDl']) ?? 70,
      rangeHighMgDl: _int(json['rangeHighMgDl']) ?? 180,
      coveragePercent: _number(json['coveragePercent']),
    );
  }

  static const empty = GlucoseStatistics(count: 0);

  final int count;
  final double? min;
  final double? max;
  final double? average;
  final double? standardDeviation;
  final double? belowRangePercent;
  final double? inRangePercent;
  final double? aboveRangePercent;
  final int rangeLowMgDl;
  final int rangeHighMgDl;
  final double? coveragePercent;
}

class GlucoseHistory {
  const GlucoseHistory({
    required this.period,
    required this.from,
    required this.to,
    required this.readings,
    required this.statistics,
  });

  static GlucoseHistory? fromJson(
    Map<String, dynamic> json,
    GlucosePeriod requested,
  ) {
    final from = _instant(json['from']);
    final to = _instant(json['to']);
    if (from == null || to == null || !from.isBefore(to)) {
      return null;
    }
    final raw = json['readings'];
    final readings =
        (raw is List ? raw : const <Object>[])
            .map((item) => GlucoseReading.fromJson(asJsonMap(item)))
            .whereType<GlucoseReading>()
            .toList()
          // Chronological, whatever order the response used.
          ..sort((a, b) => a.recordedAt.compareTo(b.recordedAt));
    final stats = json['statistics'];
    return GlucoseHistory(
      period: requested,
      from: from,
      to: to,
      readings: List.unmodifiable(readings),
      statistics: stats is Map
          ? GlucoseStatistics.fromJson(asJsonMap(stats))
          : GlucoseStatistics.empty,
    );
  }

  final GlucosePeriod period;
  final DateTime from;
  final DateTime to;
  final List<GlucoseReading> readings;
  final GlucoseStatistics statistics;
}

// Backend instants are UTC ISO-8601; kept in UTC and shown in local time.
DateTime? _instant(Object? value) {
  if (value is! String) {
    return null;
  }
  return DateTime.tryParse(value)?.toUtc();
}

double? _number(Object? value) {
  if (value is num && value.isFinite) {
    return value.toDouble();
  }
  return null;
}

int? _int(Object? value) =>
    value is num && value.isFinite ? value.toInt() : null;
