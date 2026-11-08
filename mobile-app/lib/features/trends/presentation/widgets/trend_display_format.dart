import 'package:flutter/widgets.dart';
import 'package:intl/intl.dart' as intl;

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

String trendValueWithUnit(double value, String? unit, String locale) {
  final number = trendValue(value, locale);
  if (unit == null || unit.isEmpty) return number;
  return unit == '%' ? '$number%' : '$number $unit';
}

String trendDate(DateTime date, String locale) =>
    intl.DateFormat.yMMMd(locale).format(date);

String trendCompactDate(DateTime date, String locale) =>
    intl.DateFormat.yMd(locale).format(date);

String trendDateRange(
  DateTime first,
  DateTime last,
  String locale, {
  bool compact = false,
}) {
  final format = compact ? trendCompactDate : trendDate;
  return '${format(first, locale)} \u2013 ${format(last, locale)}';
}

/// Backend text may remain English when the app is Arabic. Give each block
/// its own base direction so punctuation follows the text rather than the page.
TextDirection trendBackendDirection(String value) {
  final firstLetter = RegExp(
    r'[A-Za-z\u0621-\u064A\u0671-\u06D3]',
  ).firstMatch(value)?.group(0);
  if (firstLetter == null) return TextDirection.ltr;
  return RegExp(r'[\u0621-\u064A\u0671-\u06D3]').hasMatch(firstLetter)
      ? TextDirection.rtl
      : TextDirection.ltr;
}
