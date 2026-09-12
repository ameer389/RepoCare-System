import '../datasources/dashboard_remote_datasource.dart';
import '../models/health_summary_model.dart';
import '../models/latest_sensor_readings_response.dart';

// Keeps API access behind a UI-friendly dashboard interface.
class DashboardRepository {
  const DashboardRepository(this._remoteDatasource);

  final DashboardRemoteDatasource _remoteDatasource;

  Future<HealthSummaryModel> getHealthSummary() {
    return _remoteDatasource.getHealthSummary();
  }

  Future<GetLatestSensorReadingsResponse> getLatestSensorReadings() {
    return _remoteDatasource.getLatestSensorReadings();
  }
}
