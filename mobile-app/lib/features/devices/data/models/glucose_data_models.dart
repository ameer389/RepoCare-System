import 'glucose_models.dart';
import 'google_health_models.dart' show asJsonMap;

// Source-aware glucose data (/glucose/sources, /glucose/history and the
// CareLink CSV import). Parsing is strict: unknown or malformed values become
// null or are dropped, never guessed.

enum GlucoseDataProvider {
  nightscout,
  carelinkCsv,
  other;

  static GlucoseDataProvider fromJson(Object? value) => switch (value) {
    'NIGHTSCOUT' => nightscout,
    'CARELINK_CSV' => carelinkCsv,
    _ => other,
  };
}

// One stored source. Imports are never live: they only change when the user
// imports another file.
class GlucoseSourceSummary {
  const GlucoseSourceSummary({
    required this.provider,
    required this.imported,
    this.sourceId,
    this.timeZone,
    this.readingsFrom,
    this.readingsTo,
    this.lastSuccessAt,
  });

  factory GlucoseSourceSummary.fromJson(Map<String, dynamic> json) {
    final readings = asJsonMap(json['readings']);
    final treatments = asJsonMap(json['treatments']);
    final readingsSuccess = _instant(readings['lastSuccessAt']);
    final treatmentsSuccess = _instant(treatments['lastSuccessAt']);
    final timeZone = json['timeZone'];
    final sourceId = json['sourceId'];
    return GlucoseSourceSummary(
      provider: GlucoseDataProvider.fromJson(json['provider']),
      imported: json['kind'] == 'IMPORT',
      sourceId: sourceId is String && sourceId.isNotEmpty ? sourceId : null,
      timeZone: timeZone is String && timeZone.isNotEmpty ? timeZone : null,
      readingsFrom: _instant(readings['coverageFrom']),
      readingsTo: _instant(readings['coverageTo']),
      lastSuccessAt: _latest(readingsSuccess, treatmentsSuccess),
    );
  }

  final GlucoseDataProvider provider;
  final bool imported;
  // The connection (Nightscout site) or imported device; opaque.
  final String? sourceId;
  // IANA zone the latest import was read in (imports only).
  final String? timeZone;
  // Observation span of the stored readings (not the import time).
  final DateTime? readingsFrom;
  final DateTime? readingsTo;
  // Last complete import or synchronization.
  final DateTime? lastSuccessAt;
}

class GlucoseSourcesData {
  const GlucoseSourcesData(this.sources);

  factory GlucoseSourcesData.fromJson(Map<String, dynamic> json) {
    final raw = json['sources'];
    return GlucoseSourcesData(
      List.unmodifiable(
        (raw is List ? raw : const <Object>[]).map(
          (item) => GlucoseSourceSummary.fromJson(asJsonMap(item)),
        ),
      ),
    );
  }

  final List<GlucoseSourceSummary> sources;

  bool get hasData => sources.any((source) => source.readingsTo != null);

  // The CareLink import source with the newest data, if any.
  GlucoseSourceSummary? get latestImport {
    GlucoseSourceSummary? best;
    for (final source in sources) {
      if (source.provider != GlucoseDataProvider.carelinkCsv) {
        continue;
      }
      final to = source.readingsTo;
      final bestTo = best?.readingsTo;
      if (best == null ||
          (to != null && (bestTo == null || to.isAfter(bestTo)))) {
        best = source;
      }
    }
    return best;
  }
}

// Reconciled history of every source for one window.
class UnifiedGlucoseHistory {
  const UnifiedGlucoseHistory({
    required this.history,
    required this.providers,
    required this.meterCount,
    required this.uncertainCount,
    this.dataFrom,
    this.dataTo,
    this.latest,
    this.latestProvider,
  });

  static UnifiedGlucoseHistory? fromJson(
    Map<String, dynamic> json,
    GlucosePeriod period,
  ) {
    final history = GlucoseHistory.fromJson(json, period);
    if (history == null) {
      return null;
    }
    final providers = <GlucoseDataProvider>{};
    final raw = json['readings'];
    GlucoseReading? latest;
    GlucoseDataProvider? latestProvider;
    for (final item in raw is List ? raw : const <Object>[]) {
      final map = asJsonMap(item);
      final provider = GlucoseDataProvider.fromJson(map['provider']);
      providers.add(provider);
      final reading = GlucoseReading.fromJson(map);
      if (reading != null &&
          (latest == null || reading.recordedAt.isAfter(latest.recordedAt))) {
        latest = reading;
        latestProvider = provider;
      }
    }
    final meter = json['meterReadings'];
    final uncertain = asJsonMap(json['uncertain']);
    return UnifiedGlucoseHistory(
      history: history,
      providers: Set.unmodifiable(providers),
      meterCount: meter is List ? meter.length : 0,
      uncertainCount:
          (_int(uncertain['readings']) ?? 0) +
          (_int(uncertain['insulin']) ?? 0) +
          (_int(uncertain['carbs']) ?? 0),
      dataFrom: _instant(json['dataFrom']),
      dataTo: _instant(json['dataTo']),
      latest: latest,
      latestProvider: latestProvider,
    );
  }

  // CGM readings only; meter values are never part of the CGM line.
  final GlucoseHistory history;
  final Set<GlucoseDataProvider> providers;
  final int meterCount;
  // Values that differ between sources at one moment and are not counted.
  final int uncertainCount;
  // Earliest and latest stored reading of any source (may lie outside the
  // window).
  final DateTime? dataFrom;
  final DateTime? dataTo;
  // Newest CGM reading of this window and its source.
  final GlucoseReading? latest;
  final GlucoseDataProvider? latestProvider;
}

enum CareLinkImportOutcome { succeeded, alreadyImported, partialFailure }

// Safe counts of one import: no values, names or device identifiers.
class CareLinkImportResult {
  const CareLinkImportResult({
    required this.outcome,
    required this.timeZone,
    required this.accepted,
    required this.updated,
    required this.duplicate,
    required this.rejected,
    required this.unsupported,
    required this.uncertain,
    required this.failed,
    required this.insulinComplete,
    this.observedFrom,
    this.observedTo,
    this.importedAt,
  });

  static CareLinkImportResult? fromJson(Map<String, dynamic> json) {
    final outcome = switch (json['result']) {
      'SUCCEEDED' => CareLinkImportOutcome.succeeded,
      'ALREADY_IMPORTED' => CareLinkImportOutcome.alreadyImported,
      'PARTIAL_FAILURE' => CareLinkImportOutcome.partialFailure,
      _ => null,
    };
    final totals = asJsonMap(json['totals']);
    final timeZone = json['timeZone'];
    if (outcome == null || timeZone is! String || totals.isEmpty) {
      return null;
    }
    int count(String key) => _int(totals[key]) ?? 0;
    return CareLinkImportResult(
      outcome: outcome,
      timeZone: timeZone,
      accepted: count('accepted'),
      updated: count('updated'),
      duplicate: count('duplicate'),
      rejected: count('rejected'),
      unsupported: count('unsupported'),
      uncertain: count('uncertain'),
      failed: count('failed'),
      // Only an explicit true counts as complete.
      insulinComplete: json['insulinComplete'] == true,
      observedFrom: _instant(json['observedFrom']),
      observedTo: _instant(json['observedTo']),
      importedAt: _instant(json['importedAt']),
    );
  }

  final CareLinkImportOutcome outcome;
  final String timeZone;
  final int accepted;
  final int updated;
  final int duplicate;
  final int rejected;
  final int unsupported;
  final int uncertain;
  final int failed;
  final bool insulinComplete;
  final DateTime? observedFrom;
  final DateTime? observedTo;
  final DateTime? importedAt;
}

DateTime? _instant(Object? value) =>
    value is String ? DateTime.tryParse(value)?.toUtc() : null;

DateTime? _latest(DateTime? a, DateTime? b) {
  if (a == null) {
    return b;
  }
  if (b == null) {
    return a;
  }
  return a.isAfter(b) ? a : b;
}

int? _int(Object? value) =>
    value is num && value.isFinite ? value.toInt() : null;
