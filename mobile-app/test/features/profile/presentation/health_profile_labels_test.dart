import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/profile/presentation/health_profile_labels.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  late AppLocalizations en;
  late AppLocalizations ar;

  setUpAll(() async {
    en = await AppLocalizations.delegate.load(const Locale('en'));
    ar = await AppLocalizations.delegate.load(const Locale('ar'));
  });

  test('known conditions and goals get localized labels and icons', () {
    final heart = healthProfileLabel(
      HealthProfileList.conditions,
      'Heart Disease',
      ar,
    );
    expect(heart.isKnown, isTrue);
    expect(heart.label, ar.conditionHeartDisease);
    expect(heart.icon, Icons.favorite_border_rounded);
    expect(heart.value, 'Heart Disease');

    final goal = healthProfileLabel(
      HealthProfileList.goals,
      'Understand Medical Reports',
      en,
    );
    expect(goal.label, en.goalUnderstandMedicalReports);
    expect(goal.icon, Icons.description_outlined);
  });

  test('matching is trimmed and case-insensitive; the value is kept', () {
    final label = healthProfileLabel(
      HealthProfileList.conditions,
      ' kidney disease ',
      ar,
    );
    expect(label.isKnown, isTrue);
    expect(label.label, ar.conditionKidneyDisease);
    expect(label.value, ' kidney disease ');
  });

  test('custom values are shown as typed, isolated', () {
    for (final entry in {
      HealthProfileList.conditions: 'blood',
      HealthProfileList.goals: 'Sleep 8h',
      HealthProfileList.allergies: 'pollen',
      HealthProfileList.medications: 'vitamin D',
    }.entries) {
      final label = healthProfileLabel(entry.key, entry.value, ar);
      expect(label.isKnown, isFalse);
      expect(label.label, bidiIsolate(entry.value));
    }
    // A goal name is not a condition.
    expect(
      healthProfileLabel(
        HealthProfileList.conditions,
        'Control Blood Sugar',
        en,
      ).isKnown,
      isFalse,
    );
  });

  test('registration labels and icons are unchanged', () {
    final conditions = conditionOptionLabels(en);
    expect(conditions.keys, [
      ...HealthProfileOptions.conditions,
      HealthProfileOptions.conditionOther,
    ]);
    expect(conditions['Other'], en.conditionOther);
    final goals = goalOptionLabels(en);
    expect(goals.keys, [
      ...HealthProfileOptions.goals,
      HealthProfileOptions.goalOther,
    ]);
    expect(goals['+ Other'], en.goalAddOther);

    expect(healthOptionIcon('Diabetes'), Icons.water_drop_outlined);
    expect(healthOptionIcon('Hypertension'), Icons.monitor_heart_outlined);
    expect(healthOptionIcon('Thyroid Disorder'), Icons.show_chart_rounded);
    expect(healthOptionIcon('Other'), Icons.add_rounded);
    expect(healthOptionIcon('+ Other'), Icons.add_rounded);
    expect(healthOptionIcon('Asthma'), Icons.circle_outlined);
  });

  test('unselected options skip what is already saved', () {
    expect(
      unselectedHealthOptions(HealthProfileList.conditions, const [
        'diabetes',
        'Asthma',
      ]),
      ['Hypertension', 'Heart Disease', 'Kidney Disease', 'Thyroid Disorder'],
    );
    expect(
      unselectedHealthOptions(HealthProfileList.goals, const []),
      HealthProfileOptions.goals,
    );
    expect(
      unselectedHealthOptions(HealthProfileList.allergies, const []),
      isEmpty,
    );
  });

  test('each list has its own tone', () {
    expect(healthProfileTone(HealthProfileList.conditions), AppStatusTone.low);
    expect(healthProfileTone(HealthProfileList.goals), AppStatusTone.info);
    expect(healthProfileTone(HealthProfileList.allergies), AppStatusTone.high);
    expect(
      healthProfileTone(HealthProfileList.medications),
      AppStatusTone.normal,
    );
  });
}
