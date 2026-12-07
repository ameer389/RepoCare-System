import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/google_health_exception.dart';
import 'package:mobile/features/devices/data/models/google_health_models.dart';

void main() {
  test(
    'status parses the contract example and keeps unknown values explicit',
    () {
      final status = GoogleHealthStatus.fromJson({
        'status': 'CONNECTED',
        'connectedAt': '2026-11-12T10:01:00Z',
        'lastSyncAt': '2026-11-12T10:05:00Z',
        'lastSyncResult': 'PARTIAL',
        'grantedScopes': ['sleep.readonly'],
        'metrics': [
          {
            'metric': 'steps',
            'availability': 'HAS_DATA',
            'syncedThrough': '2026-11-12T10:05:00Z',
          },
          {'metric': 'hrv', 'availability': 'UNKNOWN'},
          {'metric': 'vo2_max', 'availability': 'SOMETHING_NEW'},
          {'availability': 'HAS_DATA'},
        ],
      });

      expect(status.status, GoogleHealthConnectionStatus.connected);
      expect(status.status.isLinked, isTrue);
      expect(status.lastSyncResult, GoogleHealthSyncResultKind.partial);
      expect(status.metrics, hasLength(3));
      expect(status.availabilityOf('steps'), GoogleHealthAvailability.hasData);
      expect(status.availabilityOf('hrv'), GoogleHealthAvailability.unknown);
      expect(
        status.availabilityOf('vo2_max'),
        GoogleHealthAvailability.unknown,
      );
      expect(
        status.availabilityOf('missing'),
        GoogleHealthAvailability.unknown,
      );
      expect(
        GoogleHealthConnectionStatus.fromBackend('NEEDS_REAUTH').isLinked,
        isTrue,
      );
      expect(
        GoogleHealthConnectionStatus.fromBackend('DISCONNECTED').isLinked,
        isFalse,
      );
    },
  );

  test(
    'sync result and health values parse; incomplete values are dropped',
    () {
      final result = GoogleHealthSyncResult.fromJson({
        'result': 'PARTIAL',
        'syncedMetrics': ['steps'],
        'pendingMetrics': ['heart_rate_samples'],
        'failedMetrics': [],
        'storedRecords': 42,
      });
      expect(result.result, GoogleHealthSyncResultKind.partial);
      expect(result.pendingMetrics, ['heart_rate_samples']);
      expect(result.storedRecords, 42);

      final weight = DailyMetricValue.fromJson({
        'metric': 'weight',
        'date': '2026-11-10',
        'value': 81.2,
        'unit': 'kg',
        'origin': 'MANUAL',
      })!;
      expect(weight.origin, HealthDataOrigin.manual);
      expect(weight.date, DateTime(2026, 11, 10));
      expect(
        DailyMetricValue.fromJson({'metric': 'steps', 'date': '2026-11-10'}),
        isNull,
      );

      final sleep = HealthSessionValue.fromJson({
        'sessionType': 'SLEEP',
        'startTime': '2026-11-11T21:00:00Z',
        'endTime': '2026-11-12T05:00:00Z',
        'origin': 'WEARABLE',
      })!;
      expect(sleep.minutes, 480);

      final hour = HealthSampleSummaryValue.fromJson({
        'start': '2026-11-12T10:00:00Z',
        'end': '2026-11-12T11:00:00Z',
        'count': 600,
        'avg': 66.4,
        'origin': 'WEARABLE',
      })!;
      expect(hour.average, 66.4);
      expect(HealthDataOrigin.fromBackend('MIXED'), HealthDataOrigin.other);
    },
  );

  test('backend errors map to app error kinds without response bodies', () {
    expect(_kind(404), GoogleHealthErrorKind.notAvailable);
    expect(
      _kind(409, reason: 'NOT_CONNECTED'),
      GoogleHealthErrorKind.notConnected,
    );
    expect(
      _kind(409, reason: 'NEEDS_REAUTH'),
      GoogleHealthErrorKind.needsReauth,
    );
    expect(
      _kind(409, reason: 'SYNC_IN_PROGRESS'),
      GoogleHealthErrorKind.syncInProgress,
    );
    expect(_kind(409), GoogleHealthErrorKind.unexpected);
    expect(_kind(502), GoogleHealthErrorKind.providerUnavailable);
    expect(_kind(503), GoogleHealthErrorKind.providerUnavailable);
    expect(_kind(500), GoogleHealthErrorKind.unexpected);

    final throttled = GoogleHealthException.fromDio(
      _error(
        429,
        headers: {
          'retry-after': ['42'],
        },
      ),
    );
    expect(throttled.kind, GoogleHealthErrorKind.throttled);
    expect(throttled.retryAfter, const Duration(seconds: 42));

    final offline = GoogleHealthException.fromDio(
      DioException(
        requestOptions: RequestOptions(path: '/devices/google-health/sync'),
        type: DioExceptionType.connectionError,
      ),
    );
    expect(offline.kind, GoogleHealthErrorKind.network);
  });
}

GoogleHealthErrorKind _kind(int status, {String? reason}) {
  return GoogleHealthException.fromDio(_error(status, reason: reason)).kind;
}

DioException _error(
  int status, {
  String? reason,
  Map<String, List<String>> headers = const {},
}) {
  final options = RequestOptions(path: '/devices/google-health/sync');
  return DioException(
    requestOptions: options,
    response: Response<Map<String, dynamic>>(
      requestOptions: options,
      statusCode: status,
      headers: Headers.fromMap(headers),
      data: {
        'success': false,
        'message': 'failure',
        'errors': reason == null
            ? null
            : [
                {'field': 'googleHealth', 'message': reason},
              ],
      },
    ),
  );
}
