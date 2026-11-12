// Models for the Google Health backend contract
// (shared/api-contracts/google-health.md). Unknown values never fail parsing:
// they map to an explicit "unknown" state instead of a guessed one.

enum GoogleHealthConnectionStatus {
  notConnected,
  connected,
  needsReauth,
  disconnected,
  unknown;

  static GoogleHealthConnectionStatus fromBackend(String? value) {
    return switch (value?.trim().toUpperCase()) {
      'NOT_CONNECTED' => GoogleHealthConnectionStatus.notConnected,
      'CONNECTED' => GoogleHealthConnectionStatus.connected,
      'NEEDS_REAUTH' => GoogleHealthConnectionStatus.needsReauth,
      'DISCONNECTED' => GoogleHealthConnectionStatus.disconnected,
      _ => GoogleHealthConnectionStatus.unknown,
    };
  }

  // Connected or waiting for reconnection: stored data and sync state exist.
  bool get isLinked =>
      this == GoogleHealthConnectionStatus.connected ||
      this == GoogleHealthConnectionStatus.needsReauth;
}

// Per-metric availability. NO_DATA is never shown as zero; UNKNOWN means the
// backend has not determined availability yet (e.g. backfill in progress).
enum GoogleHealthAvailability {
  hasData,
  noData,
  unknown,
  notGranted,
  unsupported,
  error;

  static GoogleHealthAvailability fromBackend(String? value) {
    return switch (value?.trim().toUpperCase()) {
      'HAS_DATA' => GoogleHealthAvailability.hasData,
      'NO_DATA' => GoogleHealthAvailability.noData,
      'NOT_GRANTED' => GoogleHealthAvailability.notGranted,
      'UNSUPPORTED' => GoogleHealthAvailability.unsupported,
      'ERROR' => GoogleHealthAvailability.error,
      _ => GoogleHealthAvailability.unknown,
    };
  }
}

enum GoogleHealthSyncResultKind {
  success,
  partial,
  skippedRecent,
  unknown;

  static GoogleHealthSyncResultKind fromBackend(String? value) {
    return switch (value?.trim().toUpperCase()) {
      'SUCCESS' => GoogleHealthSyncResultKind.success,
      'PARTIAL' => GoogleHealthSyncResultKind.partial,
      'SKIPPED_RECENT' => GoogleHealthSyncResultKind.skippedRecent,
      _ => GoogleHealthSyncResultKind.unknown,
    };
  }
}

// Where a value came from. Manual entries are never presented as wearable
// measurements.
enum HealthDataOrigin {
  wearable,
  phone,
  manual,
  derived,
  other;

  static HealthDataOrigin fromBackend(String? value) {
    return switch (value?.trim().toUpperCase()) {
      'WEARABLE' => HealthDataOrigin.wearable,
      'PHONE' => HealthDataOrigin.phone,
      'MANUAL' => HealthDataOrigin.manual,
      'DERIVED' => HealthDataOrigin.derived,
      _ => HealthDataOrigin.other,
    };
  }
}

class GoogleHealthMetricStatus {
  const GoogleHealthMetricStatus({
    required this.metric,
    required this.availability,
    this.syncedThrough,
    this.lastSuccessAt,
  });

  factory GoogleHealthMetricStatus.fromJson(Map<String, dynamic> json) {
    return GoogleHealthMetricStatus(
      metric: json['metric'] as String? ?? '',
      availability: GoogleHealthAvailability.fromBackend(
        json['availability'] as String?,
      ),
      syncedThrough: _dateTime(json['syncedThrough']),
      lastSuccessAt: _dateTime(json['lastSuccessAt']),
    );
  }

  final String metric;
  final GoogleHealthAvailability availability;
  final DateTime? syncedThrough;
  final DateTime? lastSuccessAt;
}

class GoogleHealthStatus {
  const GoogleHealthStatus({
    required this.status,
    this.connectedAt,
    this.lastSyncAt,
    this.lastSyncResult = GoogleHealthSyncResultKind.unknown,
    this.grantedScopes = const [],
    this.metrics = const [],
  });

  factory GoogleHealthStatus.fromJson(Map<String, dynamic> json) {
    return GoogleHealthStatus(
      status: GoogleHealthConnectionStatus.fromBackend(
        json['status'] as String?,
      ),
      connectedAt: _dateTime(json['connectedAt']),
      lastSyncAt: _dateTime(json['lastSyncAt']),
      lastSyncResult: GoogleHealthSyncResultKind.fromBackend(
        json['lastSyncResult'] as String?,
      ),
      grantedScopes: _strings(json['grantedScopes']),
      metrics: _list(json['metrics'])
          .map(GoogleHealthMetricStatus.fromJson)
          .where((metric) => metric.metric.isNotEmpty)
          .toList(growable: false),
    );
  }

  final GoogleHealthConnectionStatus status;
  final DateTime? connectedAt;
  final DateTime? lastSyncAt;
  final GoogleHealthSyncResultKind lastSyncResult;
  final List<String> grantedScopes;
  final List<GoogleHealthMetricStatus> metrics;

  GoogleHealthAvailability availabilityOf(String metric) {
    for (final item in metrics) {
      if (item.metric == metric) {
        return item.availability;
      }
    }
    return GoogleHealthAvailability.unknown;
  }
}

class GoogleHealthSyncResult {
  const GoogleHealthSyncResult({
    required this.result,
    this.lastSyncAt,
    this.syncedMetrics = const [],
    this.pendingMetrics = const [],
    this.failedMetrics = const [],
    this.storedRecords = 0,
  });

  factory GoogleHealthSyncResult.fromJson(Map<String, dynamic> json) {
    return GoogleHealthSyncResult(
      result: GoogleHealthSyncResultKind.fromBackend(json['result'] as String?),
      lastSyncAt: _dateTime(json['lastSyncAt']),
      syncedMetrics: _strings(json['syncedMetrics']),
      pendingMetrics: _strings(json['pendingMetrics']),
      failedMetrics: _strings(json['failedMetrics']),
      storedRecords: (json['storedRecords'] as num?)?.toInt() ?? 0,
    );
  }

  final GoogleHealthSyncResultKind result;
  final DateTime? lastSyncAt;
  final List<String> syncedMetrics;
  final List<String> pendingMetrics;
  final List<String> failedMetrics;
  final int storedRecords;
}

// Response of POST /devices/google-health/connect.
class GoogleHealthAuthorization {
  const GoogleHealthAuthorization({required this.url, this.expiresAt});

  static GoogleHealthAuthorization? fromJson(Map<String, dynamic> json) {
    final url = Uri.tryParse(json['authorizationUrl'] as String? ?? '');
    if (url == null || !url.hasScheme) {
      return null;
    }
    return GoogleHealthAuthorization(
      url: url,
      expiresAt: _dateTime(json['expiresAt']),
    );
  }

  final Uri url;
  final DateTime? expiresAt;

  // Only Google's own HTTPS consent page is ever opened.
  bool get isGoogleConsentPage =>
      url.scheme == 'https' && url.host == 'accounts.google.com';
}

// Result code in the app return link
// (repocare://devices/google-health?result=...). It is only a hint: the app
// always confirms the outcome with GET /status.
enum GoogleHealthAuthorizationResult {
  connected,
  denied,
  accountNotLinked,
  alreadyLinked,
  insufficientScope,
  invalidState,
  error;

  static GoogleHealthAuthorizationResult? fromQuery(String? value) {
    return switch (value?.trim().toLowerCase()) {
      null || '' => null,
      'connected' => GoogleHealthAuthorizationResult.connected,
      'denied' => GoogleHealthAuthorizationResult.denied,
      'account_not_linked' => GoogleHealthAuthorizationResult.accountNotLinked,
      'already_linked' => GoogleHealthAuthorizationResult.alreadyLinked,
      'insufficient_scope' => GoogleHealthAuthorizationResult.insufficientScope,
      'invalid_state' => GoogleHealthAuthorizationResult.invalidState,
      _ => GoogleHealthAuthorizationResult.error,
    };
  }
}

// Latest known value of a metric, as shown on the Google Health screen.
sealed class HealthLatestValue {
  const HealthLatestValue({required this.origin});

  final HealthDataOrigin origin;
}

class DailyMetricValue extends HealthLatestValue {
  const DailyMetricValue({
    required this.metric,
    required this.date,
    required this.value,
    required super.origin,
    this.unit,
  });

  static DailyMetricValue? fromJson(Map<String, dynamic> json) {
    final date = DateTime.tryParse(json['date'] as String? ?? '');
    final value = (json['value'] as num?)?.toDouble();
    if (date == null || value == null) {
      return null;
    }
    return DailyMetricValue(
      metric: json['metric'] as String? ?? '',
      date: date,
      value: value,
      unit: json['unit'] as String?,
      origin: HealthDataOrigin.fromBackend(json['origin'] as String?),
    );
  }

  final String metric;
  // Calendar day of the value (the user's local day as reported by Google).
  final DateTime date;
  final double value;
  final String? unit;
}

class HealthSessionValue extends HealthLatestValue {
  const HealthSessionValue({
    required this.sessionType,
    required this.startTime,
    required this.endTime,
    required super.origin,
    this.durationMinutes,
    this.labels = const {},
  });

  static HealthSessionValue? fromJson(Map<String, dynamic> json) {
    final start = _dateTime(json['startTime']);
    final end = _dateTime(json['endTime']);
    if (start == null || end == null) {
      return null;
    }
    return HealthSessionValue(
      sessionType: json['sessionType'] as String? ?? '',
      startTime: start,
      endTime: end,
      durationMinutes: (json['durationMinutes'] as num?)?.toDouble(),
      labels: _stringMap(json['labels']),
      origin: HealthDataOrigin.fromBackend(json['origin'] as String?),
    );
  }

  final String sessionType;
  final DateTime startTime;
  final DateTime endTime;
  final double? durationMinutes;
  final Map<String, String> labels;

  double get minutes =>
      durationMinutes ?? endTime.difference(startTime).inSeconds / 60;
}

// One stored bucket summary (hourly for heart rate).
class HealthSampleSummaryValue extends HealthLatestValue {
  const HealthSampleSummaryValue({
    required this.start,
    required this.end,
    required this.average,
    required super.origin,
    this.min,
    this.max,
  });

  static HealthSampleSummaryValue? fromJson(Map<String, dynamic> json) {
    final start = _dateTime(json['start']);
    final end = _dateTime(json['end']);
    final average = (json['avg'] as num?)?.toDouble();
    if (start == null || end == null || average == null) {
      return null;
    }
    return HealthSampleSummaryValue(
      start: start,
      end: end,
      average: average,
      min: (json['min'] as num?)?.toDouble(),
      max: (json['max'] as num?)?.toDouble(),
      origin: HealthDataOrigin.fromBackend(json['origin'] as String?),
    );
  }

  final DateTime start;
  final DateTime end;
  final double average;
  final double? min;
  final double? max;
}

DateTime? _dateTime(Object? value) {
  return value is String ? DateTime.tryParse(value) : null;
}

List<String> _strings(Object? value) {
  return value is List
      ? value.whereType<String>().toList(growable: false)
      : const [];
}

List<Map<String, dynamic>> _list(Object? value) {
  return value is List
      ? value.map(asJsonMap).toList(growable: false)
      : const [];
}

Map<String, String> _stringMap(Object? value) {
  if (value is! Map) {
    return const {};
  }
  return {
    for (final entry in value.entries)
      if (entry.value != null) entry.key.toString(): entry.value.toString(),
  };
}

Map<String, dynamic> asJsonMap(Object? value) {
  if (value is Map<String, dynamic>) {
    return value;
  }
  if (value is Map) {
    return value.map((key, value) => MapEntry(key.toString(), value));
  }
  return const <String, dynamic>{};
}
