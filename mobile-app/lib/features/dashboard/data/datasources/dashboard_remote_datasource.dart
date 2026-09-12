import '../../../../core/network/dio_client.dart';
import '../../../../core/network/models/api_response.dart';
import '../models/health_summary_model.dart';
import '../models/latest_sensor_readings_response.dart';

// Dashboard API client. Paths are relative to Dio's baseUrl, which already
// includes /api/v1.
class DashboardRemoteDatasource {
  const DashboardRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  // Dashboard reads prepared summary data; scoring is owned by the backend.
  Future<HealthSummaryModel> getHealthSummary() async {
    final response = await _dioClient.dio.get<Map<String, dynamic>>(
      '/health-summary',
    );
    final envelope = ApiResponse<HealthSummaryModel>.fromJson(
      response.data ?? const {},
      (json) => HealthSummaryModel.fromJson(json as Map<String, dynamic>),
    );

    final data = envelope.data;
    if (!envelope.success || data == null) {
      throw StateError('Dashboard health summary was not available.');
    }

    return data;
  }

  // Latest readings are a secondary dashboard source and may be absent.
  Future<GetLatestSensorReadingsResponse> getLatestSensorReadings() async {
    final response = await _dioClient.dio.get<Map<String, dynamic>>(
      '/sensor-readings/latest',
    );
    final envelope = ApiResponse<GetLatestSensorReadingsResponse>.fromJson(
      response.data ?? const {},
      (json) => GetLatestSensorReadingsResponse.fromJson(
        json as Map<String, dynamic>,
      ),
    );

    final data = envelope.data;
    if (!envelope.success || data == null) {
      throw StateError('Latest sensor readings were not available.');
    }

    return data;
  }
}
