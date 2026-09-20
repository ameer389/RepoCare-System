import '../datasources/reports_remote_datasource.dart';
import '../models/get_medical_report_response.dart';
import '../models/get_medical_reports_response.dart';
import '../models/report_file_response.dart';
import '../models/report_insight_response.dart';
import '../models/retry_medical_report_response.dart';
import '../models/upload_medical_report_request.dart';
import '../models/upload_medical_report_response.dart';

// Keeps Reports UI code behind a backend API consumer boundary.
class ReportsRepository {
  const ReportsRepository(this._remoteDatasource);

  final ReportsRemoteDatasource _remoteDatasource;

  Future<GetMedicalReportsResponse> getReports() {
    return _remoteDatasource.getReports();
  }

  Future<GetMedicalReportResponse> getReport(String reportId) {
    return _remoteDatasource.getReport(reportId);
  }

  Future<ReportInsightResponse> getReportInsight(String reportId) {
    return _remoteDatasource.getReportInsight(reportId);
  }

  Future<RetryMedicalReportResponse> retryReport(String reportId) {
    return _remoteDatasource.retryReport(reportId);
  }

  Future<void> deleteReport(String reportId) {
    return _remoteDatasource.deleteReport(reportId);
  }

  Future<ReportFileResponse> getReportFile(String reportId) {
    return _remoteDatasource.getReportFile(reportId);
  }

  Future<UploadMedicalReportResponse> uploadReport(
    UploadMedicalReportRequest request,
  ) {
    return _remoteDatasource.uploadReport(request);
  }
}
