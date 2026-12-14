import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';
import 'package:mobile/features/dashboard/domain/dashboard_vitals.dart';
import 'package:mobile/features/devices/data/models/google_health_models.dart';
import 'package:mobile/features/devices/data/models/nightscout_models.dart';

// Synthetic fixtures only.
final now = DateTime.utc(2026, 12, 1, 10);

SensorReadingModel band(
  String type,
  Object? value,
  String unit, {
  Duration age = const Duration(minutes: 5),
  String quality = 'VALID',
  String deviceId = 'band-1',
  String source = 'FLUTTER_BLE',
}) {
  return SensorReadingModel(
    readingId: 'r-$type-$deviceId',
    deviceId: deviceId,
    deviceName: 'RepoCare Band',
    readingType: type,
    value: value,
    unit: unit,
    quality: quality,
    source: source,
    recordedAt: now.subtract(age).toIso8601String(),
    receivedAt: now.toIso8601String(),
    syncBatchId: '',
  );
}

HealthSampleSummaryValue hourlyHeartRate(
  double average, {
  required int hoursAgo,
}) {
  final end = now.subtract(Duration(hours: hoursAgo));
  return HealthSampleSummaryValue(
    start: end.subtract(const Duration(hours: 1)),
    end: end,
    average: average,
    origin: HealthDataOrigin.wearable,
  );
}

DailyMetricValue spo2Day(double value, {required int daysAgo}) {
  return DailyMetricValue(
    metric: 'spo2',
    date: DateTime(now.year, now.month, now.day - daysAgo),
    value: value,
    origin: HealthDataOrigin.wearable,
  );
}

HealthSessionValue sleepSession({
  required Duration endedAgo,
  Duration length = const Duration(hours: 7, minutes: 30),
}) {
  final end = now.subtract(endedAgo);
  return HealthSessionValue(
    sessionType: 'SLEEP',
    startTime: end.subtract(length),
    endTime: end,
    origin: HealthDataOrigin.wearable,
  );
}

NightscoutStatus nightscout({
  String state = 'SYNCED',
  Duration age = const Duration(minutes: 4),
  num value = 128,
}) {
  return NightscoutStatus.fromJson({
    'state': state,
    'latestReading': {
      'recordedAt': now.subtract(age).toIso8601String(),
      'valueMgDl': value,
    },
  });
}

List<DashboardVital> select({
  List<SensorReadingModel> readings = const [],
  DashboardExternalReadings external = DashboardExternalReadings.none,
}) => selectDashboardVitals(
  sensorReadings: readings,
  external: external,
  now: now,
);

DashboardVital? vital(List<DashboardVital> vitals, DashboardVitalMetric m) =>
    vitals.where((v) => v.metric == m).firstOrNull;

void main() {
  test('an open heart-rate bucket cannot outrank a band measurement', () {
    final vitals = select(
      readings: [band('heartRate', 72, 'bpm')],
      external: DashboardExternalReadings(
        googleHealthLinked: true,
        heartRateSummaries: [
          HealthSampleSummaryValue(
            start: now.subtract(const Duration(minutes: 30)),
            end: now.add(const Duration(minutes: 30)),
            average: 85,
            origin: HealthDataOrigin.wearable,
          ),
        ],
      ),
    );
    expect(vitals.single.source, DashboardVitalSource.repoCareBand);
  });

  test('no sources and no readings: nothing to show', () {
    expect(select(), isEmpty);
  });

  test('band only keeps the three band metrics in order', () {
    final vitals = select(
      readings: [
        band('bodyTemperature', 33.5, 'celsius'),
        band('spo2', 98, 'percent'),
        band('heartRate', 75, 'bpm'),
      ],
    );
    expect(vitals.map((v) => v.metric), [
      DashboardVitalMetric.heartRate,
      DashboardVitalMetric.spo2,
      DashboardVitalMetric.bodyTemperature,
    ]);
    expect(
      vitals.every((v) => v.source == DashboardVitalSource.repoCareBand),
      isTrue,
    );
    expect(
      vitals.every((v) => v.kind == DashboardVitalKind.measurement),
      isTrue,
    );
  });

  test('Google Health only: hourly heart rate, daily SpO2, last sleep', () {
    final vitals = select(
      external: DashboardExternalReadings(
        googleHealthLinked: true,
        heartRateSummaries: [
          hourlyHeartRate(70, hoursAgo: 3),
          hourlyHeartRate(66, hoursAgo: 1),
        ],
        spo2Days: [spo2Day(95, daysAgo: 1), spo2Day(97, daysAgo: 0)],
        sleepSessions: [
          sleepSession(endedAgo: const Duration(hours: 27)),
          sleepSession(
            endedAgo: const Duration(hours: 3),
            length: const Duration(hours: 6),
          ),
        ],
      ),
    );
    final heart = vital(vitals, DashboardVitalMetric.heartRate)!;
    expect(heart.value, 66);
    expect(heart.kind, DashboardVitalKind.hourlyAverage);
    final spo2 = vital(vitals, DashboardVitalMetric.spo2)!;
    expect(spo2.value, 97);
    expect(spo2.kind, DashboardVitalKind.dailyAverage);
    final sleep = vital(vitals, DashboardVitalMetric.sleep)!;
    expect(sleep.value, 360);
    expect(sleep.kind, DashboardVitalKind.sleepSession);
    expect(vital(vitals, DashboardVitalMetric.bodyTemperature), isNull);
  });

  test('Nightscout only: current glucose reading', () {
    final vitals = select(
      external: DashboardExternalReadings(
        nightscoutLinked: true,
        nightscout: nightscout(),
      ),
    );
    expect(vitals, hasLength(1));
    expect(vitals.single.metric, DashboardVitalMetric.glucose);
    expect(vitals.single.source, DashboardVitalSource.nightscout);
    expect(vitals.single.value, 128);
  });

  test('all sources: one tile per metric, in display order', () {
    final vitals = select(
      readings: [
        band('heartRate', 75, 'bpm'),
        band('spo2', 98, 'percent'),
        band('bodyTemperature', 33.5, 'celsius'),
      ],
      external: DashboardExternalReadings(
        googleHealthLinked: true,
        nightscoutLinked: true,
        heartRateSummaries: [hourlyHeartRate(66, hoursAgo: 2)],
        spo2Days: [spo2Day(96, daysAgo: 0)],
        sleepSessions: [sleepSession(endedAgo: const Duration(hours: 4))],
        nightscout: nightscout(),
      ),
    );
    expect(vitals.map((v) => v.metric), DashboardVitalMetric.values);
  });

  group('same metric from several sources', () {
    test('heart rate: the most recent valid reading wins', () {
      final bandNewer = select(
        readings: [band('heartRate', 75, 'bpm')],
        external: DashboardExternalReadings(
          heartRateSummaries: [hourlyHeartRate(66, hoursAgo: 1)],
        ),
      );
      expect(
        vital(bandNewer, DashboardVitalMetric.heartRate)!.source,
        DashboardVitalSource.repoCareBand,
      );

      final googleNewer = select(
        readings: [band('heartRate', 75, 'bpm', age: const Duration(hours: 5))],
        external: DashboardExternalReadings(
          heartRateSummaries: [hourlyHeartRate(66, hoursAgo: 1)],
        ),
      );
      expect(
        vital(googleNewer, DashboardVitalMetric.heartRate)!.source,
        DashboardVitalSource.googleHealth,
      );
    });

    test('SpO2: a daily average never replaces a recent measurement', () {
      final vitals = select(
        // Older than the daily average's day boundary, but still recent.
        readings: [band('spo2', 98, 'percent', age: const Duration(hours: 9))],
        external: DashboardExternalReadings(
          spo2Days: [spo2Day(95, daysAgo: 0)],
        ),
      );
      final spo2 = vital(vitals, DashboardVitalMetric.spo2)!;
      expect(spo2.source, DashboardVitalSource.repoCareBand);
      expect(spo2.kind, DashboardVitalKind.measurement);
      expect(spo2.value, 98);
    });

    test('SpO2: the daily average is used, labelled, with no measurement', () {
      final vitals = select(
        readings: [band('spo2', 98, 'percent', age: const Duration(days: 2))],
        external: DashboardExternalReadings(
          spo2Days: [spo2Day(95, daysAgo: 1)],
        ),
      );
      final spo2 = vital(vitals, DashboardVitalMetric.spo2)!;
      expect(spo2.kind, DashboardVitalKind.dailyAverage);
      expect(spo2.value, 95);
    });

    test('Google Health copies in sensor readings are never band readings', () {
      final vitals = select(
        readings: [
          band('heartRate', 64, 'bpm', deviceId: 'google-health'),
          band('spo2', 96, 'percent', source: 'EXTERNAL_API'),
        ],
      );
      expect(vitals, isEmpty);
    });
  });

  test('connected sources without readings: nothing to show', () {
    final vitals = select(
      external: DashboardExternalReadings(
        googleHealthLinked: true,
        nightscoutLinked: true,
        nightscout: NightscoutStatus.fromJson(const {'state': 'NO_DATA'}),
      ),
    );
    expect(vitals, isEmpty);
  });

  group('stale or invalid readings are hidden', () {
    test('band: old, suspect, zero, non-numeric or future readings', () {
      final vitals = select(
        readings: [
          band('heartRate', 75, 'bpm', age: const Duration(hours: 25)),
          band('spo2', 60, 'percent', quality: 'SUSPECT'),
          band('bodyTemperature', 0, 'celsius'),
          band('heartRate', 'n/a', 'bpm', deviceId: 'band-2'),
          band(
            'spo2',
            97,
            'percent',
            deviceId: 'band-3',
            age: const Duration(minutes: -30),
          ),
        ],
      );
      expect(vitals, isEmpty);
    });

    test('band: the newest valid reading among devices is used', () {
      final vitals = select(
        readings: [
          band('heartRate', 80, 'bpm', age: const Duration(hours: 2)),
          band('heartRate', 72, 'bpm', deviceId: 'band-2'),
        ],
      );
      expect(vital(vitals, DashboardVitalMetric.heartRate)!.value, 72);
    });

    test('Google Health: old or implausible values', () {
      final vitals = select(
        external: DashboardExternalReadings(
          heartRateSummaries: [
            hourlyHeartRate(66, hoursAgo: 26),
            hourlyHeartRate(400, hoursAgo: 1),
          ],
          spo2Days: [spo2Day(97, daysAgo: 2), spo2Day(40, daysAgo: 0)],
        ),
      );
      expect(vitals, isEmpty);
    });

    test('glucose: older than 15 minutes, STALE, zero, or not linked', () {
      for (final status in [
        nightscout(age: const Duration(minutes: 16)),
        nightscout(state: 'STALE', age: const Duration(minutes: 2)),
        nightscout(value: 0),
        nightscout(state: 'DISCONNECTED'),
      ]) {
        expect(
          select(external: DashboardExternalReadings(nightscout: status)),
          isEmpty,
        );
      }
    });

    test('glucose: exactly 15 minutes old is still current', () {
      final vitals = select(
        external: DashboardExternalReadings(
          nightscout: nightscout(age: const Duration(minutes: 15)),
        ),
      );
      expect(vitals.single.metric, DashboardVitalMetric.glucose);
    });
  });

  group('latest completed sleep session', () {
    test('an ongoing session is not shown', () {
      final ongoing = HealthSessionValue(
        sessionType: 'SLEEP',
        startTime: now.subtract(const Duration(hours: 2)),
        endTime: now.add(const Duration(hours: 1)),
        origin: HealthDataOrigin.wearable,
      );
      final vitals = select(
        external: DashboardExternalReadings(
          sleepSessions: [
            ongoing,
            sleepSession(endedAgo: const Duration(hours: 20)),
          ],
        ),
      );
      final sleep = vital(vitals, DashboardVitalMetric.sleep)!;
      expect(sleep.time, now.subtract(const Duration(hours: 20)));
    });

    test('sessions that ended more than 36 hours ago are hidden', () {
      final vitals = select(
        external: DashboardExternalReadings(
          sleepSessions: [sleepSession(endedAgo: const Duration(hours: 37))],
        ),
      );
      expect(vitals, isEmpty);
    });

    test('empty or implausibly long sessions are hidden', () {
      final vitals = select(
        external: DashboardExternalReadings(
          sleepSessions: [
            sleepSession(
              endedAgo: const Duration(hours: 2),
              length: Duration.zero,
            ),
            sleepSession(
              endedAgo: const Duration(hours: 3),
              length: const Duration(hours: 30),
            ),
          ],
        ),
      );
      expect(vitals, isEmpty);
    });
  });
}
