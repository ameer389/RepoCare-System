import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/reports/data/models/biomarker_response.dart';
import 'package:mobile/features/reports/data/models/get_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/models/report_insight_response.dart';
import 'package:mobile/features/reports/data/models/retry_medical_report_response.dart';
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

  group('RetryMedicalReportResponse', () {
    test('parses reportId and processing status', () {
      final response = RetryMedicalReportResponse.fromJson({
        'reportId': 'rep_123456',
        'status': 'PROCESSING',
      });

      expect(response.reportId, 'rep_123456');
      expect(response.status, 'PROCESSING');
    });
  });

  group('GetMedicalReportResponse', () {
    test('parses processing report with empty biomarkers', () {
      final report = GetMedicalReportResponse.fromJson({
        ..._detailJson(status: 'PROCESSING'),
        'biomarkers': [],
      });

      expect(report.reportId, 'rep_123456');
      expect(report.status, 'PROCESSING');
      expect(report.biomarkers, isEmpty);
      expect(report.processedAt, isNull);
    });

    test('parses completed report with biomarkers', () {
      final report = GetMedicalReportResponse.fromJson({
        ..._detailJson(),
        'processedAt': '2026-06-20T13:26:05Z',
        'biomarkers': [_biomarkerJson()],
      });

      expect(report.status, 'COMPLETED');
      expect(report.processedAt, '2026-06-20T13:26:05Z');
      expect(report.biomarkers.single.code, 'HGB');
    });

    test('parses multiple detectedReportTypes', () {
      final report = GetMedicalReportResponse.fromJson(
        _detailJson(
          reportType: 'MIXED',
          detectedReportTypes: ['LFT', 'KFT', 'BLOOD_GLUCOSE'],
        ),
      );

      expect(report.detectedReportTypes, ['LFT', 'KFT', 'BLOOD_GLUCOSE']);
    });
  });

  group('BiomarkerResponse', () {
    test('parses biomarker response', () {
      final biomarker = BiomarkerResponse.fromJson(_biomarkerJson());

      expect(biomarker.code, 'HGB');
      expect(biomarker.value, 14.2);
      expect(biomarker.valueComparator, 'EQ');
      expect(biomarker.referenceRule, 'RANGE');
      expect(biomarker.flag, 'NORMAL');
    });

    test('parses null biomarker value', () {
      final biomarker = BiomarkerResponse.fromJson(
        _biomarkerJson(value: null, valueComparator: null, flag: null),
      );

      expect(biomarker.value, isNull);
      expect(biomarker.valueComparator, isNull);
      expect(biomarker.flag, isNull);
    });

    test('parses EQ and bounded comparators', () {
      for (final comparator in ['EQ', 'GT', 'GTE', 'LT', 'LTE']) {
        final biomarker = BiomarkerResponse.fromJson(
          _biomarkerJson(valueComparator: comparator),
        );

        expect(biomarker.valueComparator, comparator);
      }
    });

    test('parses range and one-sided references', () {
      final range = BiomarkerResponse.fromJson(_biomarkerJson());
      final oneSided = BiomarkerResponse.fromJson(
        _biomarkerJson(
          referenceMin: 60.0,
          referenceMax: null,
          referenceRule: 'GTE',
        ),
      );

      expect(range.referenceRule, 'RANGE');
      expect(range.referenceMin, 13);
      expect(range.referenceMax, 17);
      expect(oneSided.referenceRule, 'GTE');
      expect(oneSided.referenceMin, 60);
      expect(oneSided.referenceMax, isNull);
    });

    test('parses null flag', () {
      final biomarker = BiomarkerResponse.fromJson(_biomarkerJson(flag: null));

      expect(biomarker.flag, isNull);
    });
  });

  group('ReportInsightResponse', () {
    test('parses report insight response', () {
      final insight = ReportInsightResponse.fromJson(_insightJson());

      expect(insight.insightId, 'insight_001');
      expect(insight.reportId, 'rep_123456');
      expect(insight.summary, contains('CBC'));
      expect(insight.recommendedFollowUp, contains('professional'));
      expect(insight.language, 'en');
      expect(insight.sourceAttribution, 'Source: MedlinePlus.');
      expect(insight.knowledgeVersion, 'RC_INSIGHTS_V1');
      expect(insight.biomarkerExplanations.map((e) => e.code), [
        'HGB',
        'LDL_C',
      ]);
      expect(insight.biomarkerExplanations.first.flag, isNull);
      expect(insight.biomarkerExplanations.last.flag, 'NORMAL');
    });

    test('parses abnormal findings', () {
      final insight = ReportInsightResponse.fromJson(_insightJson());
      final finding = insight.abnormalFindings.single;

      expect(finding.biomarkerCode, 'LDL_C');
      expect(finding.displayName, 'LDL');
      expect(finding.flag, 'HIGH');
      expect(finding.message, contains('above'));
    });

    test('preserves Arabic text, empty findings and nullable follow-up', () {
      final json = _insightJson()
        ..['language'] = 'ar'
        ..['summary'] = 'ملخص التقرير'
        ..['abnormalFindings'] = <Object>[]
        ..['recommendedFollowUp'] = null
        ..['sourceAttribution'] = 'المصدر: MedlinePlus.';
      final insight = ReportInsightResponse.fromJson(json);
      expect(insight.language, 'ar');
      expect(insight.summary, 'ملخص التقرير');
      expect(insight.abnormalFindings, isEmpty);
      expect(insight.recommendedFollowUp, isNull);
      expect(insight.sourceAttribution, 'المصدر: MedlinePlus.');
    });

    test('missing optional lists do not fabricate findings', () {
      final insight = ReportInsightResponse.fromJson({'reportId': 'rep'});
      expect(insight.biomarkerExplanations, isEmpty);
      expect(insight.abnormalFindings, isEmpty);
      expect(insight.recommendedFollowUp, isNull);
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

Map<String, dynamic> _detailJson({
  String reportId = 'rep_123456',
  String reportName = 'Annual CBC',
  String reportType = 'CBC',
  List<String> detectedReportTypes = const ['CBC'],
  String status = 'COMPLETED',
}) {
  return {
    'reportId': reportId,
    'reportName': reportName,
    'reportType': reportType,
    'detectedReportTypes': detectedReportTypes,
    'status': status,
    'reportDate': '2026-06-20',
    'uploadedAt': '2026-06-20T13:25:11Z',
    'processedAt': null,
    'biomarkers': [_biomarkerJson()],
  };
}

Map<String, dynamic> _biomarkerJson({
  Object? value = 14.2,
  String? valueComparator = 'EQ',
  Object? referenceMin = 13.0,
  Object? referenceMax = 17.0,
  String referenceRule = 'RANGE',
  String? flag = 'NORMAL',
}) {
  return {
    'code': 'HGB',
    'displayName': 'Hemoglobin',
    'panelType': 'CBC',
    'value': value,
    'valueComparator': valueComparator,
    'unit': 'g/dL',
    'referenceMin': referenceMin,
    'referenceMax': referenceMax,
    'referenceRule': referenceRule,
    'flag': flag,
    'order': 1,
  };
}

Map<String, dynamic> _insightJson() {
  return {
    'insightId': 'insight_001',
    'reportId': 'rep_123456',
    'language': 'en',
    'summary': 'Your CBC report contains structured biomarkers.',
    'biomarkerExplanations': [
      {
        'code': 'HGB',
        'displayName': 'Hemoglobin',
        'flag': null,
        'about': 'About hemoglobin.',
        'meaning': 'No comparison.',
      },
      {
        'code': 'LDL_C',
        'displayName': 'LDL',
        'flag': 'NORMAL',
        'about': 'About LDL.',
        'meaning': 'Within range.',
      },
    ],
    'abnormalFindings': [
      {
        'biomarkerCode': 'LDL_C',
        'displayName': 'LDL',
        'flag': 'HIGH',
        'message': 'LDL is above the reference range in this report.',
      },
    ],
    'recommendedFollowUp': 'Review this result with a healthcare professional.',
    'sourceAttribution': 'Source: MedlinePlus.',
    'knowledgeVersion': 'RC_INSIGHTS_V1',
    'generatedAt': '2026-07-04T12:30:00Z',
    'updatedAt': '2026-07-04T12:30:00Z',
  };
}
