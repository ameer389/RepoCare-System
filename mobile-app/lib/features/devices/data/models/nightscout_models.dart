import 'glucose_models.dart';
import 'google_health_models.dart' show asJsonMap;

// Nightscout ("Glucose Insights") connection, sync and glucose types, parsed
// from the backend contract (shared/api-contracts/nightscout.md).
//
// Parsing is strict and conservative: a missing or malformed field becomes
// null. A reading is never defaulted, and a missing treatment amount is never
// turned into zero.

enum NightscoutConnectionState {
  notConnected,
  connected,
  syncing,
  synced,
  noData,
  stale,
  authFailed,
  upstreamError,
  disconnected,
  unknown;

  static NightscoutConnectionState fromJson(Object? value) {
    return switch (value) {
      'NOT_CONNECTED' => notConnected,
      'CONNECTED' => connected,
      'SYNCING' => syncing,
      'SYNCED' => synced,
      'NO_DATA' => noData,
      'STALE' => stale,
      'AUTH_FAILED' => authFailed,
      'UPSTREAM_ERROR' => upstreamError,
      'DISCONNECTED' => disconnected,
      _ => unknown,
    };
  }

  // A stored connection exists (possibly needing a new key). Its data and the
  // connected screen are shown; otherwise the connection form is shown.
  bool get isLinked => switch (this) {
    connected ||
    syncing ||
    synced ||
    noData ||
    stale ||
    authFailed ||
    upstreamError => true,
    notConnected || disconnected || unknown => false,
  };
}

enum NightscoutSyncResultKind {
  success,
  noNewData,
  partial,
  failedAuth,
  failedUpstream,
  failedRateLimited,
  failedStorage,
  unknown;

  // Null when no synchronization has run yet (or the value is missing).
  static NightscoutSyncResultKind? fromJson(Object? value) {
    if (value == null) {
      return null;
    }
    return switch (value) {
      'SUCCESS' => success,
      'NO_NEW_DATA' => noNewData,
      'PARTIAL' => partial,
      'FAILED_AUTH' => failedAuth,
      'FAILED_UPSTREAM' => failedUpstream,
      'FAILED_RATE_LIMITED' => failedRateLimited,
      'FAILED_STORAGE' => failedStorage,
      _ => unknown,
    };
  }
}

// The newest stored, countable reading. Its time is the measurement time,
// separate from the time of the last synchronization.
class NightscoutLatestReading {
  const NightscoutLatestReading({
    required this.recordedAt,
    required this.valueMgDl,
    this.trend,
  });

  // Null unless both the measurement time and a finite, positive value exist.
  static NightscoutLatestReading? fromJson(Object? json) {
    if (json is! Map) {
      return null;
    }
    final map = asJsonMap(json);
    final recordedAt = _instant(map['recordedAt']);
    final value = _number(map['valueMgDl']);
    if (recordedAt == null || value == null || value <= 0) {
      return null;
    }
    return NightscoutLatestReading(
      recordedAt: recordedAt,
      valueMgDl: value,
      trend: GlucoseTrend.fromJson(map['trend']),
    );
  }

  final DateTime recordedAt;
  final double valueMgDl;
  final GlucoseTrend? trend;
}

class NightscoutStatus {
  const NightscoutStatus({
    required this.state,
    this.siteHost,
    this.connectedAt,
    this.lastSyncAt,
    this.lastAttemptAt,
    this.lastSyncResult,
    this.latestReading,
    this.latestReadingAgeMinutes,
    this.automaticSync,
    this.nextSyncAt,
  });

  factory NightscoutStatus.fromJson(Map<String, dynamic> json) {
    final siteHost = json['siteHost'];
    final age = json['latestReadingAgeMinutes'];
    final automatic = json['automaticSync'];
    return NightscoutStatus(
      state: NightscoutConnectionState.fromJson(json['state']),
      siteHost: siteHost is String && siteHost.trim().isNotEmpty
          ? siteHost.trim()
          : null,
      connectedAt: _instant(json['connectedAt']),
      lastSyncAt: _instant(json['lastSyncAt']),
      lastAttemptAt: _instant(json['lastAttemptAt']),
      lastSyncResult: NightscoutSyncResultKind.fromJson(json['lastSyncResult']),
      latestReading: NightscoutLatestReading.fromJson(json['latestReading']),
      latestReadingAgeMinutes: age is num && age.isFinite && age >= 0
          ? age.toInt()
          : null,
      automaticSync: automatic is bool ? automatic : null,
      nextSyncAt: _instant(json['nextSyncAt']),
    );
  }

  static const notConnected = NightscoutStatus(
    state: NightscoutConnectionState.notConnected,
  );

  final NightscoutConnectionState state;
  final String? siteHost;
  final DateTime? connectedAt;
  // When the last successful synchronization finished.
  final DateTime? lastSyncAt;
  // When the last synchronization started (successful or not).
  final DateTime? lastAttemptAt;
  final NightscoutSyncResultKind? lastSyncResult;
  final NightscoutLatestReading? latestReading;
  final int? latestReadingAgeMinutes;
  final bool? automaticSync;
  final DateTime? nextSyncAt;
}

// Outcome of POST /sync.
class NightscoutSyncOutcome {
  const NightscoutSyncOutcome({required this.result, this.status});

  factory NightscoutSyncOutcome.fromJson(Map<String, dynamic> json) {
    final status = json['status'];
    return NightscoutSyncOutcome(
      result:
          NightscoutSyncResultKind.fromJson(json['result']) ??
          NightscoutSyncResultKind.unknown,
      status: status is Map
          ? NightscoutStatus.fromJson(asJsonMap(status))
          : null,
    );
  }

  final NightscoutSyncResultKind result;
  final NightscoutStatus? status;
}

enum NightscoutTreatmentType {
  carbohydrate,
  mealBolus,
  correctionBolus,
  bolus,
  other,
  unknown;

  static NightscoutTreatmentType fromJson(Object? value) {
    return switch (value) {
      'CARBOHYDRATE' => carbohydrate,
      'MEAL_BOLUS' => mealBolus,
      'CORRECTION_BOLUS' => correctionBolus,
      'BOLUS' => bolus,
      'OTHER' => other,
      _ => unknown,
    };
  }
}

enum NightscoutBolusInitiation {
  automatic,
  unknown;

  // AUTOMATIC only with explicit evidence; null for events without insulin.
  static NightscoutBolusInitiation? fromJson(Object? value) {
    return switch (value) {
      'AUTOMATIC' => automatic,
      'UNKNOWN' => unknown,
      _ => null,
    };
  }
}

class NightscoutTreatment {
  const NightscoutTreatment({
    required this.occurredAt,
    required this.type,
    this.carbsGrams,
    this.insulinUnits,
    this.insulinMeasure,
    this.bolusInitiation,
  });

  // Null without a valid time. Amounts stay null when absent (never 0).
  static NightscoutTreatment? fromJson(Map<String, dynamic> json) {
    final occurredAt = _instant(json['occurredAt']);
    if (occurredAt == null) {
      return null;
    }
    final measure = json['insulinMeasure'];
    return NightscoutTreatment(
      occurredAt: occurredAt,
      type: NightscoutTreatmentType.fromJson(json['type']),
      carbsGrams: _nonNegative(json['carbsGrams']),
      insulinUnits: _nonNegative(json['insulinUnits']),
      insulinMeasure: measure is String && measure.isNotEmpty ? measure : null,
      bolusInitiation: NightscoutBolusInitiation.fromJson(
        json['bolusInitiation'],
      ),
    );
  }

  final DateTime occurredAt;
  final NightscoutTreatmentType type;
  final double? carbsGrams;
  final double? insulinUnits;
  final String? insulinMeasure;
  final NightscoutBolusInitiation? bolusInitiation;
}

// GET /glucose: stored readings for display (no statistics) and treatments.
class NightscoutGlucoseData {
  const NightscoutGlucoseData({
    required this.history,
    required this.treatments,
  });

  static NightscoutGlucoseData? fromJson(
    Map<String, dynamic> json,
    GlucosePeriod requested,
  ) {
    final history = GlucoseHistory.fromJson(json, requested);
    if (history == null) {
      return null;
    }
    final raw = json['treatments'];
    final treatments =
        (raw is List ? raw : const <Object>[])
            .map((item) => NightscoutTreatment.fromJson(asJsonMap(item)))
            .whereType<NightscoutTreatment>()
            .toList()
          ..sort((a, b) => a.occurredAt.compareTo(b.occurredAt));
    return NightscoutGlucoseData(
      history: history,
      treatments: List.unmodifiable(treatments),
    );
  }

  final GlucoseHistory history;
  final List<NightscoutTreatment> treatments;
}

class NightscoutCollectionCoverage {
  const NightscoutCollectionCoverage({
    this.coverageFrom,
    this.coverageTo,
    this.lastSuccessAt,
  });

  factory NightscoutCollectionCoverage.fromJson(Object? json) {
    final map = asJsonMap(json);
    return NightscoutCollectionCoverage(
      coverageFrom: _instant(map['coverageFrom']),
      coverageTo: _instant(map['coverageTo']),
      lastSuccessAt: _instant(map['lastSuccessAt']),
    );
  }

  final DateTime? coverageFrom;
  final DateTime? coverageTo;
  final DateTime? lastSuccessAt;
}

// GET /coverage: what RepoCare actually holds.
class NightscoutCoverage {
  const NightscoutCoverage({
    required this.readings,
    required this.treatments,
    this.initialHistoryDays,
    this.availableHistoryDays,
  });

  factory NightscoutCoverage.fromJson(Map<String, dynamic> json) {
    final initial = json['initialHistoryDays'];
    return NightscoutCoverage(
      initialHistoryDays: initial is num && initial.isFinite
          ? initial.toInt()
          : null,
      availableHistoryDays: _nonNegative(json['availableHistoryDays']),
      readings: NightscoutCollectionCoverage.fromJson(json['readings']),
      treatments: NightscoutCollectionCoverage.fromJson(json['treatments']),
    );
  }

  final int? initialHistoryDays;
  // Null without readings.
  final double? availableHistoryDays;
  final NightscoutCollectionCoverage readings;
  final NightscoutCollectionCoverage treatments;
}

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

double? _nonNegative(Object? value) {
  final number = _number(value);
  return number == null || number < 0 ? null : number;
}
