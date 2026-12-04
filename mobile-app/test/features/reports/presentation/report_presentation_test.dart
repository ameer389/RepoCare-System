import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/reports/presentation/report_presentation.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

void main() {
  final AppLocalizations en = AppLocalizationsEn();
  final AppLocalizations ar = AppLocalizationsAr();
  final hgb = bidiIsolate('Hemoglobin');

  group('biomarkerChatQuestion', () {
    test('English question by flag', () {
      expect(
        biomarkerChatQuestion(en, name: 'Hemoglobin', flag: 'HIGH'),
        'What does my high $hgb result mean?',
      );
      expect(
        biomarkerChatQuestion(en, name: 'Hemoglobin', flag: 'critical_high'),
        'What does my high $hgb result mean?',
      );
      expect(
        biomarkerChatQuestion(en, name: 'Hemoglobin', flag: 'LOW'),
        'What does my low $hgb result mean?',
      );
      expect(
        biomarkerChatQuestion(en, name: 'Hemoglobin', flag: 'CRITICAL_LOW'),
        'What does my low $hgb result mean?',
      );
      for (final flag in ['NORMAL', 'UNKNOWN', '', null]) {
        expect(
          biomarkerChatQuestion(en, name: 'Hemoglobin', flag: flag),
          'What does my $hgb result mean?',
        );
      }
    });

    test('Arabic question by flag, name isolated', () {
      expect(
        biomarkerChatQuestion(ar, name: 'Hemoglobin', flag: 'HIGH'),
        'ماذا تعني نتيجة $hgb المرتفعة في تقريري؟',
      );
      expect(
        biomarkerChatQuestion(ar, name: 'Hemoglobin', flag: 'LOW'),
        'ماذا تعني نتيجة $hgb المنخفضة في تقريري؟',
      );
      expect(
        biomarkerChatQuestion(ar, name: 'Hemoglobin', flag: 'NORMAL'),
        'ماذا تعني نتيجة $hgb في تقريري؟',
      );
    });
  });

  group('biomarkerChatIntent', () {
    test('insight available: REPORT_INSIGHT context on the report', () {
      final intent = biomarkerChatIntent(
        en,
        reportId: 'rep-1',
        code: 'HGB',
        displayName: 'Hemoglobin',
        flag: 'HIGH',
        insightAvailable: true,
      );
      expect(intent.question, 'What does my high $hgb result mean?');
      expect(intent.contextType, 'REPORT_INSIGHT');
      expect(intent.contextId, 'rep-1');
      expect(intent.reportId, 'rep-1');
      expect(intent.biomarkerCode, 'HGB');
      expect(intent.biomarkerName, 'Hemoglobin');
      expect(intent.insightText, isNull);
    });

    test(
      'no insight: MEDICAL_REPORT context; empty name falls back to code',
      () {
        final intent = biomarkerChatIntent(
          en,
          reportId: 'rep-1',
          code: 'HGB',
          displayName: ' ',
          flag: null,
          insightAvailable: false,
        );
        expect(
          intent.question,
          'What does my ${bidiIsolate('HGB')} result mean?',
        );
        expect(intent.contextType, 'MEDICAL_REPORT');
        expect(intent.contextId, 'rep-1');
        expect(intent.biomarkerName, 'HGB');
        expect(intent.insightText, isNull);
      },
    );
  });
}
