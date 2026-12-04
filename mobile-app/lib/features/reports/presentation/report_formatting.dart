import 'package:intl/intl.dart' as intl;

import '../../../core/widgets/bidi_text.dart';
import '../../../l10n/app_localizations.dart';
import '../data/models/biomarker_response.dart';

// Presentation-only formatting shared by the report screens and the
// dashboard. Nothing here interprets a value medically: it only turns backend
// values (numbers, comparators, reference bounds, panel codes, dates) into
// display strings. Bidi isolation is applied by the widgets, except where a
// helper says it returns an isolated string.

/// Separator between the two bounds of a reference range.
const String reportRangeSeparator = ' – ';

/// A number without trailing zeros, at most two decimals
/// (`12.50` → `12.5`, `7.0` → `7`).
String formatReportNumber(double value) {
  if (value == value.roundToDouble()) {
    return value.toStringAsFixed(0);
  }

  return value
      .toStringAsFixed(2)
      .replaceFirst(RegExp(r'0+$'), '')
      .replaceFirst(RegExp(r'\.$'), '');
}

/// [formatReportNumber] for a backend number sent as a string. Non-numeric
/// strings are returned trimmed and otherwise unchanged.
String formatRawReportNumber(String raw) {
  final parsed = double.tryParse(raw.trim());
  if (parsed == null || !parsed.isFinite) return raw.trim();
  return formatReportNumber(parsed);
}

/// Display symbol of a backend comparator (`LT` → `<`, `LTE` → `≤`,
/// `GT` → `>`, `GTE` → `≥`); null for `EQ`, null or unknown values.
String? reportComparatorSymbol(String? comparator) {
  return switch (comparator?.trim().toUpperCase()) {
    'LT' => '<',
    'LTE' => '≤',
    'GT' => '>',
    'GTE' => '≥',
    _ => null,
  };
}

/// A formatted number with its comparator: always symbol, one space, number
/// (`> 5`, `< 5`, `≥ 5`, `≤ 5`), or just the number when there is none.
/// Render it LTR-isolated (e.g. with [BidiValueUnit] or [bidiLtrIsolate]).
String reportComparatorValue(String formattedNumber, String? comparator) {
  final symbol = reportComparatorSymbol(comparator);
  return symbol == null ? formattedNumber : '$symbol $formattedNumber';
}

/// The biomarker value with its comparator, or `l10n.notAvailable`.
String biomarkerValueText(BiomarkerResponse biomarker, AppLocalizations l10n) {
  final value = biomarker.value;
  if (value == null) {
    return l10n.notAvailable;
  }
  return reportComparatorValue(
    formatReportNumber(value),
    biomarker.valueComparator,
  );
}

/// [biomarkerValueText] followed by the unit (`14.2 g/dL`), unless the value
/// is not available.
String biomarkerValueTextWithUnit(
  BiomarkerResponse biomarker,
  AppLocalizations l10n,
) {
  final value = biomarkerValueText(biomarker, l10n);
  final unit = biomarker.unit?.trim();

  if (unit == null || unit.isEmpty || biomarker.value == null) {
    return value;
  }

  return '$value $unit';
}

/// The reference range as backend bounds (`13 – 17`, `< 5`, `≥ 60`), or null
/// when the backend rule has no usable bound to print.
String? biomarkerReferenceRange(BiomarkerResponse biomarker) {
  final min = biomarker.referenceMin;
  final max = biomarker.referenceMax;

  return switch (biomarker.referenceRule.toUpperCase()) {
    'RANGE' when min != null && max != null =>
      '${formatReportNumber(min)}$reportRangeSeparator'
          '${formatReportNumber(max)}',
    'LT' when max != null => reportComparatorValue(
      formatReportNumber(max),
      'LT',
    ),
    'LTE' when max != null => reportComparatorValue(
      formatReportNumber(max),
      'LTE',
    ),
    'GT' when min != null => reportComparatorValue(
      formatReportNumber(min),
      'GT',
    ),
    'GTE' when min != null => reportComparatorValue(
      formatReportNumber(min),
      'GTE',
    ),
    _ => null,
  };
}

/// [biomarkerReferenceRange] followed by the unit (`2.9 – 4.2 %`), or null.
String? biomarkerReferenceRangeWithUnit(BiomarkerResponse biomarker) {
  final reference = biomarkerReferenceRange(biomarker);
  if (reference == null) return null;
  final unit = biomarker.unit?.trim();
  if (unit == null || unit.isEmpty) return reference;
  return '$reference $unit';
}

/// The reference range, or `l10n.referenceNotAvailable`.
String biomarkerReferenceText(
  BiomarkerResponse biomarker,
  AppLocalizations l10n,
) {
  return biomarkerReferenceRange(biomarker) ?? l10n.referenceNotAvailable;
}

/// The reference range with its unit, or `l10n.referenceNotAvailable`.
String biomarkerReferenceTextWithUnit(
  BiomarkerResponse biomarker,
  AppLocalizations l10n,
) {
  return biomarkerReferenceRangeWithUnit(biomarker) ??
      l10n.referenceNotAvailable;
}

/// Display form of a reference text: a numeric range is LTR-isolated so it
/// never reorders inside Arabic (`2.9 – 4.2 %`, never `% 4.2 - 2.9`); the
/// localized "not available" text is returned as is.
String isolatedReferenceTextWithUnit(
  BiomarkerResponse biomarker,
  AppLocalizations l10n,
) {
  final reference = biomarkerReferenceRangeWithUnit(biomarker);
  return reference == null
      ? l10n.referenceNotAvailable
      : bidiLtrIsolate(reference);
}

/// Localized panel name for a backend panel / report type; unknown values
/// are shown as returned (trimmed).
String reportPanelLabel(String panelType, AppLocalizations l10n) {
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

/// Localized label of a backend biomarker flag; unknown flags are shown as
/// returned.
String reportFlagLabel(String flag, AppLocalizations l10n) {
  return switch (flag.toUpperCase()) {
    'NORMAL' => l10n.normal,
    'HIGH' => l10n.high,
    'LOW' => l10n.low,
    _ => flag,
  };
}

/// Localized label of a backend report status; unknown statuses are shown as
/// returned.
String reportStatusLabel(String status, AppLocalizations l10n) {
  return switch (status.toUpperCase()) {
    'COMPLETED' => l10n.completed,
    'PROCESSING' => l10n.processing,
    'FAILED' => l10n.failed,
    'UNSUPPORTED' => l10n.unsupported,
    _ => status,
  };
}

/// A report date in the locale's medium format (`Sep 16, 2026`); unparsable
/// values are returned trimmed.
String formatReportDate(String value, String localeName) {
  final parsed = DateTime.tryParse(value);
  if (parsed == null) {
    return value.trim();
  }

  return formatReportDay(parsed, localeName);
}

/// A date in the locale's medium format (`Sep 16, 2026`), as
/// [formatReportDate] prints it.
String formatReportDay(DateTime date, String localeName) {
  return intl.DateFormat.yMMMd(localeName).format(date);
}

/// A month heading of the reports list in the locale's format
/// (`November 2026`, `نوفمبر 2026`).
String formatReportMonth(DateTime month, String localeName) {
  return intl.DateFormat.yMMMM(localeName).format(month);
}

/// A picked file's size as a number and a unit (`245`, `KB`; `1.2`, `MB`),
/// to render as one LTR run with [BidiValueUnit]. Sizes under 1 KB are
/// shown as 1 KB.
({String value, String unit}) formatReportFileSize(int bytes) {
  const kb = 1024;
  const mb = kb * 1024;
  if (bytes >= mb) {
    final value = (bytes / mb * 10).round() / 10;
    return (value: formatReportNumber(value), unit: 'MB');
  }
  final value = (bytes / kb).ceil().clamp(1, kb);
  return (value: '$value', unit: 'KB');
}
