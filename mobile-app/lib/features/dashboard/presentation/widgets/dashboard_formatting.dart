import 'package:intl/intl.dart' as intl;

import '../../../../l10n/app_localizations.dart';
import '../../../reports/presentation/report_formatting.dart';

// Presentation-only formatting for the dashboard. Nothing here interprets a
// value medically: it only turns backend values into display strings. Value,
// panel and date formatting are shared with the report screens through
// `report_formatting.dart`, so both always render the same way.

/// A backend number without trailing zeros (`12.50` → `12.5`, `7.0` → `7`).
/// Non-numeric strings are returned unchanged.
String dashboardNumber(String raw) => formatRawReportNumber(raw);

/// A biomarker value with its backend comparator, rendered exactly like the
/// report screens do (`GT` → `> 5`, `LTE` → `≤ 5`, …).
String dashboardBiomarkerValue(String value, String? comparator) {
  final formatted = formatRawReportNumber(value);
  if (formatted.isEmpty) return '—';
  return reportComparatorValue(formatted, comparator);
}

/// Localized panel name for a backend panel / report type (same labels as the
/// report screens); unknown values are shown as returned.
String dashboardPanelLabel(String panelType, AppLocalizations l10n) =>
    reportPanelLabel(panelType, l10n);

/// A report date in the existing report-screen format (`Nov 20, 2026`);
/// unparsable values are returned unchanged.
String dashboardReportDate(String value, String localeName) =>
    formatReportDate(value, localeName);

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
