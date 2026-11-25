import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/reports/data/datasources/reports_remote_datasource.dart';
import 'package:mobile/features/reports/data/models/report_file_response.dart';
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

  test('getReport calls GET /reports/{reportId} and parses data', () async {
    final adapter = _JsonAdapter({
      'success': true,
      'message': 'Medical report retrieved successfully.',
      'data': _reportDetailBody(),
      'errors': null,
      'timestamp': '2026-07-03T17:30:00Z',
    });
    final dioClient = DioClient(authInterceptor: _NoopAuthInterceptor())
      ..dio.httpClientAdapter = adapter;
    final datasource = ReportsRemoteDatasource(dioClient);

    final response = await datasource.getReport('rep_123456');

    expect(adapter.method, 'GET');
    expect(adapter.path, '/reports/rep_123456');
    expect(response.reportId, 'rep_123456');
    expect(response.biomarkers.single.code, 'HGB');
  });

  test('getReportInsight calls insight endpoint and parses data', () async {
    final adapter = _JsonAdapter({
      'success': true,
      'message': 'Report insight retrieved successfully.',
      'data': _insightBody(),
      'errors': null,
      'timestamp': '2026-07-04T12:30:00Z',
    });
    final dioClient = DioClient(authInterceptor: _NoopAuthInterceptor())
      ..dio.httpClientAdapter = adapter;
    final datasource = ReportsRemoteDatasource(dioClient);

    final response = await datasource.getReportInsight('rep_123456');

    expect(adapter.method, 'GET');
    expect(adapter.path, '/reports/rep_123456/insight');
    expect(response.abnormalFindings.single.biomarkerCode, 'HGB');
  });

  test('getReportInsight maps 404 and 422 to unavailable', () async {
    for (final statusCode in [404, 422]) {
      final adapter = _JsonAdapter({
        'success': false,
        'message': 'Report insight is not available for this report.',
        'data': null,
        'errors': null,
        'timestamp': '2026-07-04T12:30:00Z',
      }, statusCode: statusCode);
      final dioClient = DioClient(authInterceptor: _NoopAuthInterceptor())
        ..dio.httpClientAdapter = adapter;
      final datasource = ReportsRemoteDatasource(dioClient);

      expect(
        datasource.getReportInsight('rep_123456'),
        throwsA(isA<ReportInsightUnavailableException>()),
      );
    }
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

  test(
    'retryReport calls POST /reports/{reportId}/retry and parses data',
    () async {
      final adapter = _JsonAdapter({
        'success': true,
        'message': 'Medical report processing restarted successfully.',
        'data': {'reportId': 'rep_123456', 'status': 'PROCESSING'},
        'errors': null,
        'timestamp': '2026-07-03T17:30:00Z',
      });
      final dioClient = DioClient(authInterceptor: _NoopAuthInterceptor())
        ..dio.httpClientAdapter = adapter;
      final datasource = ReportsRemoteDatasource(dioClient);

      final response = await datasource.retryReport('rep_123456');

      expect(adapter.method, 'POST');
      expect(adapter.path, '/reports/rep_123456/retry');
      expect(response.reportId, 'rep_123456');
      expect(response.status, 'PROCESSING');
    },
  );

  test('deleteReport calls DELETE /reports/{reportId}', () async {
    final adapter = _JsonAdapter({
      'success': true,
      'message': 'Medical report deleted successfully.',
      'data': null,
      'errors': null,
      'timestamp': '2026-07-03T17:30:00Z',
    });
    final dioClient = DioClient(authInterceptor: _NoopAuthInterceptor())
      ..dio.httpClientAdapter = adapter;
    final datasource = ReportsRemoteDatasource(dioClient);

    await datasource.deleteReport('rep_123456');

    expect(adapter.method, 'DELETE');
    expect(adapter.path, '/reports/rep_123456');
  });

  test(
    'getReportFile calls file endpoint with byte response handling',
    () async {
      final adapter = _BytesAdapter(
        bytes: Uint8List.fromList([1, 2, 3, 4]),
        contentType: 'application/pdf',
      );
      final dioClient = DioClient(authInterceptor: _NoopAuthInterceptor())
        ..dio.httpClientAdapter = adapter;
      final datasource = ReportsRemoteDatasource(dioClient);

      final response = await datasource.getReportFile('rep_123456');

      expect(adapter.method, 'GET');
      expect(adapter.path, '/reports/rep_123456/file');
      expect(adapter.responseType, ResponseType.bytes);
      expect(response.bytes, [1, 2, 3, 4]);
      expect(response.contentType, 'application/pdf');
      expect(response.kind, ReportFileKind.pdf);
    },
  );

  test('report file MIME detection supports pdf jpeg png and unknown', () {
    expect(
      ReportFileResponse(
        bytes: Uint8List(0),
        contentType: 'application/pdf',
      ).kind,
      ReportFileKind.pdf,
    );
    expect(
      ReportFileResponse(bytes: Uint8List(0), contentType: 'image/jpeg').kind,
      ReportFileKind.jpeg,
    );
    expect(
      ReportFileResponse(bytes: Uint8List(0), contentType: 'image/png').kind,
      ReportFileKind.png,
    );
    expect(
      ReportFileResponse(bytes: Uint8List(0), contentType: 'text/plain').kind,
      ReportFileKind.unsupported,
    );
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

class _BytesAdapter implements HttpClientAdapter {
  _BytesAdapter({required this.bytes, required this.contentType});

  final Uint8List bytes;
  final String contentType;
  String? method;
  String? path;
  ResponseType? responseType;

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    method = options.method;
    path = options.path;
    responseType = options.responseType;

    return ResponseBody.fromBytes(
      bytes,
      200,
      headers: {
        Headers.contentTypeHeader: [contentType],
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

Map<String, dynamic> _reportDetailBody() {
  return {
    'reportId': 'rep_123456',
    'reportName': 'Annual CBC',
    'reportType': 'CBC',
    'detectedReportTypes': ['CBC'],
    'status': 'COMPLETED',
    'reportDate': '2026-06-20',
    'uploadedAt': '2026-06-20T13:25:11Z',
    'processedAt': '2026-06-20T13:26:05Z',
    'biomarkers': [
      {
        'code': 'HGB',
        'displayName': 'Hemoglobin',
        'panelType': 'CBC',
        'value': 14.2,
        'valueComparator': 'EQ',
        'unit': 'g/dL',
        'referenceMin': 13.0,
        'referenceMax': 17.0,
        'referenceRule': 'RANGE',
        'flag': 'NORMAL',
        'order': 1,
      },
    ],
  };
}

Map<String, dynamic> _insightBody() {
  return {
    'insightId': 'insight_001',
    'reportId': 'rep_123456',
    'language': 'en',
    'summary': 'Report insight summary.',
    'biomarkerExplanations': const [],
    'abnormalFindings': [
      {
        'biomarkerCode': 'HGB',
        'displayName': 'Hemoglobin',
        'flag': 'HIGH',
        'message': 'Hemoglobin is above the reference range.',
      },
    ],
    'recommendedFollowUp': 'Review with a healthcare professional.',
    'sourceAttribution': 'Source: MedlinePlus.',
    'knowledgeVersion': 'RC_INSIGHTS_V1',
    'generatedAt': '2026-07-04T12:30:00Z',
    'updatedAt': '2026-07-04T12:30:00Z',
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
