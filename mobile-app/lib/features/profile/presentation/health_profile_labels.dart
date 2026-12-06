import 'package:flutter/material.dart';

import '../../../core/widgets/app_status_chip.dart';
import '../../../core/widgets/bidi_text.dart';
import '../../../l10n/app_localizations.dart';

/// Display labels and icons for the health profile lists.
///
/// Conditions and goals are stored as stable English values (exactly the
/// strings registration sends, e.g. `Heart Disease`, `Control Blood Sugar`).
/// These helpers only translate them for display; what is stored never
/// changes. Values the user typed themselves (or any unknown value) are shown
/// exactly as typed, bidi-isolated so a Latin value keeps its own order in
/// Arabic text.
abstract final class HealthProfileOptions {
  /// Known chronic conditions, as stored.
  static const conditions = <String>[
    'Diabetes',
    'Hypertension',
    'Heart Disease',
    'Kidney Disease',
    'Thyroid Disorder',
  ];

  /// Known health goals, as stored.
  static const goals = <String>[
    'Control Blood Sugar',
    'Improve Heart Health',
    'Monitor Vital Signs',
    'Understand Medical Reports',
  ];

  /// Registration's action chip that adds a custom condition (never stored).
  static const conditionOther = 'Other';

  /// Registration's action chip that adds a custom goal (never stored).
  static const goalOther = '+ Other';
}

/// The four health profile lists, each with its own colour family.
enum HealthProfileList { conditions, goals, allergies, medications }

/// What to show for one stored value.
@immutable
class HealthProfileLabel {
  const HealthProfileLabel({
    required this.value,
    required this.label,
    required this.icon,
    required this.isKnown,
  });

  /// The stored value (never changed).
  final String value;

  /// Localized label for a known value; the value as typed (isolated)
  /// otherwise.
  final String label;
  final IconData icon;

  /// Whether [value] is one of the known options.
  final bool isKnown;
}

/// Localized labels of the known conditions, keyed by stored value, plus
/// registration's "Other" action chip.
Map<String, String> conditionOptionLabels(AppLocalizations l10n) {
  return {
    'Diabetes': l10n.conditionDiabetes,
    'Hypertension': l10n.conditionHypertension,
    'Heart Disease': l10n.conditionHeartDisease,
    'Kidney Disease': l10n.conditionKidneyDisease,
    'Thyroid Disorder': l10n.conditionThyroidDisorder,
    HealthProfileOptions.conditionOther: l10n.conditionOther,
  };
}

/// Localized labels of the known goals, keyed by stored value, plus
/// registration's "+ Other" action chip.
Map<String, String> goalOptionLabels(AppLocalizations l10n) {
  return {
    'Control Blood Sugar': l10n.goalControlBloodSugar,
    'Improve Heart Health': l10n.goalImproveHeartHealth,
    'Monitor Vital Signs': l10n.goalMonitorVitalSigns,
    'Understand Medical Reports': l10n.goalUnderstandMedicalReports,
    HealthProfileOptions.goalOther: l10n.goalAddOther,
  };
}

/// Icon of a registration option (known condition or goal, or an "Other"
/// action chip); [Icons.circle_outlined] for a custom value.
IconData healthOptionIcon(String option) {
  return switch (option) {
    'Diabetes' => Icons.water_drop_outlined,
    'Hypertension' => Icons.monitor_heart_outlined,
    'Heart Disease' => Icons.favorite_border_rounded,
    'Kidney Disease' => Icons.water_outlined,
    'Thyroid Disorder' => Icons.show_chart_rounded,
    'Other' => Icons.add_rounded,
    'Control Blood Sugar' => Icons.water_drop_outlined,
    'Improve Heart Health' => Icons.favorite_border_rounded,
    'Monitor Vital Signs' => Icons.monitor_heart_outlined,
    'Understand Medical Reports' => Icons.description_outlined,
    '+ Other' => Icons.add_rounded,
    _ => Icons.circle_outlined,
  };
}

/// The known option matching [value] (trimmed, case-insensitive), or null.
String? knownHealthOption(HealthProfileList list, String value) {
  final options = switch (list) {
    HealthProfileList.conditions => HealthProfileOptions.conditions,
    HealthProfileList.goals => HealthProfileOptions.goals,
    _ => const <String>[],
  };
  final normalized = value.trim().toLowerCase();
  for (final option in options) {
    if (option.toLowerCase() == normalized) return option;
  }
  return null;
}

/// Label and icon to show for a stored [value] of [list].
HealthProfileLabel healthProfileLabel(
  HealthProfileList list,
  String value,
  AppLocalizations l10n,
) {
  final known = knownHealthOption(list, value);
  if (known != null) {
    final labels = list == HealthProfileList.conditions
        ? conditionOptionLabels(l10n)
        : goalOptionLabels(l10n);
    return HealthProfileLabel(
      value: value,
      label: labels[known]!,
      icon: healthOptionIcon(known),
      isKnown: true,
    );
  }

  return HealthProfileLabel(
    value: value,
    label: bidiIsolate(value.trim()),
    icon: _customIcon(list),
    isKnown: false,
  );
}

/// Known options of [list] that [selected] does not contain yet (compared
/// trimmed and case-insensitive), in their stored form. Empty for allergies
/// and medications, which have no known options.
List<String> unselectedHealthOptions(
  HealthProfileList list,
  List<String> selected,
) {
  final options = switch (list) {
    HealthProfileList.conditions => HealthProfileOptions.conditions,
    HealthProfileList.goals => HealthProfileOptions.goals,
    _ => const <String>[],
  };
  final taken = selected.map((value) => value.trim().toLowerCase()).toSet();
  return options
      .where((option) => !taken.contains(option.toLowerCase()))
      .toList(growable: false);
}

/// Colour family of [list]'s chips: conditions amber, goals brand, allergies
/// red, medications green.
AppStatusTone healthProfileTone(HealthProfileList list) {
  return switch (list) {
    HealthProfileList.conditions => AppStatusTone.low,
    HealthProfileList.goals => AppStatusTone.info,
    HealthProfileList.allergies => AppStatusTone.high,
    HealthProfileList.medications => AppStatusTone.normal,
  };
}

IconData _customIcon(HealthProfileList list) {
  return switch (list) {
    HealthProfileList.conditions => Icons.medical_information_outlined,
    HealthProfileList.goals => Icons.flag_outlined,
    HealthProfileList.allergies => Icons.warning_amber_rounded,
    HealthProfileList.medications => Icons.medication_outlined,
  };
}
