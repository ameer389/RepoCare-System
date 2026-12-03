import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/devices/data/datasources/medtronic_remote_datasource.dart';
import 'package:mobile/features/devices/data/medtronic_exception.dart';
import 'package:mobile/features/devices/data/models/medtronic_models.dart';

void main() {
  test(
    'status, latest and history call the backend Medtronic endpoints',
    () async {
      final adapter = _Adapter((options) {
        return switch (options.path) {
          '/devices/medtronic/status' => _ok({'status': 'CONNECTED'}),
          '/devices/medtronic/glucose/latest' => _ok({
            'reading': null,
            'stale': true,
          }),
          '/devices/medtronic/glucose' => _ok({
            'period': options.queryParameters['period'],
            'from': '2026-11-22T06:00:00Z',
            'to': '2026-11-22T12:00:00Z',
            'readings': <Object>[],
          }),
          _ => _status(500, const {}),
        };
      });
      final datasource = _datasource(adapter);

      expect(
        (await datasource.getStatus('uid-a')).status,
        MedtronicConnectionStatus.connected,
      );
      expect((await datasource.getLatestGlucose('uid-a')).reading, isNull);
      final history = await datasource.getGlucoseHistory(
        'uid-a',
        GlucosePeriod.hours6,
      );

      expect(history.period, GlucosePeriod.hours6);
      expect(adapter.requests.map((r) => '${r.method} ${r.path}'), [
        'GET /devices/medtronic/status',
        'GET /devices/medtronic/glucose/latest',
        'GET /devices/medtronic/glucose',
      ]);
      expect(adapter.requests.last.queryParameters, {'period': '6h'});
    },
  );

  test('connect sends only the CareLink username, never a password', () async {
    final adapter = _Adapter(
      (_) => _ok({
        'authorizationUrl':
            'https://carelink-login.minimed.eu/authorize?state=x',
        'redirectScheme': 'com.medtronic.carepartner',
        'expiresAt': '2026-11-22T12:10:00Z',
      }),
    );

    final authorization = await _datasource(
      adapter,
    ).connect('uid-a', 'patient@example.com');

    final request = adapter.requests.single;
    expect(
      '${request.method} ${request.path}',
      'POST /devices/medtronic/connect',
    );
    expect(request.data, {'careLinkUsername': 'patient@example.com'});
    expect(authorization.isMedtronicSignInPage, isTrue);
    expect(authorization.expiresAt, DateTime.utc(2026, 11, 22, 12, 10));
  });

  test('connect rejects a malformed authorization URL', () async {
    final adapter = _Adapter(
      (_) => _ok({
        'authorizationUrl': r'https://evil.com\@carelink-login.minimed.eu/',
      }),
    );

    await expectLater(
      _datasource(adapter).connect('uid-a', 'patient@example.com'),
      throwsA(
        isA<MedtronicException>().having(
          (e) => e.kind,
          'kind',
          MedtronicErrorKind.unexpected,
        ),
      ),
    );
  });

  test(
    'disconnect uses DELETE /connection; sync allows a long backend sync',
    () async {
      final adapter = _Adapter((options) {
        return options.method == 'DELETE'
            ? _ok({'status': 'DISCONNECTED'})
            : _ok({'result': 'SUCCESS', 'added': 2, 'updated': 0});
      });
      final datasource = _datasource(adapter);

      expect(
        (await datasource.disconnect('uid-a')).status,
        MedtronicConnectionStatus.disconnected,
      );
      expect((await datasource.sync('uid-a')).added, 2);

      expect(adapter.requests.map((r) => '${r.method} ${r.path}'), [
        'DELETE /devices/medtronic/connection',
        'POST /devices/medtronic/sync',
      ]);
      expect(
        adapter.requests.last.receiveTimeout,
        MedtronicRemoteDatasource.syncReceiveTimeout,
      );
    },
  );

  group('errors', () {
    Future<MedtronicException> failure(_Adapter adapter) async {
      try {
        await _datasource(adapter).sync('uid-a');
      } on MedtronicException catch (error) {
        return error;
      }
      fail('expected a MedtronicException');
    }

    Map<String, dynamic> conflict(String reason) => {
      'success': false,
      'message': 'Conflict',
      'errors': [
        {'field': 'medtronic', 'message': reason},
      ],
    };

    test('maps HTTP status codes', () async {
      const cases = {
        400: MedtronicErrorKind.connectRejected,
        401: MedtronicErrorKind.sessionExpired,
        404: MedtronicErrorKind.notAvailable,
        502: MedtronicErrorKind.providerUnavailable,
        503: MedtronicErrorKind.providerUnavailable,
        500: MedtronicErrorKind.unexpected,
      };
      for (final MapEntry(:key, :value) in cases.entries) {
        final error = await failure(_Adapter((_) => _status(key, const {})));
        expect(error.kind, value, reason: 'HTTP $key');
      }
    });

    test('maps every 409 reason', () async {
      const cases = {
        'SYNC_IN_PROGRESS': MedtronicErrorKind.syncInProgress,
        'SYNC_SUPERSEDED': MedtronicErrorKind.syncSuperseded,
        'NOT_CONNECTED': MedtronicErrorKind.notConnected,
        'NEEDS_REAUTH': MedtronicErrorKind.needsReauth,
        'SESSION_UNREADABLE': MedtronicErrorKind.needsReauth,
        'SOMETHING_ELSE': MedtronicErrorKind.unexpected,
      };
      for (final MapEntry(:key, :value) in cases.entries) {
        final error = await failure(
          _Adapter((_) => _status(409, conflict(key))),
        );
        expect(error.kind, value, reason: key);
      }
    });

    test('429 carries Retry-After when present', () async {
      final withHeader = await failure(
        _Adapter(
          (_) => _status(
            429,
            const {},
            headers: {
              'retry-after': ['42'],
            },
          ),
        ),
      );
      expect(withHeader.kind, MedtronicErrorKind.throttled);
      expect(withHeader.retryAfter, const Duration(seconds: 42));

      final without = await failure(_Adapter((_) => _status(429, const {})));
      expect(without.kind, MedtronicErrorKind.throttled);
      expect(without.retryAfter, isNull);
    });

    test('timeouts and missing responses are network failures', () async {
      final timeout = await failure(
        _Adapter(
          (options) => throw DioException(
            requestOptions: options,
            type: DioExceptionType.receiveTimeout,
          ),
        ),
      );
      expect(timeout.kind, MedtronicErrorKind.timeout);

      final offline = await failure(
        _Adapter(
          (options) => throw DioException(
            requestOptions: options,
            type: DioExceptionType.connectionError,
          ),
        ),
      );
      expect(offline.kind, MedtronicErrorKind.network);
    });

    test('an envelope without success or data is rejected', () async {
      final error = await failure(
        _Adapter((_) => _status(200, {'success': false, 'data': null})),
      );
      expect(error.kind, MedtronicErrorKind.unexpected);
    });

    test('a history response with an invalid window is rejected', () async {
      final adapter = _Adapter(
        (_) => _ok({'from': null, 'to': null, 'readings': <Object>[]}),
      );
      await expectLater(
        _datasource(adapter).getGlucoseHistory('uid-a', GlucosePeriod.hours3),
        throwsA(
          isA<MedtronicException>().having(
            (e) => e.kind,
            'kind',
            MedtronicErrorKind.unexpected,
          ),
        ),
      );
    });
  });
}

MedtronicRemoteDatasource _datasource(_Adapter adapter) {
  final client = DioClient(authInterceptor: _NoopAuthInterceptor())
    ..dio.httpClientAdapter = adapter;
  return MedtronicRemoteDatasource(client);
}

class _NoopAuthInterceptor extends AuthInterceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    handler.next(options);
  }
}

class _Reply {
  const _Reply(this.statusCode, this.body, this.headers);

  final int statusCode;
  final Map<String, dynamic> body;
  final Map<String, List<String>> headers;
}

_Reply _ok(Map<String, dynamic> data) => _Reply(200, {
  'success': true,
  'message': 'OK',
  'data': data,
  'errors': <Object>[],
  'timestamp': '2026-11-22T12:00:00Z',
}, const {});

_Reply _status(
  int code,
  Map<String, dynamic> body, {
  Map<String, List<String>> headers = const {},
}) => _Reply(code, body, headers);

class _Adapter implements HttpClientAdapter {
  _Adapter(this.reply);

  final _Reply Function(RequestOptions options) reply;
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
      response.statusCode,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
        ...response.headers,
      },
    );
  }

  @override
  void close({bool force = false}) {}
}
