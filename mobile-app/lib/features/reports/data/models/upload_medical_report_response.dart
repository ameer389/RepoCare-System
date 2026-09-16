class UploadMedicalReportResponse {
  const UploadMedicalReportResponse({
    required this.reportId,
    required this.status,
  });

  final String reportId;
  final String status;

  factory UploadMedicalReportResponse.fromJson(Map<String, dynamic> json) {
    return UploadMedicalReportResponse(
      reportId: json['reportId'] as String? ?? '',
      status: json['status'] as String? ?? '',
    );
  }
}
