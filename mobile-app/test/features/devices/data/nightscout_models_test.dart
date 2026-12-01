import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/models/glucose_models.dart';
import 'package:mobile/features/devices/data/models/nightscout_models.dart';

// Synthetic data only.
void main() {
  group('NightscoutStatus', () {
    test('parses the contract example', () {
      final status = NightscoutStatus.fromJson({
        'state': 'SYNCED',
        'siteHost': 'demo.nightscoutpro.com',
        'connectedAt': '2026-12-01T08:00:00Z',
        'lastSyncAt': '2026-12-01T09:55:10Z',
        'lastAttemptAt': '2026-12-01T09:55:02Z',
        'lastSyncResult': 'SUCCESS',
        'latestReading': {
          'recordedAt': '2026-12-01T09:50:00Z',
          'valueMgDl': 128.0,
          'trend': 'FLAT',
        },
        'latestReadingAgeMinutes': 6,
        'automaticSync': true,
        'nextSyncAt': '2026-12-01T10:00:10Z',
      });
      expect(status.state, NightscoutConnectionState.synced);
      expect(status.siteHost, 'demo.nightscoutpro.com');
      expect(status.lastSyncAt, DateTime.utc(2026, 12, 1, 9, 55, 10));
      expect(status.lastSyncResult, NightscoutSyncResultKind.success);
      // The measurement time is kept separate from the sync time.
      expect(
        status.latestReading?.recordedAt,
        DateTime.utc(2026, 12, 1, 9, 50),
      );
      expect(status.latestReading?.valueMgDl, 128);
      expect(status.latestReading?.trend, GlucoseTrend.flat);
      expect(status.latestReadingAgeMinutes, 6);
      expect(status.automaticSync, isTrue);
    });

    test('maps every state; unknown values are unknown, not linked', () {
      const states = {
        'NOT_CONNECTED': NightscoutConnectionState.notConnected,
        'CONNECTED': NightscoutConnectionState.connected,
        'SYNCING': NightscoutConnectionState.syncing,
        'SYNCED': NightscoutConnectionState.synced,
        'NO_DATA': NightscoutConnectionState.noData,
        'STALE': NightscoutConnectionState.stale,
        'AUTH_FAILED': NightscoutConnectionState.authFailed,
        'UPSTREAM_ERROR': NightscoutConnectionState.upstreamError,
        'DISCONNECTED': NightscoutConnectionState.disconnected,
      };
      for (final MapEntry(:key, :value) in states.entries) {
        expect(NightscoutConnectionState.fromJson(key), value);
      }
      expect(
        NightscoutConnectionState.fromJson('NEW_STATE'),
        NightscoutConnectionState.unknown,
      );
      expect(NightscoutConnectionState.unknown.isLinked, isFalse);
      expect(NightscoutConnectionState.disconnected.isLinked, isFalse);
      expect(NightscoutConnectionState.authFailed.isLinked, isTrue);
      expect(NightscoutConnectionState.stale.isLinked, isTrue);
    });

    test('missing or malformed fields become null; a reading is never '
        'defaulted', () {
      final status = NightscoutStatus.fromJson({
        'state': 'SYNCED',
        'siteHost': '  ',
        'lastSyncAt': 'yesterday',
        'lastSyncResult': null,
        'latestReading': {'recordedAt': '2026-12-01T09:50:00Z'},
        'latestReadingAgeMinutes': -3,
        'automaticSync': 'yes',
      });
      expect(status.siteHost, isNull);
      expect(status.lastSyncAt, isNull);
      expect(status.lastSyncResult, isNull);
      expect(status.latestReading, isNull);
      expect(status.latestReadingAgeMinutes, isNull);
      expect(status.automaticSync, isNull);

      for (final reading in [
        null,
        'reading',
        {'valueMgDl': 120},
        {'recordedAt': '2026-12-01T09:50:00Z', 'valueMgDl': '120'},
        {'recordedAt': '2026-12-01T09:50:00Z', 'valueMgDl': 0},
        {'recordedAt': '2026-12-01T09:50:00Z', 'valueMgDl': double.nan},
      ]) {
        expect(NightscoutLatestReading.fromJson(reading), isNull);
      }
      expect(
        NightscoutLatestReading.fromJson({
          'recordedAt': '2026-12-01T09:50:00Z',
          'valueMgDl': 99,
          'trend': null,
        })?.trend,
        isNull,
      );
    });
  });

  test('sync outcome parses result and nested status', () {
    final outcome = NightscoutSyncOutcome.fromJson({
      'result': 'NO_NEW_DATA',
      'status': {'state': 'STALE'},
    });
    expect(outcome.result, NightscoutSyncResultKind.noNewData);
    expect(outcome.status?.state, NightscoutConnectionState.stale);
    expect(
      NightscoutSyncOutcome.fromJson(const {}).result,
      NightscoutSyncResultKind.unknown,
    );
  });

  group('glucose data', () {
    test('readings are chronological with canonical trends; treatment '
        'amounts stay null when absent and zero only when sent', () {
      final data = NightscoutGlucoseData.fromJson({
        'from': '2026-12-01T07:00:00Z',
        'to': '2026-12-01T10:00:00Z',
        'readings': [
          {
            'recordedAt': '2026-12-01T09:50:00Z',
            'value': 128.0,
            'unit': 'mg/dL',
            'direction': 'FLAT',
          },
          {
            'recordedAt': '2026-12-01T09:45:00Z',
            'value': 131,
            'unit': 'mg/dL',
            'direction': 'FORTY_FIVE_DOWN',
          },
          {'recordedAt': '2026-12-01T09:40:00Z', 'value': null},
        ],
        'treatments': [
          {
            'occurredAt': '2026-12-01T07:30:00Z',
            'type': 'MEAL_BOLUS',
            'carbsGrams': 45.0,
            'insulinUnits': 4.5,
            'insulinMeasure': 'DELIVERED',
            'bolusInitiation': 'UNKNOWN',
          },
          {
            'occurredAt': '2026-12-01T08:00:00Z',
            'type': 'CARBOHYDRATE',
            'carbsGrams': 0,
            'insulinUnits': null,
            'bolusInitiation': null,
          },
          {'occurredAt': '2026-12-01T08:30:00Z', 'type': 'BOLUS'},
          {'type': 'BOLUS', 'insulinUnits': 1},
        ],
      }, GlucosePeriod.hours3)!;

      expect(data.history.readings.map((r) => r.value), [131, 128]);
      expect(data.history.readings.first.trend, GlucoseTrend.fortyFiveDown);
      // No statistics in this contract: nothing is computed or invented.
      expect(data.history.statistics.count, 0);
      expect(data.history.statistics.average, isNull);

      expect(data.treatments, hasLength(3));
      final meal = data.treatments[0];
      expect(meal.type, NightscoutTreatmentType.mealBolus);
      expect(meal.carbsGrams, 45);
      expect(meal.insulinUnits, 4.5);
      expect(meal.bolusInitiation, NightscoutBolusInitiation.unknown);

      final carbs = data.treatments[1];
      expect(carbs.type, NightscoutTreatmentType.carbohydrate);
      expect(carbs.carbsGrams, 0);
      expect(carbs.insulinUnits, isNull);
      expect(carbs.bolusInitiation, isNull);

      final bolus = data.treatments[2];
      expect(bolus.carbsGrams, isNull);
      expect(bolus.insulinUnits, isNull);
      expect(bolus.insulinMeasure, isNull);
    });

    test('an invalid window is rejected instead of guessed', () {
      expect(
        NightscoutGlucoseData.fromJson({
          'from': '2026-12-01T10:00:00Z',
          'to': '2026-12-01T07:00:00Z',
          'readings': const <Object>[],
        }, GlucosePeriod.hours3),
        isNull,
      );
    });
  });
}
