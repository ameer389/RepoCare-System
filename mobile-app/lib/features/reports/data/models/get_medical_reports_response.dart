// Mirrors the documented GET /reports response DTO.
class GetMedicalReportsResponse {
  const GetMedicalReportsResponse({this.reports = const []});

  final List<MedicalReportSummary> reports;

  factory GetMedicalReportsResponse.fromJson(Map<String, dynamic> json) {
    final reports = json['reports'];

    return GetMedicalReportsResponse(
      reports: reports is List
          ? reports
                .whereType<Map<String, dynamic>>()
                .map(MedicalReportSummary.fromJson)
                .toList(growable: false)
          : const [],
    );
  }
}

class MedicalReportSummary {
  const MedicalReportSummary({
    required this.reportId,
    required this.reportName,
    required this.reportType,
    required this.detectedReportTypes,
    required this.status,
    required this.reportDate,
    required this.uploadedAt,
  });

  final String reportId;
  final String reportName;
  final String reportType;
  final List<String> detectedReportTypes;
  final String status;
  final String reportDate;
  final String uploadedAt;

  factory MedicalReportSummary.fromJson(Map<String, dynamic> json) {
    return MedicalReportSummary(
      reportId: json['reportId'] as String? ?? '',
      reportName: json['reportName'] as String? ?? '',
      reportType: json['reportType'] as String? ?? '',
      detectedReportTypes: _stringList(json['detectedReportTypes']),
      status: json['status'] as String? ?? '',
      reportDate: json['reportDate'] as String? ?? '',
      uploadedAt: json['uploadedAt'] as String? ?? '',
    );
  }
}

List<String> _stringList(Object? value) {
  if (value is! List) {
    return const [];
  }

  return value.whereType<String>().toList(growable: false);
}
