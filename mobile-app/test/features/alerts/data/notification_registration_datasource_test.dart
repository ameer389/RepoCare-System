import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/alerts/data/datasources/notification_registration_remote_datasource.dart';

void main() {
  test(
    'PUT uses the authenticated API path and Android registration body',
    () async {
      final adapter = _JsonAdapter();
      final datasource = _datasource(adapter);

      await datasource.register(
        installationId: 'installation-1',
        fcmToken: 'private-token',
      );

      expect(adapter.method, 'PUT');
      expect(adapter.path, '/notifications/registration');
      expect(adapter.data, {
        'installationId': 'installation-1',
        'fcmToken': 'private-token',
        'platform': 'ANDROID',
      });
    },
  );

  test(
    'DELETE encodes installation ID and accepts null response data',
    () async {
      final adapter = _JsonAdapter();
      final datasource = _datasource(adapter);

      await datasource.unregister('installation/1');

      expect(adapter.method, 'DELETE');
      expect(adapter.path, '/notifications/registration/installation%2F1');
    },
  );

  test('unsuccessful envelope is rejected', () async {
    final adapter = _JsonAdapter(success: false);
    final datasource = _datasource(adapter);

    expect(
      datasource.register(
        installationId: 'installation-1',
        fcmToken: 'private-token',
      ),
      throwsStateError,
    );
  });
}

NotificationRegistrationRemoteDatasource _datasource(_JsonAdapter adapter) {
  final client = DioClient(authInterceptor: _NoopAuthInterceptor())
    ..dio.httpClientAdapter = adapter;
  return NotificationRegistrationRemoteDatasource(client);
}

class _NoopAuthInterceptor extends AuthInterceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    handler.next(options);
  }
}

class _JsonAdapter implements HttpClientAdapter {
  _JsonAdapter({this.success = true});

  final bool success;
  String? method;
  String? path;
  Object? data;

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    method = options.method;
    path = options.path;
    data = options.data;
    return ResponseBody.fromString(
      jsonEncode({
        'success': success,
        'message': success ? 'ok' : 'failed',
        'data': null,
        'errors': null,
      }),
      200,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}
