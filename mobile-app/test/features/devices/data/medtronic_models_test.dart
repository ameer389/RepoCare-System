import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/models/medtronic_models.dart';
import 'package:mobile/features/devices/presentation/controllers/medtronic_controller.dart';

void main() {
  group('MedtronicStatus', () {
    test('parses every connection state; anything else is unknown', () {
      const cases = {
        'NOT_CONNECTED': MedtronicConnectionStatus.notConnected,
        'CONNECTED': MedtronicConnectionStatus.connected,
        'NEEDS_REAUTH': MedtronicConnectionStatus.needsReauth,
        'DISCONNECTED': MedtronicConnectionStatus.disconnected,
        'connected': MedtronicConnectionStatus.unknown,
      };
      for (final MapEntry(:key, :value) in cases.entries) {
        expect(MedtronicStatus.fromJson({'status': key}).status, value);
      }
      expect(
        MedtronicStatus.fromJson({}).status,
        MedtronicConnectionStatus.unknown,
      );
    });

    test('history exists only for accounts that have or had a link', () {
      expect(MedtronicConnectionStatus.connected.hasHistory, isTrue);
      expect(MedtronicConnectionStatus.needsReauth.hasHistory, isTrue);
      expect(MedtronicConnectionStatus.disconnected.hasHistory, isTrue);
      expect(MedtronicConnectionStatus.notConnected.hasHistory, isFalse);
      expect(MedtronicConnectionStatus.unknown.hasHistory, isFalse);
    });

    test('keeps instants in UTC and flags failed syncs', () {
      final status = MedtronicStatus.fromJson({
        'status': 'CONNECTED',
        'connectedAt': '2026-11-20T08:00:00Z',
        'lastSyncAt': '2026-11-22T11:56:00+03:00',
        'lastSyncResult': 'FAILED_UPSTREAM',
        'disconnectedAt': 'not a date',
      });
      expect(status.connectedAt, DateTime.utc(2026, 11, 20, 8));
      expect(status.lastSyncAt, DateTime.utc(2026, 11, 22, 8, 56));
      expect(status.lastSyncAt!.isUtc, isTrue);
      expect(status.disconnectedAt, isNull);
      expect(status.lastSyncFailed, isTrue);
      expect(
        MedtronicStatus.fromJson({
          'status': 'CONNECTED',
          'lastSyncResult': 'SUCCESS',
        }).lastSyncFailed,
        isFalse,
      );
    });
  });

  group('automatic sync and the first sync', () {
    test('automaticSync is true only when the backend says exactly true', () {
      expect(
        MedtronicStatus.fromJson({
          'status': 'CONNECTED',
          'automaticSync': true,
        }).automaticSync,
        isTrue,
      );
      expect(
        MedtronicStatus.fromJson({
          'status': 'CONNECTED',
          'automaticSync': false,
        }).automaticSync,
        isFalse,
      );
      expect(
        MedtronicStatus.fromJson({
          'status': 'CONNECTED',
          'automaticSync': 'true',
        }).automaticSync,
        isFalse,
      );
      // An older backend without the field does not sync on its own.
      expect(
        MedtronicStatus.fromJson({'status': 'CONNECTED'}).automaticSync,
        isFalse,
      );
    });

    test(
      'a connection is awaiting its first sync until one completes or fails',
      () {
        MedtronicStatus status(
          String state, {
          String? lastSyncAt,
          String? result,
        }) => MedtronicStatus.fromJson({
          'status': state,
          'lastSyncAt': lastSyncAt,
          'lastSyncResult': result,
        });
        expect(status('CONNECTED').awaitingFirstSync, isTrue);
        expect(
          status(
            'CONNECTED',
            lastSyncAt: '2026-11-22T12:00:00Z',
            result: 'SUCCESS',
          ).awaitingFirstSync,
          isFalse,
        );
        // lastSyncAt is a START time: on its own it does not mean the sync finished.
        expect(
          status(
            'CONNECTED',
            lastSyncAt: '2026-11-22T12:00:00Z',
          ).awaitingFirstSync,
          isTrue,
        );
        expect(
          status('CONNECTED', result: 'NO_DATA').awaitingFirstSync,
          isFalse,
        );
        expect(
          status(
            'CONNECTED',
            result: 'FAILED_CARELINK_UNAVAILABLE',
          ).awaitingFirstSync,
          isFalse,
        );
        expect(status('NEEDS_REAUTH').awaitingFirstSync, isFalse);
        expect(status('DISCONNECTED').awaitingFirstSync, isFalse);
        expect(status('NOT_CONNECTED').awaitingFirstSync, isFalse);
      },
    );
  });

  group('reading freshness', () {
    final now = DateTime.utc(2026, 11, 22, 12);
    LatestGlucose reading(Duration before, {bool stale = false}) =>
        LatestGlucose(
          reading: GlucoseReading(recordedAt: now.subtract(before), value: 100),
          stale: stale,
        );

    test('the age is measured against the clock, not frozen at load time', () {
      final latest = reading(const Duration(minutes: 4));
      expect(latest.ageAt(now), const Duration(minutes: 4));
      expect(
        latest.ageAt(now.add(const Duration(minutes: 10))),
        const Duration(minutes: 14),
      );
    });

    test(
      'a reading turns stale after 15 minutes while the screen stays open',
      () {
        final latest = reading(const Duration(minutes: 4));
        expect(latest.staleAt(now), isFalse);
        expect(latest.staleAt(now.add(const Duration(minutes: 11))), isFalse);
        expect(latest.staleAt(now.add(const Duration(minutes: 12))), isTrue);
      },
    );

    test(
      'a pump time slightly in the future counts as just now, not negative',
      () {
        final latest = reading(const Duration(minutes: -2));
        expect(latest.ageAt(now), Duration.zero);
        expect(latest.staleAt(now), isFalse);
      },
    );

    test(
      'what the backend called stale stays stale; no reading is never current',
      () {
        expect(
          reading(const Duration(minutes: 1), stale: true).staleAt(now),
          isTrue,
        );
        expect(const LatestGlucose(stale: false).staleAt(now), isTrue);
        expect(const LatestGlucose(stale: false).ageAt(now), isNull);
      },
    );
  });

  group('MedtronicAuthorization', () {
    bool accepted(String url) =>
        MedtronicAuthorization.fromJson({
          'authorizationUrl': url,
        })?.isMedtronicSignInPage ??
        false;

    test('accepts Medtronic HTTPS sign-in hosts', () {
      for (final url in [
        'https://carelink-login.minimed.eu/authorize?client_id=x&state=s',
        'https://carelink-login.minimed.com/authorize',
        'https://minimed.eu/x',
        'https://CARELINK-LOGIN.MINIMED.EU/authorize',
        'https://carelink-login.minimed.eu:443/authorize',
        'https://a-b.c1.minimed.com/authorize#frag',
      ]) {
        expect(accepted(url), isTrue, reason: url);
      }
    });

    test('rejects other schemes and missing authorities', () {
      for (final url in [
        'http://carelink-login.minimed.eu/authorize',
        'repocare://devices/medtronic',
        'javascript:alert(1)',
        'https:carelink-login.minimed.eu/authorize',
        '//carelink-login.minimed.eu/authorize',
        'carelink-login.minimed.eu/authorize',
        'file:///etc/passwd',
      ]) {
        expect(accepted(url), isFalse, reason: url);
      }
    });

    test('rejects lookalike domains', () {
      for (final url in [
        'https://minimed.eu.attacker.example/authorize',
        'https://carelink-login.minimed.eu.evil.com/authorize',
        'https://evilminimed.com/authorize',
        'https://minimed-eu.com/authorize',
        'https://minimed.eu-login.com/authorize',
        'https://xn--minimed-9ya.eu/authorize',
        'https://minimed.co/authorize',
        'https://medtronic.com/authorize',
      ]) {
        expect(accepted(url), isFalse, reason: url);
      }
    });

    test('rejects userinfo tricks', () {
      for (final url in [
        'https://carelink-login.minimed.eu@evil.com/authorize',
        'https://user@carelink-login.minimed.eu/authorize',
        'https://user:pass@carelink-login.minimed.eu/authorize',
        'https://evil.com@carelink-login.minimed.eu/authorize',
        'https://evil.com%40carelink-login.minimed.eu/authorize',
        r'https://evil.com\@carelink-login.minimed.eu/authorize',
        r'https://carelink-login.minimed.eu\@evil.com/authorize',
      ]) {
        expect(accepted(url), isFalse, reason: url);
      }
    });

    test('rejects malformed hosts, ports and characters', () {
      for (final url in [
        'https://.minimed.eu/authorize',
        'https://a..minimed.eu/authorize',
        'https://carelink-login.minimed.eu./authorize',
        'https://-bad.minimed.eu/authorize',
        'https://bad-.minimed.eu/authorize',
        'https://carelink_login.minimed.eu/authorize',
        'https://carelink-login.minimed.eu:8443/authorize',
        'https://carelink-login.minimed.eu:0/authorize',
        'https://carelink-login.minimed.eu /authorize',
        'https://carelink-login.minimed.eu/\nauthorize',
        'https://carelink-login.minimеd.eu/authorize',
        'https://carelink-login.minimed%2Eeu/authorize',
        'https://192.168.0.1/authorize',
        'https://[::1]/authorize',
        'https://',
        'https://%/authorize',
        '',
      ]) {
        expect(accepted(url), isFalse, reason: url);
      }
    });

    test('malformed or missing URLs do not parse at all', () {
      expect(MedtronicAuthorization.fromJson({}), isNull);
      expect(MedtronicAuthorization.fromJson({'authorizationUrl': 42}), isNull);
      expect(
        MedtronicAuthorization.fromJson({
          'authorizationUrl': 'https://carelink-login.minimed.eu /a',
        }),
        isNull,
      );
      expect(
        MedtronicAuthorization.fromJson({
          'authorizationUrl': r'https://evil.com\@carelink-login.minimed.eu/',
        }),
        isNull,
      );
    });
  });

  group('GlucoseReading and trend', () {
    test('parses CareLink directions; unknown or missing means no trend', () {
      const directions = {
        'TripleUp': GlucoseTrend.tripleUp,
        'DoubleUp': GlucoseTrend.doubleUp,
        'SingleUp': GlucoseTrend.singleUp,
        'FortyFiveUp': GlucoseTrend.fortyFiveUp,
        'Flat': GlucoseTrend.flat,
        'FortyFiveDown': GlucoseTrend.fortyFiveDown,
        'SingleDown': GlucoseTrend.singleDown,
        'DoubleDown': GlucoseTrend.doubleDown,
        'TripleDown': GlucoseTrend.tripleDown,
      };
      for (final MapEntry(:key, :value) in directions.entries) {
        expect(GlucoseTrend.fromJson(key), value);
      }
      expect(GlucoseTrend.fromJson('NONE'), isNull);
      expect(GlucoseTrend.fromJson(null), isNull);
    });

    test('drops entries without a time, a finite value or mg/dL', () {
      Map<String, dynamic> json(
        Object? at,
        Object? value, [
        Object? unit = 'mg/dL',
      ]) => {'recordedAt': at, 'value': value, 'unit': unit};
      expect(
        GlucoseReading.fromJson(json('2026-11-22T10:00:00Z', 120)),
        isNotNull,
      );
      expect(GlucoseReading.fromJson(json(null, 120)), isNull);
      expect(
        GlucoseReading.fromJson(json('2026-11-22T10:00:00Z', null)),
        isNull,
      );
      expect(
        GlucoseReading.fromJson(json('2026-11-22T10:00:00Z', '120')),
        isNull,
      );
      expect(
        GlucoseReading.fromJson(json('2026-11-22T10:00:00Z', double.nan)),
        isNull,
      );
      expect(
        GlucoseReading.fromJson(json('2026-11-22T10:00:00Z', 6.7, 'mmol/L')),
        isNull,
      );
    });
  });

  group('LatestGlucose', () {
    test('a fresh reading is not stale', () {
      final latest = LatestGlucose.fromJson({
        'reading': {
          'recordedAt': '2026-11-22T11:56:00Z',
          'value': 128,
          'unit': 'mg/dL',
          'direction': 'Flat',
        },
        'stale': false,
        'ageMinutes': 4,
      });
      expect(latest.reading!.value, 128);
      expect(latest.reading!.trend, GlucoseTrend.flat);
      expect(latest.stale, isFalse);
      expect(latest.ageMinutes, 4);
    });

    test('missing reading or missing stale flag is treated as stale', () {
      expect(
        LatestGlucose.fromJson({'reading': null, 'stale': false}).stale,
        isTrue,
      );
      expect(
        LatestGlucose.fromJson({
          'reading': {'recordedAt': '2026-11-22T11:56:00Z', 'value': 128},
        }).stale,
        isTrue,
      );
    });
  });

  group('GlucoseHistory', () {
    test('sorts readings chronologically, drops invalid ones, keeps stats', () {
      final history = GlucoseHistory.fromJson({
        'period': '3h',
        'from': '2026-11-22T09:00:00Z',
        'to': '2026-11-22T12:00:00Z',
        'readings': [
          {'recordedAt': '2026-11-22T11:00:00Z', 'value': 150, 'unit': 'mg/dL'},
          {'recordedAt': '2026-11-22T10:00:00Z', 'value': 110, 'unit': 'mg/dL'},
          {'recordedAt': 'bad', 'value': 1},
        ],
        'statistics': {
          'count': 2,
          'min': 110,
          'max': 150,
          'average': 130,
          'inRangePercent': 100,
          'belowRangePercent': 0,
          'aboveRangePercent': 0,
          'rangeLowMgDl': 70,
          'rangeHighMgDl': 180,
          'coveragePercent': 5.6,
        },
      }, GlucosePeriod.hours3)!;
      expect(history.period, GlucosePeriod.hours3);
      expect(history.readings.map((r) => r.value), [110, 150]);
      expect(history.statistics.count, 2);
      expect(history.statistics.average, 130);
      expect(history.statistics.coveragePercent, 5.6);
      expect(
        () => history.readings.add(history.readings.first),
        throwsUnsupportedError,
      );
    });

    test('an invalid window is rejected; missing statistics are empty', () {
      expect(
        GlucoseHistory.fromJson({
          'from': '2026-11-22T12:00:00Z',
          'to': '2026-11-22T09:00:00Z',
        }, GlucosePeriod.hours3),
        isNull,
      );
      expect(GlucoseHistory.fromJson({}, GlucosePeriod.hours3), isNull);
      final empty = GlucoseHistory.fromJson({
        'from': '2026-11-22T09:00:00Z',
        'to': '2026-11-22T12:00:00Z',
      }, GlucosePeriod.hours3)!;
      expect(empty.readings, isEmpty);
      expect(empty.statistics.count, 0);
      expect(empty.statistics.min, isNull);
      expect(empty.statistics.rangeLowMgDl, 70);
      expect(empty.statistics.rangeHighMgDl, 180);
    });

    test('periods map to the API values with a 24h default', () {
      expect(GlucosePeriod.values.map((p) => p.apiValue), [
        '3h',
        '6h',
        '12h',
        '24h',
      ]);
      expect(GlucosePeriod.defaultPeriod, GlucosePeriod.hours24);
    });
  });

  test('sync result parses counts and keeps unknown results visible', () {
    final result = MedtronicSyncResult.fromJson({
      'result': 'SUCCESS',
      'added': 3,
      'updated': 1,
      'newestReadingAt': '2026-11-22T11:55:00Z',
    });
    expect(result.result, 'SUCCESS');
    expect(result.added + result.updated, 4);
    expect(MedtronicSyncResult.fromJson({}).result, 'UNKNOWN');
  });

  test('CareLink username validation matches the backend rule', () {
    expect(isValidCareLinkUsername('patient@example.com'), isTrue);
    expect(isValidCareLinkUsername('  padded  '), isTrue);
    expect(isValidCareLinkUsername(''), isFalse);
    expect(isValidCareLinkUsername('   '), isFalse);
    expect(isValidCareLinkUsername('a' * 254), isTrue);
    expect(isValidCareLinkUsername('a' * 255), isFalse);
    expect(isValidCareLinkUsername('bad\nname'), isFalse);
  });
}
