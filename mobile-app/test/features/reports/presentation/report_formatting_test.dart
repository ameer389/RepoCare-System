import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_formatting.dart';
import 'package:mobile/features/reports/data/models/biomarker_response.dart';
import 'package:mobile/features/reports/presentation/report_formatting.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

import '../../../core/widgets/widget_test_harness.dart';

BiomarkerResponse _biomarker({
  double? value = 3.8,
  String? comparator,
  String? unit = '%',
  double? min = 2.9,
  double? max = 4.2,
  String rule = 'RANGE',
}) {
  return BiomarkerResponse(
    code: 'HBA1C',
    displayName: 'HbA1c',
    panelType: 'BLOOD_GLUCOSE',
    referenceRule: rule,
    order: 1,
    value: value,
    valueComparator: comparator,
    unit: unit,
    referenceMin: min,
    referenceMax: max,
  );
}

void main() {
  final AppLocalizations en = AppLocalizationsEn();
  final AppLocalizations ar = AppLocalizationsAr();

  group('numbers', () {
    test('formatReportNumber drops trailing zeros, max two decimals', () {
      expect(formatReportNumber(7), '7');
      expect(formatReportNumber(12.5), '12.5');
      expect(formatReportNumber(12.50), '12.5');
      expect(formatReportNumber(3.14159), '3.14');
      expect(formatReportNumber(0.1), '0.1');
    });

    test('formatRawReportNumber parses backend strings', () {
      expect(formatRawReportNumber('12.50'), '12.5');
      expect(formatRawReportNumber(' 7.0 '), '7');
      expect(formatRawReportNumber('n/a '), 'n/a');
      expect(formatRawReportNumber('NaN'), 'NaN');
    });
  });

  group('comparators', () {
    test('all comparators render as symbol, space, number', () {
      expect(reportComparatorValue('5', 'LT'), '< 5');
      expect(reportComparatorValue('5', 'LTE'), '≤ 5');
      expect(reportComparatorValue('5', 'GT'), '> 5');
      expect(reportComparatorValue('5', 'GTE'), '≥ 5');
      expect(reportComparatorValue('5', 'gte'), '≥ 5');
      expect(reportComparatorValue('5', 'EQ'), '5');
      expect(reportComparatorValue('5', null), '5');
      expect(reportComparatorValue('5', 'WHATEVER'), '5');
    });

    test('biomarker value honours the comparator and missing values', () {
      expect(
        biomarkerValueText(_biomarker(value: 60, comparator: 'GT'), en),
        '> 60',
      );
      expect(
        biomarkerValueText(_biomarker(value: 5, comparator: 'LTE'), en),
        '≤ 5',
      );
      expect(biomarkerValueText(_biomarker(value: null), en), 'Not available');
      expect(biomarkerValueTextWithUnit(_biomarker(), en), '3.8 %');
      expect(
        biomarkerValueTextWithUnit(_biomarker(value: null), en),
        'Not available',
      );
      expect(biomarkerValueTextWithUnit(_biomarker(unit: null), en), '3.8');
    });
  });

  group('reference ranges', () {
    test('every backend rule renders consistently', () {
      expect(biomarkerReferenceRange(_biomarker()), '2.9 – 4.2');
      expect(
        biomarkerReferenceRange(_biomarker(rule: 'LT', min: null, max: 5)),
        '< 5',
      );
      expect(
        biomarkerReferenceRange(_biomarker(rule: 'LTE', min: null, max: 5)),
        '≤ 5',
      );
      expect(
        biomarkerReferenceRange(_biomarker(rule: 'GT', min: 60, max: null)),
        '> 60',
      );
      expect(
        biomarkerReferenceRange(_biomarker(rule: 'GTE', min: 60, max: null)),
        '≥ 60',
      );
      expect(biomarkerReferenceRange(_biomarker(rule: 'NONE')), isNull);
      expect(biomarkerReferenceRange(_biomarker(min: null)), isNull);
    });

    test('unit is appended; not-available text is localized', () {
      expect(biomarkerReferenceRangeWithUnit(_biomarker()), '2.9 – 4.2 %');
      expect(
        biomarkerReferenceTextWithUnit(_biomarker(rule: 'NONE'), en),
        'Reference not available',
      );
      expect(
        biomarkerReferenceText(_biomarker(rule: 'NONE'), ar),
        ar.referenceNotAvailable,
      );
    });

    test('isolated reference is one LTR run', () {
      expect(
        isolatedReferenceTextWithUnit(_biomarker(), ar),
        '$kLeftToRightIsolate'
        '2.9 – 4.2 %'
        '$kPopDirectionalIsolate',
      );
      expect(
        isolatedReferenceTextWithUnit(_biomarker(rule: 'NONE'), ar),
        ar.referenceNotAvailable,
      );
    });

    for (final direction in bothDirections) {
      testWidgets(
        'range reads "2.9 – 4.2 %" left to right (${direction.name})',
        (tester) async {
          final l10n = direction == TextDirection.rtl ? ar : en;
          final text =
              '${l10n.reference}: '
              '${isolatedReferenceTextWithUnit(_biomarker(), l10n)}';
          await pumpComponent(
            tester,
            Text(text, key: const ValueKey('reference')),
            direction: direction,
          );
          final finder = find.byKey(const ValueKey('reference'));
          final start = text.indexOf('2.9');
          final percent = text.indexOf('%');
          final (twoLeft, _) = textRangeX(tester, finder, start, start + 1);
          final (fourLeft, _) = textRangeX(
            tester,
            finder,
            start + 6,
            start + 7,
          );
          final (percentLeft, _) = textRangeX(
            tester,
            finder,
            percent,
            percent + 1,
          );
          expect(twoLeft, lessThan(fourLeft));
          expect(fourLeft, lessThan(percentLeft));
        },
      );
    }
  });

  group('labels and dates', () {
    test('panel, flag and status labels', () {
      expect(reportPanelLabel('lipid_profile', en), en.lipidProfile);
      expect(reportPanelLabel(' THYROID ', en), 'THYROID');
      expect(reportFlagLabel('high', en), 'High');
      expect(reportFlagLabel('CRITICAL_HIGH', en), 'CRITICAL_HIGH');
      expect(reportStatusLabel('completed', ar), ar.completed);
      expect(reportStatusLabel('ARCHIVED', en), 'ARCHIVED');
    });

    test('dates use the locale medium format', () {
      expect(formatReportDate('2026-09-16', 'en'), 'Sep 16, 2026');
      expect(formatReportDate(' not a date ', 'en'), 'not a date');
    });
  });

  group('dashboard formatting delegates to the report formatting', () {
    test('same output for the shared helpers', () {
      expect(dashboardNumber('12.50'), formatRawReportNumber('12.50'));
      expect(dashboardBiomarkerValue('5', 'GT'), '> 5');
      expect(dashboardBiomarkerValue('5.0', 'LT'), '< 5');
      expect(dashboardBiomarkerValue('', 'LT'), '—');
      expect(dashboardPanelLabel('CBC', en), reportPanelLabel('CBC', en));
      expect(
        dashboardReportDate('2026-11-20', 'en'),
        formatReportDate('2026-11-20', 'en'),
      );
    });
  });
}
