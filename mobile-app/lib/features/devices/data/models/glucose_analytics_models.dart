import 'glucose_data_models.dart' show GlucoseDataProvider;
import 'google_health_models.dart' show asJsonMap;

// Deterministic glucose analytics (/glucose/analytics). Numbers arrive
// unrounded and are rounded for display only. A value the backend could not
// compute honestly is null and is never shown as zero.

// The periods offered (days).
const glucoseAnalyticsPresets = <int>[7, 14, 30];
const glucoseAnalyticsDefaultDays = 14;

enum GlucoseBand {
  veryLow,
  low,
  inRange,
  high,
  veryHigh;

  static GlucoseBand? fromJson(Object? value) => switch (value) {
    'VERY_LOW' => veryLow,
    'LOW' => low,
    'IN_RANGE' => inRange,
    'HIGH' => high,
    'VERY_HIGH' => veryHigh,
    _ => null,
  };
}

class GlucoseRangeShare {
  const GlucoseRangeShare({
    required this.band,
    required this.readings,
    required this.percent,
  });

  final GlucoseBand band;
  final int readings;
  // Share of readings, 0-100.
  final double percent;
}

class GlucosePatternFinding {
  const GlucosePatternFinding({
    required this.low,
    required this.thresholdMgDl,
    required this.startHour,
    required this.endHour,
    required this.affectedDays,
    required this.eligibleDays,
    required this.episodes,
    required this.medianMinutes,
  });

  // true: readings below the threshold; false: above it.
  final bool low;
  final double thresholdMgDl;
  final int startHour;
  final int endHour;
  final int affectedDays;
  final int eligibleDays;
  final int episodes;
  final double medianMinutes;
}

class GlucoseDaySummary {
  const GlucoseDaySummary({
    required this.date,
    required this.status,
    required this.readings,
    required this.meanMgDl,
    required this.tirPercent,
    required this.coveragePercent,
  });

  // Local calendar date (no time).
  final DateTime date;
  // COMPLETE, PARTIAL or NOT_OBSERVED.
  final String status;
  final int readings;
  final double? meanMgDl;
  final double tirPercent;
  final double coveragePercent;
}

class GlucoseHourSummary {
  const GlucoseHourSummary({
    required this.hour,
    required this.readings,
    required this.medianMgDl,
    required this.tirPercent,
  });

  final int hour;
  final int readings;
  final double? medianMgDl;
  final double tirPercent;
}

class GlucoseComparisonSummary {
  const GlucoseComparisonSummary({
    required this.status,
    this.meanMgDl,
    this.cvPp,
    this.tirPp,
    this.tbrPp,
    this.tarPp,
    this.gmiPp,
    this.previousCoveragePercent,
  });

  // COMPARED, COMPARED_WITH_LIMITATIONS, NO_PRIOR_DATA or NO_CURRENT_DATA.
  final String status;
  // Current minus previous: mg/dL and percentage points.
  final double? meanMgDl;
  final double? cvPp;
  final double? tirPp;
  final double? tbrPp;
  final double? tarPp;
  final double? gmiPp;
  final double? previousCoveragePercent;

  bool get compared =>
      status == 'COMPARED' || status == 'COMPARED_WITH_LIMITATIONS';
}

// A source with readings in the period that was not used for the metrics.
class GlucoseExcludedSource {
  const GlucoseExcludedSource({
    required this.provider,
    required this.readings,
    required this.inSelectedGaps,
    required this.afterSelectedEnd,
  });

  final GlucoseDataProvider provider;
  final int readings;
  // Its readings inside gaps of the selected source.
  final int inSelectedGaps;
  // Its readings after the selected source's data ends.
  final int afterSelectedEnd;
}

class GlucoseTreatmentTotals {
  const GlucoseTreatmentTotals({
    required this.provider,
    required this.deliveredBoluses,
    required this.deliveredBolusUnits,
    required this.carbEntries,
    required this.carbGrams,
  });

  final GlucoseDataProvider provider;
  final int deliveredBoluses;
  final double deliveredBolusUnits;
  final int carbEntries;
  final double carbGrams;
}

class GlucoseAnalytics {
  const GlucoseAnalytics({
    required this.days,
    required this.timeZone,
    required this.startDate,
    required this.endDate,
    required this.partial,
    required this.provider,
    required this.imported,
    required this.live,
    required this.sourceReason,
    required this.sourceMode,
    required this.excludedSources,
    required this.lastSuccessAt,
    required this.sufficiency,
    required this.sufficiencyReasons,
    required this.readings,
    required this.firstReadingAt,
    required this.lastReadingAt,
    required this.coveragePercent,
    required this.gapCount,
    required this.meanMgDl,
    required this.sdMgDl,
    required this.cvPercent,
    required this.gmiPercent,
    required this.gmiSuppressedReason,
    required this.tirPercent,
    required this.tbrPercent,
    required this.tarPercent,
    required this.ranges,
    required this.patternStatus,
    required this.patterns,
    required this.comparison,
    required this.dayList,
    required this.hours,
    required this.treatments,
    required this.treatmentsCombinedUnavailable,
    required this.meterReadings,
    required this.methodologyVersion,
  });

  static GlucoseAnalytics? fromJson(Map<String, dynamic> json) {
    final period = asJsonMap(json['period']);
    final source = asJsonMap(json['source']);
    final sufficiency = asJsonMap(json['sufficiency']);
    final metrics = asJsonMap(json['metrics']);
    final coverage = asJsonMap(metrics['coverage']);
    final patterns = asJsonMap(json['patterns']);
    final comparison = asJsonMap(json['comparison']);
    final deltas = asJsonMap(comparison['deltas']);
    final previous = asJsonMap(comparison['previous']);
    final treatments = asJsonMap(json['treatments']);
    final days = _int(period['days']);
    final zone = period['timeZone'];
    final start = _date(period['startDate']);
    final end = _date(period['endDate']);
    final status = sufficiency['status'];
    final readings = _int(metrics['readings']);
    if (days == null ||
        zone is! String ||
        start == null ||
        end == null ||
        status is! String ||
        readings == null) {
      return null;
    }
    final ranges = <GlucoseRangeShare>[];
    for (final item in _list(metrics['ranges'])) {
      final map = asJsonMap(item);
      final band = GlucoseBand.fromJson(map['band']);
      final count = _int(map['readings']);
      final percent = _double(map['samplePercent']);
      if (band != null && count != null && percent != null) {
        ranges.add(
          GlucoseRangeShare(band: band, readings: count, percent: percent),
        );
      }
    }
    final findings = <GlucosePatternFinding>[];
    for (final item in _list(patterns['findings'])) {
      final map = asJsonMap(item);
      final kind = map['kind'];
      final threshold = _double(map['thresholdMgDl']);
      final startHour = _int(map['blockStartHour']);
      final endHour = _int(map['blockEndHour']);
      final affected = _int(map['affectedDays']);
      final eligible = _int(map['eligibleDays']);
      final episodes = _int(map['episodes']);
      final median = _double(map['medianEpisodeMinutes']);
      if ((kind == 'LOW' || kind == 'HIGH') &&
          threshold != null &&
          startHour != null &&
          endHour != null &&
          affected != null &&
          eligible != null &&
          episodes != null &&
          median != null) {
        findings.add(
          GlucosePatternFinding(
            low: kind == 'LOW',
            thresholdMgDl: threshold,
            startHour: startHour,
            endHour: endHour,
            affectedDays: affected,
            eligibleDays: eligible,
            episodes: episodes,
            medianMinutes: median,
          ),
        );
      }
    }
    final dayList = <GlucoseDaySummary>[];
    for (final item in _list(json['days'])) {
      final map = asJsonMap(item);
      final date = _date(map['date']);
      final dayStatus = map['status'];
      final count = _int(map['readings']);
      final tir = _double(map['tirPercent']);
      final dayCoverage = _double(map['coveragePercent']);
      if (date != null &&
          dayStatus is String &&
          count != null &&
          tir != null &&
          dayCoverage != null) {
        dayList.add(
          GlucoseDaySummary(
            date: date,
            status: dayStatus,
            readings: count,
            meanMgDl: _double(map['meanMgDl']),
            tirPercent: tir,
            coveragePercent: dayCoverage,
          ),
        );
      }
    }
    final hours = <GlucoseHourSummary>[];
    for (final item in _list(json['hours'])) {
      final map = asJsonMap(item);
      final hour = _int(map['hour']);
      final count = _int(map['readings']);
      final tir = _double(map['tirPercent']);
      if (hour != null && count != null && tir != null) {
        hours.add(
          GlucoseHourSummary(
            hour: hour,
            readings: count,
            medianMgDl: _double(map['medianMgDl']),
            tirPercent: tir,
          ),
        );
      }
    }
    final totals = <GlucoseTreatmentTotals>[];
    for (final item in _list(treatments['sources'])) {
      final map = asJsonMap(item);
      final t = asJsonMap(map['totals']);
      final boluses = _int(t['deliveredBoluses']);
      final units = _double(t['deliveredBolusUnits']);
      final carbs = _int(t['carbEntries']);
      final grams = _double(t['carbGrams']);
      if (boluses != null && units != null && carbs != null && grams != null) {
        totals.add(
          GlucoseTreatmentTotals(
            provider: GlucoseDataProvider.fromJson(map['provider']),
            deliveredBoluses: boluses,
            deliveredBolusUnits: units,
            carbEntries: carbs,
            carbGrams: grams,
          ),
        );
      }
    }
    final comparisonStatus = comparison['status'];
    final excluded = <GlucoseExcludedSource>[];
    for (final item in _list(source['excluded'])) {
      final map = asJsonMap(item);
      final count = _int(map['cgmReadings']);
      if (count != null) {
        excluded.add(
          GlucoseExcludedSource(
            provider: GlucoseDataProvider.fromJson(map['provider']),
            readings: count,
            inSelectedGaps: _int(map['readingsInSelectedGaps']) ?? 0,
            afterSelectedEnd: _int(map['readingsAfterSelectedEnd']) ?? 0,
          ),
        );
      }
    }
    final providerValue = source['provider'];
    return GlucoseAnalytics(
      days: days,
      timeZone: zone,
      startDate: start,
      endDate: end,
      partial: period['partial'] == true,
      provider: providerValue == null
          ? null
          : GlucoseDataProvider.fromJson(providerValue),
      imported: source['kind'] == 'IMPORT',
      live: source['live'] == true,
      sourceReason: source['reason'] is String
          ? source['reason'] as String
          : null,
      sourceMode: source['mode'] is String ? source['mode'] as String : 'AUTO',
      excludedSources: List.unmodifiable(excluded),
      lastSuccessAt: _instant(source['lastSuccessAt']),
      sufficiency: status,
      sufficiencyReasons: List.unmodifiable(
        _list(sufficiency['reasons']).whereType<String>(),
      ),
      readings: readings,
      firstReadingAt: _instant(metrics['firstReadingAt']),
      lastReadingAt: _instant(metrics['lastReadingAt']),
      coveragePercent: _double(coverage['percent']) ?? 0,
      gapCount: _int(coverage['gapCount']) ?? 0,
      meanMgDl: _double(metrics['meanMgDl']),
      sdMgDl: _double(metrics['sdMgDl']),
      cvPercent: _double(metrics['cvPercent']),
      gmiPercent: _double(metrics['gmiPercent']),
      gmiSuppressedReason: metrics['gmiSuppressedReason'] is String
          ? metrics['gmiSuppressedReason'] as String
          : null,
      tirPercent: _double(metrics['tirPercent']),
      tbrPercent: _double(metrics['tbrPercent']),
      tarPercent: _double(metrics['tarPercent']),
      ranges: List.unmodifiable(ranges),
      patternStatus: patterns['status'] is String
          ? patterns['status'] as String
          : 'INSUFFICIENT_EVIDENCE',
      patterns: List.unmodifiable(findings),
      comparison: GlucoseComparisonSummary(
        status: comparisonStatus is String ? comparisonStatus : 'NO_PRIOR_DATA',
        meanMgDl: _double(deltas['meanMgDl']),
        cvPp: _double(deltas['cvPp']),
        tirPp: _double(deltas['tirPp']),
        tbrPp: _double(deltas['tbrPp']),
        tarPp: _double(deltas['tarPp']),
        gmiPp: _double(deltas['gmiPp']),
        previousCoveragePercent: _double(previous['coveragePercent']),
      ),
      dayList: List.unmodifiable(dayList),
      hours: List.unmodifiable(hours),
      treatments: List.unmodifiable(totals),
      treatmentsCombinedUnavailable:
          treatments['combinedUnavailableReason'] ==
          'CROSS_SOURCE_TREATMENTS_UNVERIFIED',
      meterReadings: _int(asJsonMap(json['meter'])['readings']) ?? 0,
      methodologyVersion: json['methodologyVersion'] is String
          ? json['methodologyVersion'] as String
          : '',
    );
  }

  final int days;
  final String timeZone;
  final DateTime startDate;
  final DateTime endDate;
  // Observation ends before the period does (today, or an import's end).
  final bool partial;
  // Source of the CGM metrics; null without data.
  final GlucoseDataProvider? provider;
  final bool imported;
  final bool live;
  // SINGLE_SOURCE, REQUESTED, MULTIPLE_SOURCES_NOT_COMBINED or NO_SOURCE.
  final String? sourceReason;
  // AUTO, NIGHTSCOUT or CARELINK_CSV: how the source was chosen.
  final String sourceMode;
  final List<GlucoseExcludedSource> excludedSources;
  final DateTime? lastSuccessAt;
  // NO_DATA, DESCRIPTIVE or REPRESENTATIVE.
  final String sufficiency;
  final List<String> sufficiencyReasons;
  final int readings;
  final DateTime? firstReadingAt;
  final DateTime? lastReadingAt;
  final double coveragePercent;
  final int gapCount;
  final double? meanMgDl;
  final double? sdMgDl;
  final double? cvPercent;
  // Null unless the period is representative.
  final double? gmiPercent;
  final String? gmiSuppressedReason;
  final double? tirPercent;
  final double? tbrPercent;
  final double? tarPercent;
  final List<GlucoseRangeShare> ranges;
  // DETECTED, NONE_DETECTED or INSUFFICIENT_EVIDENCE.
  final String patternStatus;
  final List<GlucosePatternFinding> patterns;
  final GlucoseComparisonSummary comparison;
  final List<GlucoseDaySummary> dayList;
  final List<GlucoseHourSummary> hours;
  final List<GlucoseTreatmentTotals> treatments;
  final bool treatmentsCombinedUnavailable;
  final int meterReadings;
  final String methodologyVersion;

  bool get hasData => sufficiency != 'NO_DATA' && readings > 0;
  bool get representative => sufficiency == 'REPRESENTATIVE';
  bool get multipleSources => sourceReason == 'MULTIPLE_SOURCES_NOT_COMBINED';
}

List<Object?> _list(Object? value) => value is List ? value : const [];

int? _int(Object? value) => value is int ? value : null;

double? _double(Object? value) =>
    value is num && value.isFinite ? value.toDouble() : null;

DateTime? _instant(Object? value) =>
    value is String ? DateTime.tryParse(value)?.toUtc() : null;

// A local calendar date "yyyy-MM-dd", kept as a date without a zone.
DateTime? _date(Object? value) {
  if (value is! String || !RegExp(r'^\d{4}-\d{2}-\d{2}$').hasMatch(value)) {
    return null;
  }
  final parts = value.split('-').map(int.parse).toList();
  return DateTime(parts[0], parts[1], parts[2]);
}
