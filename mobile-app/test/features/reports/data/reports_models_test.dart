import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_response.dart';

void main() {
  group('MedicalReportSummary', () {
    test('parses report summary', () {
      final response = GetMedicalReportsResponse.fromJson({
        'reports': [_reportJson()],
      });

      final report = response.reports.single;

      expect(report.reportId, 'rep_123456');
      expect(report.reportName, 'Annual CBC');
      expect(report.reportType, 'CBC');
      expect(report.detectedReportTypes, ['CBC']);
      expect(report.status, 'COMPLETED');
      expect(report.reportDate, '2026-06-20');
      expect(report.uploadedAt, '2026-06-20T13:25:11Z');
    });

    test('parses multiple detectedReportTypes', () {
      final response = GetMedicalReportsResponse.fromJson({
        'reports': [
          _reportJson(
            reportType: 'MIXED',
            detectedReportTypes: ['LFT', 'KFT', 'BLOOD_GLUCOSE'],
          ),
        ],
      });

      expect(response.reports.single.detectedReportTypes, [
        'LFT',
        'KFT',
        'BLOOD_GLUCOSE',
      ]);
    });

    test('parses empty detectedReportTypes', () {
      final response = GetMedicalReportsResponse.fromJson({
        'reports': [_reportJson(detectedReportTypes: const [])],
      });

      expect(response.reports.single.detectedReportTypes, isEmpty);
    });

    test('parses all supported statuses', () {
      for (final status in [
        'PROCESSING',
        'COMPLETED',
        'FAILED',
        'UNSUPPORTED',
      ]) {
        final response = GetMedicalReportsResponse.fromJson({
          'reports': [_reportJson(status: status)],
        });

        expect(response.reports.single.status, status);
      }
    });

    test('parses dates safely', () {
      final valid = GetMedicalReportsResponse.fromJson({
        'reports': [_reportJson()],
      }).reports.single;
      final invalid = GetMedicalReportsResponse.fromJson({
        'reports': [
          _reportJson(reportDate: 'not-a-date', uploadedAt: 'not-a-timestamp'),
        ],
      }).reports.single;

      expect(DateTime.tryParse(valid.reportDate), isNotNull);
      expect(DateTime.tryParse(valid.uploadedAt), isNotNull);
      expect(invalid.reportDate, 'not-a-date');
      expect(invalid.uploadedAt, 'not-a-timestamp');
    });
  });

  group('UploadMedicalReportResponse', () {
    test('parses reportId and status', () {
      final response = UploadMedicalReportResponse.fromJson({
        'reportId': 'rep_123456',
        'status': 'PROCESSING',
      });

      expect(response.reportId, 'rep_123456');
      expect(response.status, 'PROCESSING');
    });
  });
}

Map<String, dynamic> _reportJson({
  String reportId = 'rep_123456',
  String reportName = 'Annual CBC',
  String reportType = 'CBC',
  List<String> detectedReportTypes = const ['CBC'],
  String status = 'COMPLETED',
  String reportDate = '2026-06-20',
  String uploadedAt = '2026-06-20T13:25:11Z',
}) {
  return {
    'reportId': reportId,
    'reportName': reportName,
    'reportType': reportType,
    'detectedReportTypes': detectedReportTypes,
    'status': status,
    'reportDate': reportDate,
    'uploadedAt': uploadedAt,
  };
}
