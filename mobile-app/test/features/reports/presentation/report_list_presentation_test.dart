import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/presentation/report_formatting.dart';
import 'package:mobile/features/reports/presentation/report_presentation.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

MedicalReportSummary _report(
  String id, {
  String name = '',
  String type = 'CBC',
  List<String> detected = const [],
  String status = 'COMPLETED',
  String date = '2026-10-14',
  String uploadedAt = '2026-10-14T12:00:00Z',
}) {
  return MedicalReportSummary(
    reportId: id,
    reportName: name,
    reportType: type,
    detectedReportTypes: detected,
    status: status,
    reportDate: date,
    uploadedAt: uploadedAt,
  );
}

void main() {
  final AppLocalizations en = AppLocalizationsEn();
  final AppLocalizations ar = AppLocalizationsAr();

  setUpAll(() async {
    await initializeDateFormatting('ar');
    await initializeDateFormatting('en');
  });

  group('reportPanelIdentity', () {
    test('maps each panel to its icon and AppColors tint / colour', () {
      expect(
        reportPanelIdentity('CBC'),
        const ReportPanelIdentity(
          icon: Icons.bloodtype_outlined,
          tint: AppColors.highTint,
          color: AppColors.highText,
        ),
      );
      expect(reportPanelIdentity('LIPID_PROFILE').tint, AppColors.lowTint);
      expect(reportPanelIdentity('LIPID_PROFILE').color, AppColors.lowText);
      expect(reportPanelIdentity('KFT').icon, Icons.waves_outlined);
      // Not a funnel: it would read as a filter control next to the chips.
      expect(reportPanelIdentity('KFT').icon, isNot(Icons.filter_alt_outlined));
      expect(reportPanelIdentity('KFT').tint, AppColors.brandTint);
      expect(reportPanelIdentity('KFT').color, AppColors.brand);
      expect(reportPanelIdentity('LFT').tint, AppColors.normalTint);
      expect(reportPanelIdentity('LFT').color, AppColors.normalText);
      expect(
        reportPanelIdentity('BLOOD_GLUCOSE').tint,
        AppColors.fluctuatingTint,
      );
      expect(
        reportPanelIdentity('BLOOD_GLUCOSE').color,
        AppColors.fluctuatingText,
      );
    });

    test('GLUCOSE alias, case and spaces are accepted', () {
      expect(
        reportPanelIdentity('glucose'),
        reportPanelIdentity('BLOOD_GLUCOSE'),
      );
      expect(reportPanelIdentity(' cbc '), reportPanelIdentity('CBC'));
    });

    test('mixed, empty and unknown share the neutral layers identity', () {
      const neutral = ReportPanelIdentity(
        icon: Icons.layers_outlined,
        tint: AppColors.neutralTint,
        color: AppColors.textSecondary,
      );
      expect(reportPanelIdentity('MIXED'), neutral);
      expect(reportPanelIdentity(''), neutral);
      expect(reportPanelIdentity('THYROID'), neutral);
    });

    test('every known panel has its own icon', () {
      final icons = {
        for (final panel in [
          'CBC',
          'LFT',
          'KFT',
          'LIPID_PROFILE',
          'BLOOD_GLUCOSE',
          'MIXED',
        ])
          reportPanelIdentity(panel).icon,
      };
      expect(icons, hasLength(6));
    });
  });

  group('reportSummaryPanels / reportListPanels', () {
    test('detected panels win, without MIXED, blanks or duplicates', () {
      expect(
        reportSummaryPanels(
          _report('a', type: 'MIXED', detected: ['lft', 'MIXED', ' ', 'LFT']),
        ),
        ['LFT'],
      );
    });

    test('falls back to the report type', () {
      expect(reportSummaryPanels(_report('a', type: 'kft')), ['KFT']);
      expect(reportSummaryPanels(_report('a', type: 'MIXED')), ['MIXED']);
      expect(reportSummaryPanels(_report('a', type: '')), isEmpty);
    });

    test('list panels are distinct, in order of first appearance', () {
      expect(
        reportListPanels([
          _report('a', type: 'LIPID_PROFILE'),
          _report('b', type: 'MIXED', detected: ['LFT', 'KFT']),
          _report('c', type: 'LFT'),
        ]),
        ['LIPID_PROFILE', 'LFT', 'KFT'],
      );
    });

    test('reportMatchesPanel: null matches all, else any covered panel', () {
      final mixed = _report('b', type: 'MIXED', detected: ['LFT', 'KFT']);
      expect(reportMatchesPanel(mixed, null), isTrue);
      expect(reportMatchesPanel(mixed, 'KFT'), isTrue);
      expect(reportMatchesPanel(mixed, 'CBC'), isFalse);
    });
  });

  group('groupReportsByMonth', () {
    test('newest month first; same date keeps backend order', () {
      final groups = groupReportsByMonth([
        _report('sep', date: '2026-09-20'),
        _report('nov-a', date: '2026-11-02'),
        _report('oct', date: '2026-10-14'),
        _report('nov-b', date: '2026-11-20'),
        _report('nov-c', date: '2026-11-02'),
      ]);

      expect(groups.map((g) => g.month), [
        DateTime(2026, 11),
        DateTime(2026, 10),
        DateTime(2026, 9),
      ]);
      expect(groups.first.reports.map((r) => r.reportId), [
        'nov-b',
        'nov-a',
        'nov-c',
      ]);
    });

    test('an already sorted list is unchanged', () {
      final reports = [
        _report('1', date: '2026-11-20'),
        _report('2', date: '2026-11-02'),
        _report('3', date: '2026-10-14'),
      ];
      final flattened = [
        for (final group in groupReportsByMonth(reports)) ...group.reports,
      ];
      expect(flattened, reports);
    });

    test('falls back to uploadedAt, undated reports come last', () {
      final groups = groupReportsByMonth([
        _report('undated', date: '', uploadedAt: ''),
        _report('uploaded', date: 'n/a', uploadedAt: '2026-08-05T09:00:00Z'),
      ]);
      expect(groups, hasLength(2));
      expect(groups.first.month, DateTime(2026, 8));
      expect(groups.first.reports.single.reportId, 'uploaded');
      expect(groups.last.month, isNull);
      expect(groups.last.reports.single.reportId, 'undated');
    });
  });

  group('reportListPanelLabels', () {
    test('several panels are listed', () {
      expect(
        reportListPanelLabels(
          _report('a', name: 'Annual', detected: ['LFT', 'KFT']),
          en,
        ),
        ['Liver Function', 'Kidney Function'],
      );
    });

    test('hidden when the name already says the single panel', () {
      expect(
        reportListPanelLabels(_report('a', name: 'CBC report'), en),
        isNull,
      );
      expect(
        reportListPanelLabels(
          _report('a', name: 'My lipid profile', type: 'LIPID_PROFILE'),
          en,
        ),
        isNull,
      );
      expect(reportListPanelLabels(_report('a'), en), isNull);
    });

    test('shown when the name does not say it', () {
      expect(
        reportListPanelLabels(
          _report('a', name: 'Lipid panel', type: 'LIPID_PROFILE'),
          en,
        ),
        ['Lipid Profile'],
      );
    });

    test('no detected panels: falls back to the localized report type', () {
      for (final name in ['cbc4', 'cbc3', 'CBC4 follow-up', 'Blood work']) {
        expect(reportListPanelLabels(_report('a', name: name), en), [
          'Complete Blood Count',
        ], reason: name);
      }
      expect(reportListPanelLabels(_report('a', name: 'cbc4'), ar), [
        ar.completeBloodCount,
      ]);
      expect(
        reportListPanelLabels(_report('a', name: 'kft2', type: 'KFT'), en),
        ['Kidney Function'],
      );
    });

    test('the code counts only as a whole word', () {
      for (final name in [
        'CBC report',
        'cbc',
        'cbc-3',
        'My CBC (March)',
        'تحليل CBC',
        'Complete blood count 2026',
      ]) {
        expect(
          reportListPanelLabels(_report('a', name: name), en),
          isNull,
          reason: name,
        );
      }
      expect(
        reportListPanelLabels(
          _report('a', name: 'lipid_profile_2', type: 'LIPID_PROFILE'),
          en,
        ),
        isNull,
      );
      expect(
        reportListPanelLabels(
          _report('a', name: 'LIPID_PROFILE june', type: 'LIPID_PROFILE'),
          en,
        ),
        isNull,
      );
    });

    test('hidden for unsupported reports', () {
      expect(
        reportListPanelLabels(
          _report('a', name: 'x', status: 'unsupported', detected: ['LFT']),
          en,
        ),
        isNull,
      );
    });
  });

  test('reportDisplayName falls back to the panel labels', () {
    expect(reportDisplayName(_report('a', name: ' Mine '), en), 'Mine');
    expect(
      reportDisplayName(_report('a', detected: ['LFT', 'KFT']), en),
      'Liver Function · Kidney Function',
    );
  });

  group('formatting', () {
    test('formatReportMonth is localized', () {
      expect(formatReportMonth(DateTime(2026, 11), 'en'), 'November 2026');
      expect(
        formatReportMonth(DateTime(2026, 11), ar.localeName),
        contains('نوفمبر'),
      );
    });

    test('formatReportFileSize', () {
      expect(formatReportFileSize(10), (value: '1', unit: 'KB'));
      expect(formatReportFileSize(250 * 1024), (value: '250', unit: 'KB'));
      expect(formatReportFileSize(1258291), (value: '1.2', unit: 'MB'));
      expect(formatReportFileSize(3 * 1024 * 1024), (value: '3', unit: 'MB'));
    });
  });
}
