import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/devices/data/datasources/nightscout_remote_datasource.dart';
import 'package:mobile/features/devices/data/models/glucose_models.dart';
import 'package:mobile/features/devices/data/models/nightscout_models.dart';
import 'package:mobile/features/devices/data/nightscout_exception.dart';

// Synthetic responses only.
void main() {
  test('status, connect, sync, disconnect and glucose use the contract '
      'routes and parse the envelope', () async {
    final adapter = _Adapter((options) {
      return switch ((options.method, options.path)) {
        ('GET', '/devices/nightscout/status') => _ok({
          'state': 'SYNCED',
          'siteHost': 'demo.nightscoutpro.com',
          'latestReading': {
            'recordedAt': '2026-12-01T09:50:00Z',
            'valueMgDl': 128.0,
            'trend': 'FLAT',
          },
        }),
        ('POST', '/devices/nightscout/connect') => _ok({'state': 'SYNCING'}),
        ('POST', '/devices/nightscout/sync') => _ok({
          'result': 'PARTIAL',
          'status': {'state': 'SYNCED'},
        }),
        ('DELETE', '/devices/nightscout/connection') => _ok({
          'state': 'DISCONNECTED',
        }),
        ('GET', '/devices/nightscout/glucose') => _ok({
          'from': '2026-12-01T07:00:00Z',
          'to': '2026-12-01T10:00:00Z',
          'readings': [
            {
              'recordedAt': '2026-12-01T09:50:00Z',
              'value': 128.0,
              'unit': 'mg/dL',
              'direction': 'DOUBLE_UP',
            },
          ],
          'treatments': const <Object>[],
        }),
        ('GET', '/devices/nightscout/coverage') => _ok({
          'initialHistoryDays': 30,
          'availableHistoryDays': null,
          'readings': {'coverageFrom': null},
          'treatments': null,
        }),
        _ => _error(500, null),
      };
    });
    final datasource = _datasource(adapter);

    final status = await datasource.getStatus();
    expect(status.state, NightscoutConnectionState.synced);
    expect(status.latestReading?.valueMgDl, 128);
    expect(status.latestReading?.trend, GlucoseTrend.flat);

    final connected = await datasource.connect(
      siteUrl: 'https://demo.nightscoutpro.com',
      accessKey: 'synthetic-key-0001',
    );
    expect(connected.state, NightscoutConnectionState.syncing);
    expect(adapter.requests.last.data, {
      'siteUrl': 'https://demo.nightscoutpro.com',
      'accessKey': 'synthetic-key-0001',
    });

    final sync = await datasource.sync();
    expect(sync.result, NightscoutSyncResultKind.partial);
    expect(sync.status?.state, NightscoutConnectionState.synced);

    final disconnected = await datasource.disconnect();
    expect(disconnected.state, NightscoutConnectionState.disconnected);

    final glucose = await datasource.getGlucose(
      from: DateTime.utc(2026, 12, 1, 7),
      to: DateTime.utc(2026, 12, 1, 10),
      period: GlucosePeriod.hours3,
    );
    expect(adapter.requests.last.queryParameters, {
      'from': '2026-12-01T07:00:00.000Z',
      'to': '2026-12-01T10:00:00.000Z',
    });
    expect(glucose.history.readings.single.trend, GlucoseTrend.doubleUp);
    expect(glucose.history.statistics.count, 0);

    final coverage = await datasource.getCoverage();
    expect(coverage.initialHistoryDays, 30);
    expect(coverage.availableHistoryDays, isNull);
  });

  group('error mapping', () {
    Future<NightscoutException> failure(
      int status,
      String? code, {
      Map<String, List<String>> headers = const {},
      Future<Object?> Function(NightscoutRemoteDatasource)? call,
    }) async {
      final datasource = _datasource(
        _Adapter((_) => _error(status, code, headers: headers)),
      );
      try {
        await (call ??
            (d) => d.connect(
              siteUrl: 'https://demo.nightscoutpro.com',
              accessKey: 'synthetic-key-0001',
            ))(datasource);
      } on NightscoutException catch (error) {
        return error;
      }
      fail('expected a NightscoutException');
    }

    test('maps every contract code from errors[0].message', () async {
      const codes = {
        (422, 'INVALID_SITE_URL'): NightscoutErrorKind.invalidSiteUrl,
        (422, 'SITE_NOT_ALLOWED'): NightscoutErrorKind.siteNotAllowed,
        (422, 'INVALID_ACCESS_KEY'): NightscoutErrorKind.invalidAccessKey,
        (422, 'ACCESS_KEY_REJECTED'): NightscoutErrorKind.accessKeyRejected,
        (422, 'ACCESS_KEY_NOT_READ_ONLY'):
            NightscoutErrorKind.accessKeyNotReadOnly,
        (422, 'PERMISSION_MISSING'): NightscoutErrorKind.permissionMissing,
        (422, 'UNSUPPORTED_SERVER'): NightscoutErrorKind.unsupportedServer,
        (429, 'RATE_LIMITED'): NightscoutErrorKind.rateLimited,
        (502, 'UPSTREAM_UNAVAILABLE'): NightscoutErrorKind.upstreamUnavailable,
        (503, 'TEMPORARILY_UNAVAILABLE'):
            NightscoutErrorKind.temporarilyUnavailable,
        (409, 'NOT_CONNECTED'): NightscoutErrorKind.notConnected,
        (409, 'AUTH_FAILED'): NightscoutErrorKind.authFailed,
        (409, 'SYNC_IN_PROGRESS'): NightscoutErrorKind.syncInProgress,
        (409, 'SYNC_INTERRUPTED'): NightscoutErrorKind.syncInterrupted,
        (429, 'THROTTLED'): NightscoutErrorKind.throttled,
        (400, 'INVALID_RANGE'): NightscoutErrorKind.invalidRange,
      };
      for (final MapEntry(key: (status, code), :value) in codes.entries) {
        expect((await failure(status, code)).kind, value, reason: code);
      }
    });

    test('maps statuses without a code', () async {
      expect((await failure(400, null)).kind, NightscoutErrorKind.validation);
      // The backend's standard validation response: 422 with FIELD errors.
      final validation = await _datasource(_Adapter((_) => _fieldError(422)))
          .connect(siteUrl: '', accessKey: '')
          .then<NightscoutException?>(
            (_) => null,
            onError: (Object error) => error as NightscoutException,
          );
      expect(validation?.kind, NightscoutErrorKind.validation);
      expect(
        (await failure(401, null)).kind,
        NightscoutErrorKind.sessionExpired,
      );
      expect(
        (await failure(502, null)).kind,
        NightscoutErrorKind.upstreamUnavailable,
      );
      expect(
        (await failure(503, null)).kind,
        NightscoutErrorKind.temporarilyUnavailable,
      );
      expect((await failure(500, null)).kind, NightscoutErrorKind.unexpected);
      expect(
        (await failure(422, 'SOMETHING_NEW')).kind,
        NightscoutErrorKind.unexpected,
      );
    });

    test('404 on any route means the feature is not available', () async {
      final calls = <Future<Object?> Function(NightscoutRemoteDatasource)>[
        (d) => d.getStatus(),
        (d) => d.sync(),
        (d) => d.disconnect(),
        (d) => d.getCoverage(),
        (d) => d.getGlucose(
          from: DateTime.utc(2026, 12, 1),
          to: DateTime.utc(2026, 12, 1, 3),
          period: GlucosePeriod.hours3,
        ),
      ];
      for (final call in calls) {
        expect(
          (await failure(404, null, call: call)).kind,
          NightscoutErrorKind.notAvailable,
        );
      }
    });

    test('429 THROTTLED carries Retry-After seconds', () async {
      final error = await failure(
        429,
        'THROTTLED',
        headers: {
          'retry-after': ['42'],
        },
        call: (d) => d.sync(),
      );
      expect(error.kind, NightscoutErrorKind.throttled);
      expect(error.retryAfter, const Duration(seconds: 42));

      final noHeader = await failure(429, 'THROTTLED', call: (d) => d.sync());
      expect(noHeader.retryAfter, isNull);
    });

    test('no response is a network failure', () async {
      final datasource = _datasource(_Adapter((_) => throw StateError('x')));
      await expectLater(
        datasource.getStatus(),
        throwsA(
          isA<NightscoutException>().having(
            (e) => e.kind,
            'kind',
            NightscoutErrorKind.network,
          ),
        ),
      );
    });

    test('an envelope without data is unexpected', () async {
      final datasource = _datasource(
        _Adapter((_) => _Reply(200, {'success': false, 'data': null})),
      );
      await expectLater(
        datasource.getStatus(),
        throwsA(
          isA<NightscoutException>().having(
            (e) => e.kind,
            'kind',
            NightscoutErrorKind.unexpected,
          ),
        ),
      );
    });

    test('the exception never carries the access key', () async {
      final error = await failure(422, 'ACCESS_KEY_REJECTED');
      expect(error.toString(), isNot(contains('synthetic-key-0001')));
    });
  });
}

NightscoutRemoteDatasource _datasource(_Adapter adapter) {
  final client = DioClient(authInterceptor: _NoopAuthInterceptor())
    ..dio.httpClientAdapter = adapter;
  return NightscoutRemoteDatasource(client);
}

class _NoopAuthInterceptor extends AuthInterceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    handler.next(options);
  }
}

class _Reply {
  const _Reply(this.status, this.body, {this.headers = const {}});

  final int status;
  final Object? body;
  final Map<String, List<String>> headers;
}

/// The backend's standard validation response: field errors, no contract code.
_Reply _fieldError(int status) => _Reply(status, {
  'success': false,
  'message': 'Validation failed.',
  'data': null,
  'errors': [
    {'field': 'siteUrl', 'message': 'must not be blank'},
    {'field': 'accessKey', 'message': 'must not be blank'},
  ],
});

_Reply _ok(Map<String, dynamic> data) =>
    _Reply(200, {'success': true, 'message': 'ok', 'data': data});

_Reply _error(
  int status,
  String? code, {
  Map<String, List<String>> headers = const {},
}) {
  return _Reply(status, {
    'success': false,
    'message': 'Synthetic failure.',
    'data': null,
    'errors': code == null
        ? null
        : [
            {'field': 'nightscout', 'message': code},
          ],
  }, headers: headers);
}

class _Adapter implements HttpClientAdapter {
  _Adapter(this.respond);

  final _Reply Function(RequestOptions options) respond;
  final List<RequestOptions> requests = [];

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    requests.add(options);
    final reply = respond(options);
    return ResponseBody.fromString(
      jsonEncode(reply.body),
      reply.status,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
        ...reply.headers,
      },
    );
  }

  @override
  void close({bool force = false}) {}
}
