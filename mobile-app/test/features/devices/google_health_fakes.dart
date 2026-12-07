import 'dart:async';

import 'package:mobile/features/devices/data/google_health_exception.dart';
import 'package:mobile/features/devices/data/models/google_health_models.dart';
import 'package:mobile/features/devices/data/repositories/google_health_repository.dart';

// In-memory Google Health backend for widget and controller tests. Records
// every call so tests can check that only HAS_DATA metrics are fetched.
class FakeGoogleHealthRepository implements GoogleHealthRepository {
  FakeGoogleHealthRepository({
    this.statusJson = notConnectedStatus,
    this.statusError,
    this.daily = const {},
    this.sessions = const {},
    this.heartRate = const [],
    this.failingDaily = const {},
    this.syncResult,
    this.syncError,
    this.syncCompleter,
    this.statusAfterSync,
  });

  static const notConnectedStatus = <String, dynamic>{
    'status': 'NOT_CONNECTED',
    'metrics': <Object>[],
  };

  Map<String, dynamic> statusJson;
  final GoogleHealthException? statusError;
  final Map<String, List<DailyMetricValue>> daily;
  final Map<String, List<HealthSessionValue>> sessions;
  final List<HealthSampleSummaryValue> heartRate;
  final Set<String> failingDaily;
  final GoogleHealthSyncResult? syncResult;
  final GoogleHealthException? syncError;
  final Completer<void>? syncCompleter;
  final Map<String, dynamic>? statusAfterSync;

  final List<String> calls = [];

  @override
  Future<GoogleHealthStatus> getStatus() async {
    calls.add('status');
    final error = statusError;
    if (error != null) {
      throw error;
    }
    return GoogleHealthStatus.fromJson(statusJson);
  }

  // connect(): returns [authorizationUrl] unless [connectError] is set.
  Uri authorizationUrl = Uri.parse(
    'https://accounts.google.com/o/oauth2/v2/auth?client_id=test&state=s',
  );
  GoogleHealthException? connectError;
  Completer<void>? connectCompleter;
  // disconnect(): switches the status to DISCONNECTED unless [disconnectError].
  GoogleHealthException? disconnectError;

  @override
  Future<GoogleHealthAuthorization> connect() async {
    calls.add('connect');
    await connectCompleter?.future;
    final error = connectError;
    if (error != null) {
      throw error;
    }
    return GoogleHealthAuthorization(url: authorizationUrl);
  }

  @override
  Future<GoogleHealthStatus> disconnect() async {
    calls.add('disconnect');
    final error = disconnectError;
    if (error != null) {
      throw error;
    }
    statusJson = {
      ...statusJson,
      'status': 'DISCONNECTED',
      'grantedScopes': const <String>[],
    };
    return GoogleHealthStatus.fromJson(statusJson);
  }

  @override
  Future<GoogleHealthSyncResult> sync() async {
    calls.add('sync');
    await syncCompleter?.future;
    final error = syncError;
    if (error != null) {
      throw error;
    }
    final after = statusAfterSync;
    if (after != null) {
      statusJson = after;
    }
    return syncResult ??
        const GoogleHealthSyncResult(
          result: GoogleHealthSyncResultKind.success,
        );
  }

  @override
  Future<List<DailyMetricValue>> getDailyMetrics(
    String metric, {
    required DateTime from,
    required DateTime to,
  }) async {
    calls.add('daily:$metric');
    if (failingDaily.contains(metric)) {
      throw const GoogleHealthException(GoogleHealthErrorKind.unexpected);
    }
    return daily[metric] ?? const [];
  }

  @override
  Future<List<HealthSessionValue>> getSessions(
    String type, {
    required DateTime from,
    required DateTime to,
  }) async {
    calls.add('sessions:$type');
    return sessions[type] ?? const [];
  }

  @override
  Future<List<HealthSampleSummaryValue>> getSampleSummaries(
    String dataType, {
    required DateTime from,
    required DateTime to,
  }) async {
    calls.add('samples:$dataType');
    return heartRate;
  }
}

Map<String, dynamic> connectedStatus({
  String status = 'CONNECTED',
  String? lastSyncAt = '2026-11-12T10:05:00Z',
  String? lastSyncResult = 'SUCCESS',
  Map<String, String> metrics = const {},
}) {
  return {
    'status': status,
    'connectedAt': '2026-11-12T10:01:00Z',
    'lastSyncAt': lastSyncAt,
    'lastSyncResult': lastSyncResult,
    'grantedScopes': [
      'activity_and_fitness.readonly',
      'health_metrics_and_measurements.readonly',
      'sleep.readonly',
    ],
    'metrics': [
      for (final entry in metrics.entries)
        {'metric': entry.key, 'availability': entry.value},
    ],
  };
}
