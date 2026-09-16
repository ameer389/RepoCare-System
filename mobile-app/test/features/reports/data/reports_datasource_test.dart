import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/reports/data/datasources/reports_remote_datasource.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_request.dart';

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

  test(
    'uploadReport posts multipart form with reportName when provided',
    () async {
      final adapter = _JsonAdapter(_uploadBody(), statusCode: 201);
      final dioClient = DioClient(authInterceptor: _NoopAuthInterceptor())
        ..dio.httpClientAdapter = adapter;
      final datasource = ReportsRemoteDatasource(dioClient);

      final response = await datasource.uploadReport(
        const UploadMedicalReportRequest(
          file: MedicalReportUploadFile(
            fileName: 'annual.pdf',
            bytes: [1, 2, 3],
          ),
          reportType: 'MIXED',
          reportDate: '2026-09-16',
          reportName: ' Annual Lab Report ',
        ),
      );

      final formData = adapter.data as FormData;

      expect(adapter.method, 'POST');
      expect(adapter.path, '/reports');
      expect(adapter.contentType, startsWith('multipart/form-data'));
      expect(_fieldValue(formData, 'reportType'), 'MIXED');
      expect(_fieldValue(formData, 'reportDate'), '2026-09-16');
      expect(_fieldValue(formData, 'reportName'), 'Annual Lab Report');
      expect(formData.files.single.key, 'file');
      expect(formData.files.single.value.filename, 'annual.pdf');
      expect(response.reportId, 'rep_123456');
      expect(response.status, 'PROCESSING');
    },
  );

  test('uploadReport omits reportName when blank', () async {
    final adapter = _JsonAdapter(_uploadBody(), statusCode: 201);
    final dioClient = DioClient(authInterceptor: _NoopAuthInterceptor())
      ..dio.httpClientAdapter = adapter;
    final datasource = ReportsRemoteDatasource(dioClient);

    await datasource.uploadReport(
      const UploadMedicalReportRequest(
        file: MedicalReportUploadFile(fileName: 'cbc.png', bytes: [1, 2, 3]),
        reportType: 'CBC',
        reportDate: '2026-09-16',
        reportName: '   ',
      ),
    );

    final formData = adapter.data as FormData;

    expect(_fieldValue(formData, 'reportName'), isNull);
  });
}

class _NoopAuthInterceptor extends AuthInterceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    handler.next(options);
  }
}

class _JsonAdapter implements HttpClientAdapter {
  _JsonAdapter(this.body, {this.statusCode = 200});

  final Map<String, dynamic> body;
  final int statusCode;
  String? method;
  String? path;
  String? contentType;
  Object? data;

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    method = options.method;
    path = options.path;
    contentType = options.contentType;
    data = options.data;

    return ResponseBody.fromString(
      jsonEncode(body),
      statusCode,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}

Map<String, dynamic> _uploadBody() {
  return {
    'success': true,
    'message': 'Medical report uploaded successfully.',
    'data': {'reportId': 'rep_123456', 'status': 'PROCESSING'},
    'errors': null,
    'timestamp': '2026-07-03T17:30:00Z',
  };
}

String? _fieldValue(FormData formData, String key) {
  for (final field in formData.fields) {
    if (field.key == key) {
      return field.value;
    }
  }

  return null;
}
