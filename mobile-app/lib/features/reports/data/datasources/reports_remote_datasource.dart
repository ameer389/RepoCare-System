import '../../../../core/network/dio_client.dart';
import '../../../../core/network/models/api_response.dart';
import '../models/get_medical_reports_response.dart';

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
