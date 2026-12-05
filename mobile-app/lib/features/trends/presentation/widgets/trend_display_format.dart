import 'package:intl/intl.dart' as intl;

import '../../../../core/widgets/bidi_text.dart';

/// Formats a backend number for display without changing the plotted value.
/// The double's shortest decimal representation determines useful precision.
String trendValue(double value, String locale) {
  if (!value.isFinite) return value.toString();
  if (value == 0) return intl.NumberFormat.decimalPattern(locale).format(0);

  final representation = value.toString();
  final magnitude = value.abs();
  if (magnitude < 0.000001 || magnitude >= 1000000000000000) {
    final mantissa = representation.split(RegExp('[eE]')).first;
    final digits = mantissa.replaceAll(RegExp(r'[^0-9]'), '').length;
    return (intl.NumberFormat.scientificPattern(locale)
          ..minimumFractionDigits = 0
          ..maximumFractionDigits = (digits - 1).clamp(0, 16))
        .format(value);
  }

  final decimals = representation.contains('.')
      ? representation.split('.').last.length
      : 0;
  return (intl.NumberFormat.decimalPattern(locale)
        ..minimumFractionDigits = 0
        ..maximumFractionDigits = decimals)
      .format(value);
}

/// A wearable daily average with at most one decimal (`72.458…` → `72.5`).
/// Display rounding only; the plotted value is unchanged.
String trendSensorValue(double value, String locale) {
  if (!value.isFinite) return value.toString();
  return (intl.NumberFormat.decimalPattern(locale)
        ..minimumFractionDigits = 0
        ..maximumFractionDigits = 1)
      .format(value);
}

/// Display form of a backend unit: `percent` → `%`, `celsius` → `°C`;
/// null when there is no unit.
String? trendDisplayUnit(String? unit) {
  final trimmed = unit?.trim();
  if (trimmed == null || trimmed.isEmpty) return null;
  return switch (trimmed.toLowerCase()) {
    'percent' || '%' => '%',
    'celsius' || '°c' => '°C',
    _ => trimmed,
  };
}

/// [value] followed by its display unit as one LTR-isolated run
/// ([bidiValueUnit]), so it reads "118 mg/dL" inside Arabic text too.
String trendValueWithUnit(String value, String? unit) =>
    bidiValueUnit(value, trendDisplayUnit(unit));

/// A calendar date in the locale's day-and-month form ("17 أكتوبر",
/// "Oct 17"), with the year when [withYear] is set ("21 نوفمبر 2026"),
/// isolated with [bidiIsolate] so it never reorders inside a sentence of the
/// other direction (the old "122026/11/21").
String trendDate(DateTime date, String locale, {bool withYear = false}) {
  final format = withYear
      ? intl.DateFormat.yMMMd(locale)
      : intl.DateFormat.MMMd(locale);
  return bidiIsolate(format.format(date));
}

/// "17 أكتوبر – 20 نوفمبر" / "Oct 17 – Nov 20". Years are added when the
/// two dates fall in different years or not in the year of [now]. The same
/// day gives a single date.
String trendDateRange(
  DateTime first,
  DateTime last,
  String locale, {
  DateTime? now,
}) {
  final year = (now ?? DateTime.now()).year;
  final withYear = first.year != last.year || last.year != year;
  if (_sameDay(first, last)) return trendDate(last, locale, withYear: withYear);
  return '${trendDate(first, locale, withYear: withYear)} – '
      '${trendDate(last, locale, withYear: withYear)}';
}

bool _sameDay(DateTime a, DateTime b) =>
    a.year == b.year && a.month == b.month && a.day == b.day;
