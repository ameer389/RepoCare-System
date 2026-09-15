import '../datasources/reports_remote_datasource.dart';
import '../models/get_medical_reports_response.dart';

// Keeps Reports UI code behind a backend API consumer boundary.
class ReportsRepository {
  const ReportsRepository(this._remoteDatasource);

  final ReportsRemoteDatasource _remoteDatasource;

  Future<GetMedicalReportsResponse> getReports() {
    return _remoteDatasource.getReports();
  }
}
