import 'google_health_models.dart' show asJsonMap;

// Typed views of the Medtronic backend API (shared/api-contracts/medtronic.md).
// Parsing is strict and conservative: a missing or malformed field becomes
// null or is dropped. No value is ever guessed, filled in, or defaulted to a
// plausible reading. The app never receives CareLink tokens or the username.

enum MedtronicConnectionStatus {
  notConnected,
  connected,
  needsReauth,
  disconnected,
  unknown;

  static MedtronicConnectionStatus fromJson(Object? value) {
    return switch (value) {
      'NOT_CONNECTED' => notConnected,
      'CONNECTED' => connected,
      'NEEDS_REAUTH' => needsReauth,
      'DISCONNECTED' => disconnected,
      _ => unknown,
    };
  }

  // Whether this account has (or had) a Medtronic link, so its stored history
  // is worth showing. A never-connected account has none.
  bool get hasHistory =>
      this == connected || this == needsReauth || this == disconnected;
}

class MedtronicStatus {
  const MedtronicStatus({
    required this.status,
    this.statusReason,
    this.connectedAt,
    this.disconnectedAt,
    this.lastSyncAt,
    this.lastSyncResult,
    this.automaticSync = false,
  });

  factory MedtronicStatus.fromJson(Map<String, dynamic> json) {
    return MedtronicStatus(
      status: MedtronicConnectionStatus.fromJson(json['status']),
      statusReason: _string(json['statusReason']),
      connectedAt: _instant(json['connectedAt']),
      disconnectedAt: _instant(json['disconnectedAt']),
      lastSyncAt: _instant(json['lastSyncAt']),
      lastSyncResult: _string(json['lastSyncResult']),
      // Only an explicit true: an older backend without the field does not sync on its own.
      automaticSync: json['automaticSync'] == true,
    );
  }

  final MedtronicConnectionStatus status;
  final String? statusReason;
  final DateTime? connectedAt;
  final DateTime? disconnectedAt;
  final DateTime? lastSyncAt;
  // SUCCESS, NO_NEW_DATA, NO_DATA, UPSTREAM_STALE or FAILED_<code>.
  final String? lastSyncResult;

  bool get lastSyncFailed => lastSyncResult?.startsWith('FAILED_') ?? false;

  // Whether this backend syncs connected accounts on its own (background scheduler).
  final bool automaticSync;

  // Connected, but no sync has reached a terminal outcome yet: the first
  // readings are still to come. Decided by [lastSyncResult] (written only when a
  // sync has finished, after its readings are stored), never by [lastSyncAt]
  // alone: that field holds when a sync STARTED.
  bool get awaitingFirstSync =>
      status == MedtronicConnectionStatus.connected && lastSyncResult == null;
}

// The Medtronic login page for a started authorization. Opening it does not
// connect anything by itself: the backend confirms the connection.
class MedtronicAuthorization {
  const MedtronicAuthorization({required this.url, this.expiresAt});

  // Null when the URL is missing or malformed (see [_safeUrlText]).
  static MedtronicAuthorization? fromJson(Map<String, dynamic> json) {
    final raw = _string(json['authorizationUrl']);
    final url =
        raw != null && _safeUrlText.hasMatch(raw) && !_encodedAuthority(raw)
        ? Uri.tryParse(raw)
        : null;
    if (url == null) {
      return null;
    }
    return MedtronicAuthorization(
      url: url,
      expiresAt: _instant(json['expiresAt']),
    );
  }

  final Uri url;
  final DateTime? expiresAt;

  // Only Medtronic's own HTTPS sign-in hosts are ever opened. The bridge
  // discovers the exact host at runtime, so this is the same suffix rule the
  // bridge applies to CareLink token hosts (minimed.eu, minimed.com).
  bool get isMedtronicSignInPage => isAllowedMedtronicSignInUrl(url);
}

const medtronicSignInHostSuffixes = ['minimed.eu', 'minimed.com'];

// Strict check for a URL the app will hand to the system browser: https only,
// no credentials, default port, a well-formed DNS hostname, and a host that is
// one of [medtronicSignInHostSuffixes] or a subdomain of one. Lookalikes such
// as minimed.eu.example.com or evilminimed.com fail the suffix match;
// user@host tricks fail the credentials check.
bool isAllowedMedtronicSignInUrl(Uri url) {
  if (url.scheme != 'https' || !url.hasAuthority || url.userInfo.isNotEmpty) {
    return false;
  }
  if (url.hasPort && url.port != 443) {
    return false;
  }
  final host = url.host.toLowerCase();
  if (host.isEmpty || host.length > 253) {
    return false;
  }
  // Every label is a plain LDH label: no empty labels (".minimed.eu",
  // "a..minimed.eu", trailing dot), no IP literals, no percent-encoding.
  if (!host.split('.').every(_hostLabel.hasMatch) || _ipv4.hasMatch(host)) {
    return false;
  }
  return medtronicSignInHostSuffixes.any(
    (suffix) => host == suffix || host.endsWith('.$suffix'),
  );
}

// Percent-encoding in the authority (e.g. minimed%2Eeu) is decoded by the
// parser; a genuine sign-in URL never uses it, so it is refused outright.
bool _encodedAuthority(String raw) {
  final start = raw.indexOf('://');
  if (start < 0) {
    return false;
  }
  final rest = raw.substring(start + 3);
  final end = rest.indexOf(RegExp(r'[/?#]'));
  return (end < 0 ? rest : rest.substring(0, end)).contains('%');
}

final _hostLabel = RegExp(r'^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$');
final _ipv4 = RegExp(r'^[0-9.]+$');
// Printable ASCII only, without backslashes: rejects whitespace, control
// characters, Unicode lookalikes, and backslashes (which browsers read as "/").
final _safeUrlText = RegExp(r'^[\x21-\x5B\x5D-\x7E]+$');

// CareLink's reported trend for exactly one reading. Never inferred.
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

  static GlucoseTrend? fromJson(Object? value) {
    return switch (value) {
      'TripleUp' => tripleUp,
      'DoubleUp' => doubleUp,
      'SingleUp' => singleUp,
      'FortyFiveUp' => fortyFiveUp,
      'Flat' => flat,
      'FortyFiveDown' => fortyFiveDown,
      'SingleDown' => singleDown,
      'DoubleDown' => doubleDown,
      'TripleDown' => tripleDown,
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

// A reading older than this is not presented as current (same rule as the backend).
const Duration medtronicStaleAfter = Duration(minutes: 15);

class LatestGlucose {
  const LatestGlucose({
    required this.stale,
    this.reading,
    this.ageMinutes,
    this.lastSyncAt,
  });

  factory LatestGlucose.fromJson(Map<String, dynamic> json) {
    final raw = json['reading'];
    final reading = raw is Map ? GlucoseReading.fromJson(asJsonMap(raw)) : null;
    return LatestGlucose(
      reading: reading,
      // Missing or unreadable means "do not present as current".
      stale: reading == null || json['stale'] != false,
      ageMinutes: _int(json['ageMinutes']),
      lastSyncAt: _instant(json['lastSyncAt']),
    );
  }

  final GlucoseReading? reading;
  final bool stale;
  final int? ageMinutes;
  final DateTime? lastSyncAt;

  // Age of the reading at [now], from the phone clock. A reading stamped slightly
  // in the future (the pump clock runs a little fast) counts as zero, never negative.
  Duration? ageAt(DateTime now) {
    final recordedAt = reading?.recordedAt;
    if (recordedAt == null) {
      return null;
    }
    final age = now.toUtc().difference(recordedAt);
    return age.isNegative ? Duration.zero : age;
  }

  // Not current at [now]: the backend said so when it was loaded, or it has
  // since grown older than [medtronicStaleAfter]. Never turns fresh again by itself.
  bool staleAt(DateTime now) {
    final age = ageAt(now);
    return stale || age == null || age > medtronicStaleAfter;
  }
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

class MedtronicSyncResult {
  const MedtronicSyncResult({
    required this.result,
    this.added = 0,
    this.updated = 0,
    this.newestReadingAt,
  });

  factory MedtronicSyncResult.fromJson(Map<String, dynamic> json) {
    return MedtronicSyncResult(
      result: _string(json['result']) ?? 'UNKNOWN',
      added: _int(json['added']) ?? 0,
      updated: _int(json['updated']) ?? 0,
      newestReadingAt: _instant(json['newestReadingAt']),
    );
  }

  // SUCCESS, NO_NEW_DATA, NO_DATA or UPSTREAM_STALE.
  final String result;
  final int added;
  final int updated;
  final DateTime? newestReadingAt;
}

String? _string(Object? value) =>
    value is String && value.isNotEmpty ? value : null;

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
