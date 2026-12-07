import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/devices/data/datasources/devices_remote_datasource.dart';
import 'package:mobile/features/devices/data/models/repocare_band_backend_models.dart';
import 'package:mobile/features/devices/data/repositories/repocare_band_backend_repository.dart';

Map<String, Object?> _device({
  String id = 'dev_band_1',
  String type = 'REPOCARE_BAND',
  String source = 'FLUTTER_BLE',
}) => {
  'deviceId': id,
  'deviceName': 'RepoCare Band',
  'deviceType': type,
  'connectionSource': source,
  'gatewayId': null,
  'status': 'CONNECTED',
  'batteryLevel': null,
  'lastSyncAt': null,
  'createdAt': '2026-11-27T10:00:00Z',
  'updatedAt': '2026-11-27T10:00:00Z',
};

({int status, Object body}) _ok(Object? data, {int status = 200}) => (
  status: status,
  body: {
    'success': true,
    'message': 'ok',
    'data': data,
    'errors': null,
    'timestamp': '2026-11-27T10:00:00Z',
  },
);

void main() {
  test('registers the band with the documented FLUTTER_BLE payload', () async {
    final adapter = _Adapter((o) {
      if (o.method == 'GET') return _ok({'devices': <Object>[]});
      return _ok(_device(), status: 201);
    });

    final device = await _repo(adapter).ensureRegistered();

    expect(device.deviceId, 'dev_band_1');
    expect(adapter.requests.map((r) => '${r.method} ${r.path}'), [
      'GET /devices',
      'POST /devices/register',
    ]);
    expect(adapter.requests.last.data, {
      'deviceName': 'RepoCare Band',
      'deviceType': 'REPOCARE_BAND',
      'connectionSource': 'FLUTTER_BLE',
      'gatewayId': null,
    });
  });

  test('an existing band record is reused without registering again', () async {
    final adapter = _Adapter(
      (_) => _ok({
        'devices': [
          _device(
            id: 'dev_cgm',
            type: 'GLUCOSE_API_SOURCE',
            source: 'EXTERNAL_API',
          ),
          _device(id: 'dev_band_7'),
        ],
      }),
    );

    final device = await _repo(adapter).ensureRegistered();

    expect(device.deviceId, 'dev_band_7');
    expect(adapter.requests.map((r) => r.method), ['GET']);
  });

  test(
    '409 already registered is not fatal: the existing record is fetched',
    () async {
      var lists = 0;
      final adapter = _Adapter((o) {
        if (o.method == 'POST') {
          return (
            status: 409,
            body: {
              'success': false,
              'message': 'Device is already registered.',
              'data': null,
              'errors': null,
            },
          );
        }
        lists++;
        return _ok({
          'devices': lists == 1 ? <Object>[] : [_device(id: 'dev_band_2')],
        });
      });

      final device = await _repo(adapter).ensureRegistered();

      expect(device.deviceId, 'dev_band_2');
      expect(adapter.requests.map((r) => '${r.method} ${r.path}'), [
        'GET /devices',
        'POST /devices/register',
        'GET /devices',
      ]);
    },
  );

  test('other registration failures surface as errors', () async {
    final adapter = _Adapter((o) {
      if (o.method == 'GET') return _ok({'devices': <Object>[]});
      return (
        status: 422,
        body: {'success': false, 'message': 'Validation failed.'},
      );
    });
    await expectLater(
      _repo(adapter).ensureRegistered(),
      throwsA(isA<DioException>()),
    );
  });

  test(
    'sensor readings follow the contract; no quality and no fabricated id',
    () async {
      final adapter = _Adapter((_) => _ok({'readingId': 'r1'}, status: 201));

      final outcome = await _repo(adapter).submitReading(
        SubmitSensorReadingRequest(
          deviceId: 'dev_band_1',
          readingType: 'bodyTemperature',
          value: 32.4,
          unit: 'celsius',
          recordedAt: DateTime.utc(2026, 11, 27, 10, 0, 5),
        ),
      );

      expect(outcome, SubmitReadingOutcome.created);
      final request = adapter.requests.single;
      expect('${request.method} ${request.path}', 'POST /sensor-readings');
      expect(request.data, {
        'deviceId': 'dev_band_1',
        'readingType': 'bodyTemperature',
        'value': 32.4,
        'unit': 'celsius',
        'recordedAt': '2026-11-27T10:00:05.000Z',
        'source': 'FLUTTER_BLE',
      });
      expect((request.data as Map).containsKey('quality'), isFalse);
      expect((request.data as Map).containsKey('clientReadingId'), isFalse);
    },
  );

  test(
    'clientReadingId is sent when given, and a 200 repeat is recognised',
    () async {
      final adapter = _Adapter((_) => _ok({'readingId': 'r1'}));

      final outcome = await _repo(adapter).submitReading(
        SubmitSensorReadingRequest(
          deviceId: 'dev_band_1',
          readingType: 'heartRate',
          value: 78,
          unit: 'bpm',
          recordedAt: DateTime.utc(2026, 11, 27, 10),
          clientReadingId: 'A1B2C3D4E5F60718-1A2B3C4D-5',
        ),
      );

      expect(outcome, SubmitReadingOutcome.alreadySubmitted);
      expect(
        (adapter.requests.single.data as Map)['clientReadingId'],
        'A1B2C3D4E5F60718-1A2B3C4D-5',
      );
    },
  );
}

RepoCareBandBackendRepository _repo(_Adapter adapter) {
  final client = DioClient(authInterceptor: _NoopAuthInterceptor())
    ..dio.httpClientAdapter = adapter;
  return RepoCareBandBackendRepository(DevicesRemoteDatasource(client));
}

class _NoopAuthInterceptor extends AuthInterceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    handler.next(options);
  }
}

class _Adapter implements HttpClientAdapter {
  _Adapter(this.reply);

  final ({int status, Object body}) Function(RequestOptions options) reply;
  final List<RequestOptions> requests = [];

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    requests.add(options);
    final response = reply(options);
    return ResponseBody.fromString(
      jsonEncode(response.body),
      response.status,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}
