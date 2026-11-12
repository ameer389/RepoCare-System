import '../datasources/google_health_remote_datasource.dart';
import '../models/google_health_models.dart';

// Keeps Google Health UI code behind a backend API consumer boundary.
class GoogleHealthRepository {
  const GoogleHealthRepository(this._remoteDatasource);

  final GoogleHealthRemoteDatasource _remoteDatasource;

  Future<GoogleHealthStatus> getStatus() => _remoteDatasource.getStatus();

  Future<GoogleHealthAuthorization> connect() => _remoteDatasource.connect();

  Future<GoogleHealthStatus> disconnect() => _remoteDatasource.disconnect();

  Future<GoogleHealthSyncResult> sync() => _remoteDatasource.sync();

  Future<List<DailyMetricValue>> getDailyMetrics(
    String metric, {
    required DateTime from,
    required DateTime to,
  }) => _remoteDatasource.getDailyMetrics(metric, from: from, to: to);

  Future<List<HealthSessionValue>> getSessions(
    String type, {
    required DateTime from,
    required DateTime to,
  }) => _remoteDatasource.getSessions(type, from: from, to: to);

  Future<List<HealthSampleSummaryValue>> getSampleSummaries(
    String dataType, {
    required DateTime from,
    required DateTime to,
  }) => _remoteDatasource.getSampleSummaries(dataType, from: from, to: to);
}
