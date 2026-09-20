import 'dart:typed_data';

import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../../../../core/network/models/api_response.dart';
import '../models/get_medical_report_response.dart';
import '../models/get_medical_reports_response.dart';
import '../models/report_file_response.dart';
import '../models/report_insight_response.dart';
import '../models/retry_medical_report_response.dart';
import '../models/upload_medical_report_request.dart';
import '../models/upload_medical_report_response.dart';

class ReportInsightUnavailableException implements Exception {
  const ReportInsightUnavailableException();
}

// Calls Medical Reports endpoints through the authenticated backend API.
class ReportsRemoteDatasource {
  const ReportsRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  Future<GetMedicalReportsResponse> getReports() async {
    final response = await _dioClient.dio.get<Map<String, dynamic>>('/reports');
    final envelope = ApiResponse<GetMedicalReportsResponse>.fromJson(
      response.data ?? const <String, dynamic>{},
      (json) => GetMedicalReportsResponse.fromJson(_asMap(json)),
    );

    final reports = envelope.data;
    if (!envelope.success || reports == null) {
      throw StateError('Reports response did not include report data.');
    }

    return reports;
  }

  Future<GetMedicalReportResponse> getReport(String reportId) async {
    final response = await _dioClient.dio.get<Map<String, dynamic>>(
      '/reports/$reportId',
    );
    final envelope = ApiResponse<GetMedicalReportResponse>.fromJson(
      response.data ?? const <String, dynamic>{},
      (json) => GetMedicalReportResponse.fromJson(_asMap(json)),
    );

    final report = envelope.data;
    if (!envelope.success || report == null) {
      throw StateError('Report response did not include report data.');
    }

    return report;
  }

  Future<ReportInsightResponse> getReportInsight(String reportId) async {
    try {
      final response = await _dioClient.dio.get<Map<String, dynamic>>(
        '/reports/$reportId/insight',
      );
      final envelope = ApiResponse<ReportInsightResponse>.fromJson(
        response.data ?? const <String, dynamic>{},
        (json) => ReportInsightResponse.fromJson(_asMap(json)),
      );

      final insight = envelope.data;
      if (!envelope.success || insight == null) {
        throw StateError('Insight response did not include insight data.');
      }

      return insight;
    } on DioException catch (error) {
      final statusCode = error.response?.statusCode;
      if (statusCode == 404 || statusCode == 422) {
        throw const ReportInsightUnavailableException();
      }

      rethrow;
    }
  }

  Future<RetryMedicalReportResponse> retryReport(String reportId) async {
    final response = await _dioClient.dio.post<Map<String, dynamic>>(
      '/reports/$reportId/retry',
    );
    final envelope = ApiResponse<RetryMedicalReportResponse>.fromJson(
      response.data ?? const <String, dynamic>{},
      (json) => RetryMedicalReportResponse.fromJson(_asMap(json)),
    );

    final retryResponse = envelope.data;
    if (!envelope.success || retryResponse == null) {
      throw StateError('Retry response did not include report data.');
    }

    return retryResponse;
  }

  Future<void> deleteReport(String reportId) async {
    await _dioClient.dio.delete<void>('/reports/$reportId');
  }

  Future<ReportFileResponse> getReportFile(String reportId) async {
    final response = await _dioClient.dio.get<List<int>>(
      '/reports/$reportId/file',
      options: Options(
        responseType: ResponseType.bytes,
        headers: const {'Accept': '*/*'},
      ),
    );
    final bytes = response.data ?? const <int>[];
    final contentType =
        response.headers.value(Headers.contentTypeHeader) ??
        Headers.jsonContentType;

    return ReportFileResponse(
      bytes: Uint8List.fromList(bytes),
      contentType: contentType,
      filename: _filenameFromContentDisposition(
        response.headers.value('content-disposition'),
      ),
    );
  }

  Future<UploadMedicalReportResponse> uploadReport(
    UploadMedicalReportRequest request,
  ) async {
    final trimmedReportName = request.reportName?.trim();
    final multipartFile = await _multipartFile(request.file);
    final formData = FormData.fromMap({
      'file': multipartFile,
      'reportType': request.reportType,
      'reportDate': request.reportDate,
      if (trimmedReportName != null && trimmedReportName.isNotEmpty)
        'reportName': trimmedReportName,
    });

    final response = await _dioClient.dio.post<Map<String, dynamic>>(
      '/reports',
      data: formData,
    );
    final envelope = ApiResponse<UploadMedicalReportResponse>.fromJson(
      response.data ?? const <String, dynamic>{},
      (json) => UploadMedicalReportResponse.fromJson(_asMap(json)),
    );

    final uploadResponse = envelope.data;
    if (!envelope.success || uploadResponse == null) {
      throw StateError('Upload response did not include report data.');
    }

    return uploadResponse;
  }

  static Future<MultipartFile> _multipartFile(
    MedicalReportUploadFile file,
  ) async {
    final bytes = file.bytes;
    if (bytes != null) {
      return MultipartFile.fromBytes(bytes, filename: file.fileName);
    }

    final path = file.path;
    if (path == null || path.isEmpty) {
      throw StateError('Selected report file was not available.');
    }

    return MultipartFile.fromFile(path, filename: file.fileName);
  }

  static Map<String, dynamic> _asMap(Object? value) {
    if (value is Map<String, dynamic>) {
      return value;
    }
    if (value is Map) {
      return Map<String, dynamic>.from(value);
    }

    return const <String, dynamic>{};
  }

  static String? _filenameFromContentDisposition(String? value) {
    if (value == null || value.trim().isEmpty) {
      return null;
    }

    final match = RegExp(
      r'''filename\*?=(?:UTF-8'')?["']?([^;"']+)''',
      caseSensitive: false,
    ).firstMatch(value);
    return match?.group(1);
  }
}
