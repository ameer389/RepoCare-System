import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../../../../core/network/models/api_response.dart';
import '../models/get_medical_reports_response.dart';
import '../models/upload_medical_report_request.dart';
import '../models/upload_medical_report_response.dart';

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
}
