class RetryMedicalReportResponse {
  const RetryMedicalReportResponse({
    required this.reportId,
    required this.status,
  });

  final String reportId;
  final String status;

  factory RetryMedicalReportResponse.fromJson(Map<String, dynamic> json) {
    return RetryMedicalReportResponse(
      reportId: json['reportId'] as String? ?? '',
      status: json['status'] as String? ?? '',
    );
  }
}
