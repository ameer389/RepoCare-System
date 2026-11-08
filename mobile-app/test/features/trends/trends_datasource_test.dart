import 'dart:convert';
import 'dart:typed_data';
import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/trends/data/datasources/trends_remote_datasource.dart';

void main() {
  test('calls authenticated GET /trends with no default filters', () async {
    final adapter = _Adapter(true);
    final client = DioClient(authInterceptor: _TestAuth())
      ..dio.httpClientAdapter = adapter;
    final data = await TrendsRemoteDatasource(client).getTrends();
    expect(adapter.method, 'GET');
    expect(adapter.path, '/trends');
    expect(adapter.query, isEmpty);
    expect(adapter.authorization, 'Bearer test-token');
    expect(data.allTrends, isEmpty);
  });

  test('passes optional filters and rejects failed envelope', () async {
    final adapter = _Adapter(false);
    final client = DioClient(authInterceptor: _TestAuth())
      ..dio.httpClientAdapter = adapter;
    final source = TrendsRemoteDatasource(client);
    await expectLater(
      source.getTrends(
        category: 'BIOMARKER',
        from: DateTime(2026, 1, 2),
        to: DateTime(2026, 2, 3),
        limit: 4,
      ),
      throwsStateError,
    );
    expect(adapter.query, {
      'category': 'BIOMARKER',
      'from': '2026-01-02',
      'to': '2026-02-03',
      'limit': 4,
    });
  });
}

class _TestAuth extends AuthInterceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    options.headers['Authorization'] = 'Bearer test-token';
    handler.next(options);
  }
}

class _Adapter implements HttpClientAdapter {
  _Adapter(this.success);
  final bool success;
  String? method, path, authorization;
  Map<String, dynamic>? query;
  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    method = options.method;
    path = options.path;
    query = options.queryParameters;
    authorization = options.headers['Authorization'] as String?;
    return ResponseBody.fromString(
      jsonEncode({
        'success': success,
        'message': 'ok',
        'data': success
            ? {
                'biomarkerTrends': [],
                'sensorTrends': [],
                'healthScoreTrend': null,
                'generatedAt': '2026-10-12T10:00:00Z',
              }
            : null,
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
