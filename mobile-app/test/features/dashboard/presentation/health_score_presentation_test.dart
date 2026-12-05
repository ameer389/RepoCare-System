import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/presentation/widgets/health_score_presentation.dart';
import 'package:mobile/l10n/app_localizations.dart';

ScoreBasisItemModel _missing(String component, String? reason) =>
    ScoreBasisItemModel(
      component: component,
      status: 'UNAVAILABLE',
      reason: reason,
    );

ScoreBasisItemModel _used(String component) =>
    ScoreBasisItemModel(component: component, status: 'USED', points: 80);

void main() {
  final en = lookupAppLocalizations(const Locale('en'));
  final ar = lookupAppLocalizations(const Locale('ar'));

  group('scoreIncompleteInfo', () {
    test('lists null-point components in ring order', () {
      final info = scoreIncompleteInfo([
        _missing('glucose', 'NO_RECENT_RESULT'),
        _used('LIPIDS'),
        _missing('BMI', 'MISSING_PROFILE_DATA'),
      ]);
      expect(info.missing, ['BMI', 'GLUCOSE']);
      // A report helps more than the profile when both would.
      expect(info.action, ScoreMissingAction.uploadReport);
    });

    test('a component absent from the basis counts as missing', () {
      final info = scoreIncompleteInfo(const []);
      expect(info.missing, ['BMI', 'LIPIDS', 'GLUCOSE']);
      expect(info.action, ScoreMissingAction.uploadReport);
    });

    test('only BMI missing → complete the profile', () {
      for (final reason in [null, 'MISSING_PROFILE_DATA']) {
        final info = scoreIncompleteInfo([
          _missing('BMI', reason),
          _used('LIPIDS'),
          _used('GLUCOSE'),
        ]);
        expect(info.missing, ['BMI']);
        expect(info.action, ScoreMissingAction.completeProfile);
      }
    });

    test('a lab factor that needs profile data → complete the profile', () {
      final info = scoreIncompleteInfo([
        _used('BMI'),
        _missing('LIPIDS', 'MISSING_PROFILE_DATA'),
        _used('GLUCOSE'),
      ]);
      expect(info.action, ScoreMissingAction.completeProfile);
    });

    test('nothing to provide (age, BMI range) → no action', () {
      final info = scoreIncompleteInfo([
        _missing('BMI', 'BMI_NOT_SCORED'),
        _missing('LIPIDS', 'AGE_NOT_ELIGIBLE'),
        _missing('GLUCOSE', 'AGE_NOT_ELIGIBLE'),
      ]);
      expect(info.missing, ['BMI', 'LIPIDS', 'GLUCOSE']);
      expect(info.action, isNull);
    });

    test('every factor scored → nothing missing', () {
      final info = scoreIncompleteInfo([
        _used('BMI'),
        _used('LIPIDS'),
        _used('GLUCOSE'),
      ]);
      expect(info.missing, isEmpty);
      expect(info.action, isNull);
    });
  });

  group('scoreMissingText', () {
    test('localized names joined with the locale separator', () {
      expect(scoreMissingText(ar, ['GLUCOSE']), 'ينقصها: سكر الدم');
      expect(
        scoreMissingText(ar, ['LIPIDS', 'GLUCOSE']),
        'ينقصها: دهون الدم، سكر الدم',
      );
      expect(
        scoreMissingText(en, ['BMI', 'GLUCOSE']),
        'Missing: BMI, Blood Glucose',
      );
      expect(scoreMissingText(en, const []), isNull);
    });
  });

  test('factor status chip wording', () {
    expect(en.heartScoreUsed, 'Included');
    expect(ar.heartScoreUsed, 'محتسب');
    expect(en.heartScoreComponentUnavailable, 'Unavailable');
    expect(ar.heartScoreComponentUnavailable, 'غير متاح');
  });
}
