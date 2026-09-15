import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/reports/data/datasources/reports_remote_datasource.dart';

void main() {
  test('getReports calls GET /reports and parses ApiResponse data', () async {
    final adapter = _JsonAdapter({
      'success': true,
      'message': 'Medical reports retrieved successfully.',
      'data': {
        'reports': [
          {
            'reportId': 'rep_123456',
            'reportName': 'Annual CBC',
            'reportType': 'CBC',
            'detectedReportTypes': ['CBC'],
            'status': 'COMPLETED',
            'reportDate': '2026-06-20',
            'uploadedAt': '2026-06-20T13:25:11Z',
          },
        ],
      },
      'errors': null,
      'timestamp': '2026-07-03T17:30:00Z',
    });
    final dioClient = DioClient(authInterceptor: _NoopAuthInterceptor())
      ..dio.httpClientAdapter = adapter;
    final datasource = ReportsRemoteDatasource(dioClient);

    final response = await datasource.getReports();

    expect(adapter.method, 'GET');
    expect(adapter.path, '/reports');
    expect(response.reports.single.reportName, 'Annual CBC');
  });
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

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    method = options.method;
    path = options.path;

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
