import '../../devices/data/models/google_health_models.dart';
import '../../devices/data/models/nightscout_models.dart';
import '../../devices/presentation/widgets/nightscout_formatting.dart';
import '../data/models/latest_sensor_readings_response.dart';

// Chooses which health readings the dashboard may show, and from which
// source. Pure and deterministic: no I/O, the clock is passed in. A metric is
// returned only when a real, valid and recent enough value exists; nothing is
// ever defaulted, so a missing metric simply has no card.

enum DashboardVitalMetric { heartRate, spo2, bodyTemperature, sleep, glucose }

enum DashboardVitalSource { repoCareBand, googleHealth, nightscout }

/// What the value is, so the card never presents an average or a session as
/// a measurement taken now.
enum DashboardVitalKind {
  /// One measurement at [DashboardVital.time] (RepoCare Band).
  measurement,

  /// Average of one stored hour; [DashboardVital.time] is the hour's end.
  hourlyAverage,

  /// Average of one calendar day; [DashboardVital.time] is that day.
  dailyAverage,

  /// Duration of a completed sleep session, in minutes;
  /// [DashboardVital.time] is when it ended.
  sleepSession,

  /// One continuous-glucose reading at [DashboardVital.time] (mg/dL).
  glucoseReading,
}

class DashboardVital {
  const DashboardVital({
    required this.metric,
    required this.source,
    required this.kind,
    required this.value,
    required this.unit,
    required this.time,
  });

  final DashboardVitalMetric metric;
  final DashboardVitalSource source;
  final DashboardVitalKind kind;
  final double value;

  /// Backend unit (`bpm`, `percent`, `celsius`, `mg/dL`, `min`).
  final String unit;
  final DateTime time;

  /// The first instant after the reading's inclusive freshness window.
  DateTime get expiresAt => switch (kind) {
    DashboardVitalKind.dailyAverage => DateTime(
      time.year,
      time.month,
      time.day + 2,
    ),
    _ => time.add(
      switch (kind) {
            DashboardVitalKind.sleepSession => dashboardSleepMaxAge,
            DashboardVitalKind.glucoseReading => nightscoutFreshnessLimit,
            _ => dashboardMeasurementMaxAge,
          } +
          const Duration(microseconds: 1),
    ),
  };
}

/// Google Health and Nightscout values loaded for the dashboard. A null field
/// means "nothing to show" (not linked, no data, or the request failed).
class DashboardExternalReadings {
  const DashboardExternalReadings({
    this.googleHealthLinked = false,
    this.nightscoutLinked = false,
    this.heartRateSummaries = const [],
    this.spo2Days = const [],
    this.sleepSessions = const [],
    this.nightscout,
  });

  static const none = DashboardExternalReadings();

  final bool googleHealthLinked;
  final bool nightscoutLinked;
  final List<HealthSampleSummaryValue> heartRateSummaries;
  final List<DailyMetricValue> spo2Days;
  final List<HealthSessionValue> sleepSessions;
  final NightscoutStatus? nightscout;

  bool get anySourceLinked => googleHealthLinked || nightscoutLinked;
}

// ---- Freshness rules (one per kind of value) ----

/// A single measurement (band reading or Google Health hourly heart rate) is
/// shown for a day, always with its age ("5 minutes ago", "3 hours ago").
const dashboardMeasurementMaxAge = Duration(hours: 24);

/// A completed sleep session is shown until 36 hours after it ended, so last
/// night's sleep stays visible for the whole following day.
const dashboardSleepMaxAge = Duration(hours: 36);

/// Longest plausible sleep session; longer ones are treated as invalid.
const dashboardSleepMaxDuration = Duration(hours: 24);

/// Clock skew tolerated for a time slightly in the future (same as the
/// backend accepts for sensor submissions).
const dashboardFutureSkew = Duration(minutes: 5);

// Glucose reuses the Nightscout policy: [nightscoutReadingIsCurrent]
// (at most 15 minutes old and not STALE on the backend).

// Google Health writes its own "latest" documents into sensor readings when a
// backend flag is on. They are daily averages or hourly samples, not band
// measurements, so they are read from the Google Health endpoints instead.
const _googleHealthDeviceId = 'google-health';
const _externalApiSource = 'EXTERNAL_API';

/// The metrics the dashboard shows, in display order. At most one per metric.
List<DashboardVital> selectDashboardVitals({
  required List<SensorReadingModel> sensorReadings,
  required DashboardExternalReadings external,
  required DateTime now,
}) {
  final band = {
    for (final metric in const [
      DashboardVitalMetric.heartRate,
      DashboardVitalMetric.spo2,
      DashboardVitalMetric.bodyTemperature,
    ])
      metric: _latestBandMeasurement(sensorReadings, metric, now),
  };

  final heartRate = _mostRecent(
    band[DashboardVitalMetric.heartRate],
    _googleHealthHeartRate(external.heartRateSummaries, now),
  );
  // An instantaneous SpO₂ is never compared with a daily average: the daily
  // average is shown (labelled as such) only when no recent measurement
  // exists.
  final spo2 =
      band[DashboardVitalMetric.spo2] ??
      _googleHealthSpo2(external.spo2Days, now);

  return [
    ?heartRate,
    ?spo2,
    ?band[DashboardVitalMetric.bodyTemperature],
    ?_latestSleep(external.sleepSessions, now),
    ?_currentGlucose(external.nightscout, now),
  ];
}

DashboardVital? _latestBandMeasurement(
  List<SensorReadingModel> readings,
  DashboardVitalMetric metric,
  DateTime now,
) {
  final type = switch (metric) {
    DashboardVitalMetric.heartRate => 'heartRate',
    DashboardVitalMetric.spo2 => 'spo2',
    _ => 'bodyTemperature',
  };
  DashboardVital? latest;
  for (final reading in readings) {
    if (reading.readingType != type ||
        reading.deviceId == _googleHealthDeviceId ||
        reading.source.trim().toUpperCase() == _externalApiSource ||
        reading.quality.trim().toUpperCase() != 'VALID') {
      continue;
    }
    final value = reading.value;
    final recordedAt = DateTime.tryParse(reading.recordedAt);
    if (value is! num ||
        !value.isFinite ||
        value <= 0 ||
        recordedAt == null ||
        !_isRecent(recordedAt, now, dashboardMeasurementMaxAge)) {
      continue;
    }
    if (latest == null || recordedAt.isAfter(latest.time)) {
      latest = DashboardVital(
        metric: metric,
        source: DashboardVitalSource.repoCareBand,
        kind: DashboardVitalKind.measurement,
        value: value.toDouble(),
        unit: reading.unit,
        time: recordedAt,
      );
    }
  }
  return latest;
}

DashboardVital? _googleHealthHeartRate(
  List<HealthSampleSummaryValue> summaries,
  DateTime now,
) {
  DashboardVital? latest;
  for (final summary in summaries) {
    final average = summary.average;
    // Same plausibility bounds the backend applies to Google Health heart rate.
    if (!average.isFinite || average < 25 || average > 250) continue;
    final end = summary.end;
    if (end.isAfter(now) ||
        !end.isAfter(summary.start) ||
        !_isRecent(end, now, dashboardMeasurementMaxAge)) {
      continue;
    }
    if (latest == null || end.isAfter(latest.time)) {
      latest = DashboardVital(
        metric: DashboardVitalMetric.heartRate,
        source: DashboardVitalSource.googleHealth,
        kind: DashboardVitalKind.hourlyAverage,
        value: average,
        unit: 'bpm',
        time: end,
      );
    }
  }
  return latest;
}

DashboardVital? _googleHealthSpo2(List<DailyMetricValue> days, DateTime now) {
  final today = DateTime(now.year, now.month, now.day);
  final yesterday = DateTime(now.year, now.month, now.day - 1);
  DashboardVital? latest;
  for (final day in days) {
    final value = day.value;
    if (!value.isFinite || value < 70 || value > 100) continue;
    final date = DateTime(day.date.year, day.date.month, day.date.day);
    if (date != today && date != yesterday) continue;
    if (latest == null || date.isAfter(latest.time)) {
      latest = DashboardVital(
        metric: DashboardVitalMetric.spo2,
        source: DashboardVitalSource.googleHealth,
        kind: DashboardVitalKind.dailyAverage,
        value: value,
        unit: 'percent',
        time: date,
      );
    }
  }
  return latest;
}

DashboardVital? _latestSleep(List<HealthSessionValue> sessions, DateTime now) {
  DashboardVital? latest;
  for (final session in sessions) {
    final minutes = session.minutes;
    // Completed sessions only: an ongoing one has no final duration.
    if (session.sessionType != 'SLEEP' ||
        session.endTime.isAfter(now) ||
        !session.endTime.isAfter(session.startTime) ||
        !minutes.isFinite ||
        minutes <= 0 ||
        minutes > dashboardSleepMaxDuration.inMinutes ||
        !_isRecent(session.endTime, now, dashboardSleepMaxAge)) {
      continue;
    }
    if (latest == null || session.endTime.isAfter(latest.time)) {
      latest = DashboardVital(
        metric: DashboardVitalMetric.sleep,
        source: DashboardVitalSource.googleHealth,
        kind: DashboardVitalKind.sleepSession,
        value: minutes,
        unit: 'min',
        time: session.endTime,
      );
    }
  }
  return latest;
}

DashboardVital? _currentGlucose(NightscoutStatus? status, DateTime now) {
  final reading = status?.latestReading;
  if (status == null ||
      !status.state.isLinked ||
      reading == null ||
      !reading.valueMgDl.isFinite ||
      reading.valueMgDl <= 0 ||
      reading.recordedAt.isAfter(now.toUtc().add(dashboardFutureSkew)) ||
      !nightscoutReadingIsCurrent(status, reading, now)) {
    return null;
  }
  return DashboardVital(
    metric: DashboardVitalMetric.glucose,
    source: DashboardVitalSource.nightscout,
    kind: DashboardVitalKind.glucoseReading,
    value: reading.valueMgDl,
    unit: 'mg/dL',
    time: reading.recordedAt,
  );
}

/// The newer of two readings of the same metric; the band wins a tie.
DashboardVital? _mostRecent(DashboardVital? band, DashboardVital? other) {
  if (band == null) return other;
  if (other == null) return band;
  return other.time.isAfter(band.time) ? other : band;
}

bool _isRecent(DateTime time, DateTime now, Duration maxAge) {
  final age = now.difference(time);
  return age <= maxAge && age >= -dashboardFutureSkew;
}
