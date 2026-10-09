import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/alerts/data/datasources/alerts_remote_datasource.dart';
import 'package:mobile/features/alerts/data/models/update_alert_status_request.dart';

void main() {
  test(
    'getAlerts calls GET /alerts without filters and parses envelope',
    () async {
      final adapter = _JsonAdapter(
        _envelope({
          'alerts': [_alertJson()],
        }),
      );
      final datasource = _datasource(adapter);

      final response = await datasource.getAlerts();

      expect(adapter.method, 'GET');
      expect(adapter.path, '/alerts');
      expect(adapter.queryParameters, isEmpty);
      expect(response.alerts.single.alertId, 'alert-1');
    },
  );

  test('updateAlertStatus patches encoded alert path with READ', () async {
    final adapter = _JsonAdapter(
      _envelope({..._alertJson(), 'status': 'READ'}),
    );
    final datasource = _datasource(adapter);

    final response = await datasource.updateAlertStatus(
      'alert/1',
      const UpdateAlertStatusRequest(status: AlertStatusUpdate.read),
    );

    expect(adapter.method, 'PATCH');
    expect(adapter.path, '/alerts/alert%2F1/status');
    expect(adapter.data, {'status': 'READ'});
    expect(response.status.apiValue, 'READ');
  });
}

AlertsRemoteDatasource _datasource(_JsonAdapter adapter) {
  final client = DioClient(authInterceptor: _NoopAuthInterceptor())
    ..dio.httpClientAdapter = adapter;
  return AlertsRemoteDatasource(client);
}

class _NoopAuthInterceptor extends AuthInterceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    handler.next(options);
  }
}

class _JsonAdapter implements HttpClientAdapter {
  _JsonAdapter(this.body);

  final Map<String, dynamic> body;
  String? method;
  String? path;
  Map<String, dynamic>? queryParameters;
  Object? data;

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    method = options.method;
    path = options.path;
    queryParameters = options.queryParameters;
    data = options.data;
    return ResponseBody.fromString(
      jsonEncode(body),
      200,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}

Map<String, dynamic> _envelope(Object data) => {
  'success': true,
  'message': 'ok',
  'data': data,
  'errors': null,
  'timestamp': '2026-10-01T12:00:00Z',
};

Map<String, dynamic> _alertJson() => {
  'alertId': 'alert-1',
  'reasonCode': 'ABNORMAL_BIOMARKER',
  'title': 'Report results need attention',
  'message': 'Review your completed report.',
  'severity': 'MEDIUM',
  'sourceType': 'MEDICAL_REPORT',
  'sourceId': 'report-1',
  'status': 'UNREAD',
  'createdAt': '2026-09-30T12:00:00Z',
  'readAt': null,
  'dismissedAt': null,
  'updatedAt': '2026-09-30T12:00:00Z',
};
