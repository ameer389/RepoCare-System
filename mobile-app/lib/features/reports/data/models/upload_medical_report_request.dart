class UploadMedicalReportRequest {
  const UploadMedicalReportRequest({
    required this.file,
    required this.reportType,
    required this.reportDate,
    this.reportName,
  });

  final MedicalReportUploadFile file;
  final String reportType;
  final String reportDate;
  final String? reportName;
}

class MedicalReportUploadFile {
  const MedicalReportUploadFile({
    required this.fileName,
    this.path,
    this.bytes,
  });

  final String fileName;
  final String? path;
  final List<int>? bytes;
}
