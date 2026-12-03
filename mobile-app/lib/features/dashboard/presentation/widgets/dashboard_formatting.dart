import 'package:intl/intl.dart' as intl;

import '../../../../l10n/app_localizations.dart';

// Presentation-only formatting for the dashboard. Nothing here interprets a
// value medically: it only turns backend values into display strings.

/// A backend number without trailing zeros (`12.50` → `12.5`, `7.0` → `7`).
/// Non-numeric strings are returned unchanged.
String dashboardNumber(String raw) {
  final parsed = double.tryParse(raw.trim());
  if (parsed == null || !parsed.isFinite) return raw.trim();
  if (parsed == parsed.roundToDouble()) return parsed.toStringAsFixed(0);
  return parsed
      .toStringAsFixed(2)
      .replaceFirst(RegExp(r'0+$'), '')
      .replaceFirst(RegExp(r'\.$'), '');
}

/// A biomarker value with its backend comparator, rendered exactly like the
/// report screens do (`LT` → `<5`, `GT` → `> 5`, …).
String dashboardBiomarkerValue(String value, String? comparator) {
  final formatted = dashboardNumber(value);
  if (formatted.isEmpty) return '—';
  return switch (comparator?.trim().toUpperCase()) {
    'LT' => '<$formatted',
    'LTE' => '≤$formatted',
    'GT' => '> $formatted',
    'GTE' => '≥$formatted',
    _ => formatted,
  };
}

/// Localized panel name for a backend panel / report type (same labels as the
/// report screens); unknown values are shown as returned.
String dashboardPanelLabel(String panelType, AppLocalizations l10n) {
  return switch (panelType.trim().toUpperCase()) {
    'CBC' => l10n.completeBloodCount,
    'LFT' => l10n.liverFunction,
    'KFT' => l10n.kidneyFunction,
    'LIPID_PROFILE' => l10n.lipidProfile,
    'BLOOD_GLUCOSE' => l10n.bloodGlucose,
    'MIXED' => l10n.mixedReport,
    _ => panelType.trim(),
  };
}

/// A report date in the existing report-screen format (`Nov 20, 2026`);
/// unparsable values are returned unchanged.
String dashboardReportDate(String value, String localeName) {
  final parsed = DateTime.tryParse(value);
  if (parsed == null) return value.trim();
  return intl.DateFormat.yMMMd(localeName).format(parsed);
}

/// "5 minutes ago" / "3 hours ago" (existing relative-age strings), or the
/// short date once the instant is a day old or more.
String dashboardRelativeTime(
  DateTime instant,
  DateTime now,
  AppLocalizations l10n,
) {
  final minutes = now.difference(instant).inMinutes;
  if (minutes < 0) return l10n.medtronicAgeMinutes(0);
  if (minutes < 60) return l10n.medtronicAgeMinutes(minutes);
  if (minutes < 24 * 60) return l10n.medtronicAgeHours(minutes ~/ 60);
  return intl.DateFormat.MMMd(l10n.localeName).format(instant.toLocal());
}
