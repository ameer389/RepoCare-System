import 'package:flutter/material.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_models.dart';

// Provider-neutral formatting for glucose values, times and trends.

// Unit shown next to a glucose value; always laid out left to right with its
// number (`BidiValueUnit`, `bidiValueUnit`).
const String glucoseUnit = 'mg/dL';

// Whole mg/dL as reported (integer values are never rounded up).
String formatMgDl(double value, String localeName) {
  return intl.NumberFormat.decimalPattern(
    localeName,
  ).format(value == value.roundToDouble() ? value.toInt() : value);
}

String formatPercent(double value, String localeName) {
  return intl.NumberFormat('#0.#', localeName).format(value);
}

// Local wall-clock time of an instant, with the date when it is not today.
String formatReadingTime(DateTime instant, DateTime now, String localeName) {
  final local = instant.toLocal();
  final today = now.toLocal();
  final sameDay =
      local.year == today.year &&
      local.month == today.month &&
      local.day == today.day;
  final time = intl.DateFormat.jm(localeName).format(local);
  return sameDay
      ? time
      : '${intl.DateFormat.MMMd(localeName).format(local)}, $time';
}

String formatAxisTime(DateTime instant, String localeName) {
  return intl.DateFormat.jm(localeName).format(instant.toLocal());
}

// A provider-reported direction: icon and readable label.
IconData trendIcon(GlucoseTrend trend) {
  return switch (trend) {
    GlucoseTrend.tripleUp ||
    GlucoseTrend.doubleUp => Icons.keyboard_double_arrow_up_rounded,
    GlucoseTrend.singleUp => Icons.arrow_upward_rounded,
    GlucoseTrend.fortyFiveUp => Icons.north_east_rounded,
    GlucoseTrend.flat => Icons.arrow_forward_rounded,
    GlucoseTrend.fortyFiveDown => Icons.south_east_rounded,
    GlucoseTrend.singleDown => Icons.arrow_downward_rounded,
    GlucoseTrend.doubleDown ||
    GlucoseTrend.tripleDown => Icons.keyboard_double_arrow_down_rounded,
  };
}

String trendLabel(GlucoseTrend trend, AppLocalizations l10n) {
  return switch (trend) {
    GlucoseTrend.tripleUp ||
    GlucoseTrend.doubleUp => l10n.glucoseTrendRisingFast,
    GlucoseTrend.singleUp => l10n.glucoseTrendRising,
    GlucoseTrend.fortyFiveUp => l10n.glucoseTrendRisingSlowly,
    GlucoseTrend.flat => l10n.glucoseTrendSteady,
    GlucoseTrend.fortyFiveDown => l10n.glucoseTrendFallingSlowly,
    GlucoseTrend.singleDown => l10n.glucoseTrendFalling,
    GlucoseTrend.doubleDown ||
    GlucoseTrend.tripleDown => l10n.glucoseTrendFallingFast,
  };
}
