import 'dart:async';

import 'package:mobile/features/devices/data/models/glucose_models.dart';
import 'package:mobile/features/devices/data/models/nightscout_models.dart';
import 'package:mobile/features/devices/data/nightscout_exception.dart';
import 'package:mobile/features/devices/data/repositories/nightscout_repository.dart';

// In-memory Nightscout backend for widget and controller tests. Synthetic
// data only. Records every call (never the access key).
class FakeNightscoutRepository implements NightscoutRepository {
  FakeNightscoutRepository({
    Map<String, dynamic>? statusJson,
    this.statusError,
    this.glucoseJson,
    this.glucoseError,
    this.connectError,
    this.statusAfterConnect,
    this.syncResult = 'SUCCESS',
    this.syncError,
    this.syncCompleter,
    this.disconnectError,
  }) : statusJson = statusJson ?? notConnectedJson;

  static const notConnectedJson = <String, dynamic>{'state': 'NOT_CONNECTED'};

  Map<String, dynamic> statusJson;
  NightscoutException? statusError;
  Map<String, dynamic>? glucoseJson;
  NightscoutException? glucoseError;
  NightscoutException? connectError;
  Map<String, dynamic>? statusAfterConnect;
  String syncResult;
  NightscoutException? syncError;
  Completer<void>? syncCompleter;
  NightscoutException? disconnectError;

  final List<String> calls = [];
  final List<String> connectedSiteUrls = [];
  int accessKeysReceived = 0;

  @override
  Future<NightscoutStatus> getStatus() async {
    calls.add('status');
    final error = statusError;
    if (error != null) {
      throw error;
    }
    return NightscoutStatus.fromJson(statusJson);
  }

  @override
  Future<NightscoutStatus> connect({
    required String siteUrl,
    required String accessKey,
  }) async {
    calls.add('connect');
    connectedSiteUrls.add(siteUrl);
    accessKeysReceived++;
    final error = connectError;
    if (error != null) {
      throw error;
    }
    statusJson = statusAfterConnect ?? syncingStatus();
    return NightscoutStatus.fromJson(statusJson);
  }

  @override
  Future<NightscoutSyncOutcome> sync() async {
    calls.add('sync');
    await syncCompleter?.future;
    final error = syncError;
    if (error != null) {
      throw error;
    }
    return NightscoutSyncOutcome.fromJson({
      'result': syncResult,
      'status': statusJson,
    });
  }

  @override
  Future<NightscoutStatus> disconnect() async {
    calls.add('disconnect');
    final error = disconnectError;
    if (error != null) {
      throw error;
    }
    statusJson = {'state': 'DISCONNECTED', 'siteHost': statusJson['siteHost']};
    return NightscoutStatus.fromJson(statusJson);
  }

  @override
  Future<NightscoutGlucoseData> getGlucose({
    required DateTime from,
    required DateTime to,
    required GlucosePeriod period,
  }) async {
    calls.add('glucose:${period.apiValue}');
    final error = glucoseError;
    if (error != null) {
      throw error;
    }
    final json =
        glucoseJson ??
        {
          'from': from.toUtc().toIso8601String(),
          'to': to.toUtc().toIso8601String(),
          'readings': const <Object>[],
          'treatments': const <Object>[],
        };
    return NightscoutGlucoseData.fromJson({
      ...json,
      'from': from.toUtc().toIso8601String(),
      'to': to.toUtc().toIso8601String(),
    }, period)!;
  }

  @override
  Future<NightscoutCoverage> getCoverage() async {
    calls.add('coverage');
    return NightscoutCoverage.fromJson(const {});
  }
}

Map<String, dynamic> syncingStatus() => {
  'state': 'SYNCING',
  'siteHost': 'demo.nightscoutpro.com',
  'connectedAt': '2026-12-01T08:00:00Z',
  'lastSyncAt': null,
  'lastAttemptAt': '2026-12-01T08:00:01Z',
  'lastSyncResult': null,
  'latestReading': null,
  'latestReadingAgeMinutes': null,
  'automaticSync': false,
  'nextSyncAt': null,
};

// Synthetic connected status. [readingAt] is the measurement time of the
// latest reading (null for none).
Map<String, dynamic> nightscoutStatus({
  String state = 'SYNCED',
  String? readingAt = '2026-12-01T09:50:00Z',
  num readingValue = 128,
  String? trend = 'FLAT',
  String? lastSyncAt = '2026-12-01T09:55:10Z',
  bool automaticSync = true,
}) {
  return {
    'state': state,
    'siteHost': 'demo.nightscoutpro.com',
    'connectedAt': '2026-12-01T08:00:00Z',
    'lastSyncAt': lastSyncAt,
    'lastAttemptAt': '2026-12-01T09:55:02Z',
    'lastSyncResult': 'SUCCESS',
    'latestReading': readingAt == null
        ? null
        : {'recordedAt': readingAt, 'valueMgDl': readingValue, 'trend': trend},
    'latestReadingAgeMinutes': null,
    'automaticSync': automaticSync,
    'nextSyncAt': '2026-12-01T10:00:10Z',
  };
}

// Synthetic readings every 5 minutes ending at [end].
Map<String, dynamic> nightscoutGlucose(DateTime end, {int count = 12}) {
  return {
    'from': end.subtract(const Duration(hours: 3)).toIso8601String(),
    'to': end.toIso8601String(),
    'readings': [
      for (var i = count - 1; i >= 0; i--)
        {
          'recordedAt': end
              .subtract(Duration(minutes: 5 * i))
              .toUtc()
              .toIso8601String(),
          'value': 110 + i,
          'unit': 'mg/dL',
          'direction': 'FLAT',
        },
    ],
    'treatments': const <Object>[],
  };
}
