import 'glucose_analytics_models.dart' show GlucoseBand;
import 'glucose_data_models.dart' show GlucoseDataProvider;
import 'google_health_models.dart' show asJsonMap;

// Comparison of two equal-length periods of one logical CGM source
// (/glucose/analytics/compare). Every number is computed by the backend and
// only rounded here; differences are always A minus B. A value that could
// not be computed honestly is null and never shown as zero.

// One request. Value equality: the same request shares one result.
class GlucoseComparisonRequest {
  const GlucoseComparisonRequest({
    required this.days,
    required this.timeZone,
    this.aStart,
    this.bStart,
    this.source = 'AUTO',
    this.sourceId,
  });

  final int days;
  final String timeZone;
  // Custom mode: first local dates of A and B. Both null: automatic mode.
  final DateTime? aStart;
  final DateTime? bStart;
  // AUTO, NIGHTSCOUT or CARELINK_CSV.
  final String source;
  // One exact connection of [source]; never with AUTO.
  final String? sourceId;

  bool get custom => aStart != null && bStart != null;

  Map<String, Object> toQuery() => {
    'days': days,
    'timeZone': timeZone,
    'source': source,
    'aStartDate': ?_date(aStart),
    'bStartDate': ?_date(bStart),
    'sourceId': ?sourceId,
  };

  @override
  bool operator ==(Object other) =>
      other is GlucoseComparisonRequest &&
      other.days == days &&
      other.timeZone == timeZone &&
      other.aStart == aStart &&
      other.bStart == bStart &&
      other.source == source &&
      other.sourceId == sourceId;

  @override
  int get hashCode =>
      Object.hash(days, timeZone, aStart, bStart, source, sourceId);
}

String? _date(DateTime? value) {
  if (value == null) {
    return null;
  }
  String two(int n) => n.toString().padLeft(2, '0');
  return '${value.year.toString().padLeft(4, '0')}-${two(value.month)}-${two(value.day)}';
}

// Metrics of one period; null when the period has no comparable data.
class ComparisonMetrics {
  const ComparisonMetrics({
    required this.readings,
    required this.coveragePercent,
    required this.meanMgDl,
    required this.sdMgDl,
    required this.cvPercent,
    required this.gmiPercent,
    required this.gmiSuppressedReason,
    required this.tirPercent,
    required this.tbrPercent,
    required this.tarPercent,
    required this.bands,
    required this.cadenceRegular,
    required this.gapCount,
    this.firstReadingAt,
    this.lastReadingAt,
  });

  final int readings;
  // Share of the observable time with readings.
  final double coveragePercent;
  final double? meanMgDl;
  final double? sdMgDl;
  final double? cvPercent;
  // Only when the period is representative.
  final double? gmiPercent;
  final String? gmiSuppressedReason;
  final double? tirPercent;
  final double? tbrPercent;
  final double? tarPercent;
  // Share of readings per range, 0-100.
  final Map<GlucoseBand, double> bands;
  final bool cadenceRegular;
  final int gapCount;
  final DateTime? firstReadingAt;
  final DateTime? lastReadingAt;
}

class ComparisonPeriod {
  const ComparisonPeriod({
    required this.label,
    required this.startDate,
    required this.endDate,
    required this.days,
    required this.partial,
    required this.anchor,
    this.sufficiency,
    this.sufficiencyReasons = const [],
    this.observedDays,
    this.metrics,
    this.requestedCoveragePercent,
    this.daysWithReadings,
    this.daysWithoutReadings,
    this.daysNotObserved,
    this.meterReadings = 0,
  });

  // A (selected) or B (reference).
  final String label;
  final DateTime startDate;
  final DateTime endDate;
  final int days;
  // Observation ends before the period does.
  final bool partial;
  // LATEST_DATA, TODAY, PRECEDING or EXPLICIT.
  final String anchor;
  // NO_DATA, DESCRIPTIVE or REPRESENTATIVE; null without a common source.
  final String? sufficiency;
  final List<String> sufficiencyReasons;
  final double? observedDays;
  final ComparisonMetrics? metrics;
  // Coverage of the whole requested period (unobserved time is missing).
  final double? requestedCoveragePercent;
  final int? daysWithReadings;
  final int? daysWithoutReadings;
  final int? daysNotObserved;
  final int meterReadings;

  bool get representative => sufficiency == 'REPRESENTATIVE';
}

class ComparisonDeltas {
  const ComparisonDeltas({
    this.meanMgDl,
    this.sdMgDl,
    this.cvPp,
    this.gmiPp,
    this.tirPp,
    this.tbrPp,
    this.tarPp,
    this.veryLowPp,
    this.veryHighPp,
  });

  final double? meanMgDl;
  final double? sdMgDl;
  final double? cvPp;
  // Only when both periods are representative.
  final double? gmiPp;
  final double? tirPp;
  final double? tbrPp;
  final double? tarPp;
  final double? veryLowPp;
  final double? veryHighPp;
}

// One deterministic statement from the backend rules.
class ComparisonNote {
  const ComparisonNote({
    required this.code,
    this.period,
    this.a,
    this.b,
    this.difference,
  });

  final String code;
  // A, B or null (both).
  final String? period;
  final double? a;
  final double? b;
  final double? difference;

  static const changeCodes = {
    'TIR_ROSE',
    'TIR_FELL',
    'TIR_SIMILAR',
    'TBR_ROSE',
    'TBR_FELL',
    'VERY_LOW_ROSE',
  };

  bool get isChange => changeCodes.contains(code);
}

class PatternEvidence {
  const PatternEvidence({
    required this.status,
    required this.eligibleDays,
    this.affectedDays,
  });

  // DETECTED, NOT_DETECTED or INSUFFICIENT_EVIDENCE.
  final String status;
  final int eligibleDays;
  final int? affectedDays;
}

class ComparisonPatternChange {
  const ComparisonPatternChange({
    required this.low,
    required this.thresholdMgDl,
    required this.startHour,
    required this.endHour,
    required this.a,
    required this.b,
  });

  final bool low;
  final double thresholdMgDl;
  final int startHour;
  final int endHour;
  final PatternEvidence a;
  final PatternEvidence b;
}

class ComparisonCandidate {
  const ComparisonCandidate({
    required this.provider,
    required this.sourceId,
    required this.imported,
    required this.readingsA,
    required this.readingsB,
    required this.common,
    required this.selected,
  });

  final GlucoseDataProvider provider;
  final String sourceId;
  final bool imported;
  final int readingsA;
  final int readingsB;
  final bool common;
  final bool selected;
}

class GlucoseComparison {
  const GlucoseComparison({
    required this.mode,
    required this.days,
    required this.timeZone,
    required this.status,
    required this.sourceReason,
    required this.a,
    required this.b,
    required this.candidates,
    required this.notes,
    required this.patternChanges,
    this.provider,
    this.sourceId,
    this.imported = false,
    this.deltas,
  });

  static GlucoseComparison? fromJson(Map<String, dynamic> json) {
    final status = json['status'];
    final mode = json['mode'];
    final days = _int(json['days']);
    final zone = json['timeZone'];
    final source = asJsonMap(json['source']);
    final a = _period(asJsonMap(json['a']));
    final b = _period(asJsonMap(json['b']));
    if (status is! String ||
        mode is! String ||
        days == null ||
        zone is! String ||
        a == null ||
        b == null) {
      return null;
    }
    final compared =
        status == 'COMPARED' || status == 'COMPARED_WITH_LIMITATIONS';
    // A comparison without both periods' metrics is not shown as compared.
    if (compared && (a.metrics == null || b.metrics == null)) {
      return null;
    }
    final deltas = asJsonMap(json['deltas']);
    final provider = source['provider'];
    return GlucoseComparison(
      mode: mode,
      days: days,
      timeZone: zone,
      status: status,
      sourceReason: source['reason'] is String
          ? source['reason'] as String
          : 'NO_COMMON_SOURCE',
      provider: provider == null
          ? null
          : GlucoseDataProvider.fromJson(provider),
      sourceId: source['sourceId'] is String
          ? source['sourceId'] as String
          : null,
      imported: source['kind'] == 'IMPORT',
      a: a,
      b: b,
      deltas: compared && deltas.isNotEmpty
          ? ComparisonDeltas(
              meanMgDl: _double(deltas['meanMgDl']),
              sdMgDl: _double(deltas['sdMgDl']),
              cvPp: _double(deltas['cvPp']),
              gmiPp: _double(deltas['gmiPp']),
              tirPp: _double(deltas['tirPp']),
              tbrPp: _double(deltas['tbrPp']),
              tarPp: _double(deltas['tarPp']),
              veryLowPp: _double(deltas['veryLowPp']),
              veryHighPp: _double(deltas['veryHighPp']),
            )
          : null,
      candidates: List.unmodifiable([
        for (final item in _list(json['candidates']))
          ?_candidate(asJsonMap(item)),
      ]),
      notes: List.unmodifiable([
        for (final item in _list(json['notes']))
          if (asJsonMap(item)['code'] case final String code)
            ComparisonNote(
              code: code,
              period: asJsonMap(item)['period'] is String
                  ? asJsonMap(item)['period'] as String
                  : null,
              a: _double(asJsonMap(item)['a']),
              b: _double(asJsonMap(item)['b']),
              difference: _double(asJsonMap(item)['difference']),
            ),
      ]),
      patternChanges: List.unmodifiable([
        for (final item in _list(json['patternChanges']))
          ?_patternChange(asJsonMap(item)),
      ]),
    );
  }

  // AUTOMATIC or CUSTOM.
  final String mode;
  final int days;
  final String timeZone;
  // COMPARED, COMPARED_WITH_LIMITATIONS or NO_COMMON_SOURCE.
  final String status;
  // SINGLE_COMMON_SOURCE, BEST_COMMON_SOURCE, REQUESTED, NO_COMMON_SOURCE or
  // REQUESTED_SOURCE_INCOMPLETE.
  final String sourceReason;
  final GlucoseDataProvider? provider;
  final String? sourceId;
  final bool imported;
  final ComparisonPeriod a;
  final ComparisonPeriod b;
  final ComparisonDeltas? deltas;
  final List<ComparisonCandidate> candidates;
  final List<ComparisonNote> notes;
  final List<ComparisonPatternChange> patternChanges;

  bool get compared =>
      status == 'COMPARED' || status == 'COMPARED_WITH_LIMITATIONS';
  bool get limited => status == 'COMPARED_WITH_LIMITATIONS';

  Iterable<ComparisonNote> get changes => notes.where((n) => n.isChange);
  Iterable<ComparisonNote> get limitations => notes.where((n) => !n.isChange);

  ComparisonNote? note(String code) {
    for (final note in notes) {
      if (note.code == code) {
        return note;
      }
    }
    return null;
  }
}

ComparisonPeriod? _period(Map<String, dynamic> json) {
  final label = json['label'];
  final period = asJsonMap(json['period']);
  final start = _localDate(period['startDate']);
  final end = _localDate(period['endDate']);
  final days = _int(period['days']);
  if (label is! String || start == null || end == null || days == null) {
    return null;
  }
  final sufficiency = asJsonMap(json['sufficiency']);
  final dayCounts = asJsonMap(json['dayCounts']);
  return ComparisonPeriod(
    label: label,
    startDate: start,
    endDate: end,
    days: days,
    partial: period['partial'] == true,
    anchor: period['anchor'] is String ? period['anchor'] as String : '',
    sufficiency: sufficiency['status'] is String
        ? sufficiency['status'] as String
        : null,
    sufficiencyReasons: List.unmodifiable(
      _list(sufficiency['reasons']).whereType<String>(),
    ),
    observedDays: _double(sufficiency['observedDays']),
    metrics: _metrics(asJsonMap(json['metrics'])),
    requestedCoveragePercent: _double(json['requestedCoveragePercent']),
    daysWithReadings: _int(dayCounts['withReadings']),
    daysWithoutReadings: _int(dayCounts['withoutReadings']),
    daysNotObserved: _int(dayCounts['notObserved']),
    meterReadings: _int(json['meterReadings']) ?? 0,
  );
}

ComparisonMetrics? _metrics(Map<String, dynamic> json) {
  final readings = _int(json['readings']);
  final coverage = asJsonMap(json['coverage']);
  final percent = _double(coverage['percent']);
  if (readings == null || percent == null) {
    return null;
  }
  final bands = <GlucoseBand, double>{};
  for (final item in _list(json['ranges'])) {
    final map = asJsonMap(item);
    final band = GlucoseBand.fromJson(map['band']);
    final share = _double(map['samplePercent']);
    if (band != null && share != null) {
      bands[band] = share;
    }
  }
  return ComparisonMetrics(
    readings: readings,
    coveragePercent: percent,
    meanMgDl: _double(json['meanMgDl']),
    sdMgDl: _double(json['sdMgDl']),
    cvPercent: _double(json['cvPercent']),
    gmiPercent: _double(json['gmiPercent']),
    gmiSuppressedReason: json['gmiSuppressedReason'] is String
        ? json['gmiSuppressedReason'] as String
        : null,
    tirPercent: _double(json['tirPercent']),
    tbrPercent: _double(json['tbrPercent']),
    tarPercent: _double(json['tarPercent']),
    bands: Map.unmodifiable(bands),
    cadenceRegular: asJsonMap(json['cadence'])['regular'] != false,
    gapCount: _int(coverage['gapCount']) ?? 0,
    firstReadingAt: _instant(json['firstReadingAt']),
    lastReadingAt: _instant(json['lastReadingAt']),
  );
}

ComparisonCandidate? _candidate(Map<String, dynamic> json) {
  final sourceId = json['sourceId'];
  final readingsA = _int(json['readingsA']);
  final readingsB = _int(json['readingsB']);
  if (sourceId is! String || readingsA == null || readingsB == null) {
    return null;
  }
  return ComparisonCandidate(
    provider: GlucoseDataProvider.fromJson(json['provider']),
    sourceId: sourceId,
    imported: json['kind'] == 'IMPORT',
    readingsA: readingsA,
    readingsB: readingsB,
    common: json['common'] == true,
    selected: json['selected'] == true,
  );
}

ComparisonPatternChange? _patternChange(Map<String, dynamic> json) {
  final kind = json['kind'];
  final threshold = _double(json['thresholdMgDl']);
  final start = _int(json['blockStartHour']);
  final end = _int(json['blockEndHour']);
  final a = _evidence(asJsonMap(json['a']));
  final b = _evidence(asJsonMap(json['b']));
  if ((kind != 'LOW' && kind != 'HIGH') ||
      threshold == null ||
      start == null ||
      end == null ||
      a == null ||
      b == null) {
    return null;
  }
  return ComparisonPatternChange(
    low: kind == 'LOW',
    thresholdMgDl: threshold,
    startHour: start,
    endHour: end,
    a: a,
    b: b,
  );
}

PatternEvidence? _evidence(Map<String, dynamic> json) {
  final status = json['status'];
  final eligible = _int(json['eligibleDays']);
  if (status is! String || eligible == null) {
    return null;
  }
  return PatternEvidence(
    status: status,
    eligibleDays: eligible,
    affectedDays: _int(json['affectedDays']),
  );
}

List<Object?> _list(Object? value) => value is List ? value : const [];

int? _int(Object? value) => value is int ? value : null;

double? _double(Object? value) =>
    value is num && value.isFinite ? value.toDouble() : null;

DateTime? _instant(Object? value) =>
    value is String ? DateTime.tryParse(value)?.toUtc() : null;

DateTime? _localDate(Object? value) {
  if (value is! String || !RegExp(r'^\d{4}-\d{2}-\d{2}$').hasMatch(value)) {
    return null;
  }
  final parts = value.split('-').map(int.parse).toList();
  return DateTime(parts[0], parts[1], parts[2]);
}
