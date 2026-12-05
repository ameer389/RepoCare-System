import 'package:flutter/material.dart';

import '../../../core/theme/app_colors.dart';
import '../../../core/utils/date_grouping.dart';
import '../../../core/widgets/app_sparkline.dart';
import '../../../core/widgets/app_status_chip.dart';
import '../../../core/widgets/app_trend_chart.dart';
import '../../../core/widgets/bidi_text.dart';
import '../../../l10n/app_localizations.dart';
import '../../ai_chat/presentation/controllers/chat_controller.dart';
import '../data/models/trends_response.dart';
import 'widgets/trend_display_format.dart';

// Presentation rules of the Trends screens. Nothing here interprets a value
// medically: directions, flags and points come from the backend unchanged.
// These helpers only describe the numbers ("from 112 to 118 over 1 month")
// and decide what is shown, in which words, colours and shapes.

/// Backend trend categories.
const trendCategoryBiomarker = 'BIOMARKER';
const trendCategorySensor = 'SENSOR';
const trendCategoryHealthScore = 'HEALTH_SCORE';

/// Backend sensor trend codes (`readingType`).
const trendSensorHeartRate = 'heartRate';
const trendSensorSpo2 = 'spo2';
const trendSensorBodyTemperature = 'bodyTemperature';

/// Backend point source types.
const trendSourceMedicalReport = 'MEDICAL_REPORT';
const trendSourceSensorReading = 'SENSOR_READING';

bool isSensorTrend(Trend trend) =>
    trend.category.trim().toUpperCase() == trendCategorySensor;

// ---- Direction ----

/// Plain direction words, used where there is room (Trend details).
String trendDirectionLabel(TrendDirection direction, AppLocalizations l10n) =>
    switch (direction) {
      TrendDirection.increasing => l10n.trendRising,
      TrendDirection.decreasing => l10n.trendFalling,
      TrendDirection.stable => l10n.trendStable,
      TrendDirection.fluctuating => l10n.trendUpAndDown,
      TrendDirection.unknown => l10n.trendNotEnoughReadings,
    };

/// Short direction words for chips.
String trendDirectionChipLabel(
  TrendDirection direction,
  AppLocalizations l10n,
) => switch (direction) {
  TrendDirection.fluctuating => l10n.trendUpAndDownShort,
  _ => trendDirectionLabel(direction, l10n),
};

/// Chip tone of every direction: one neutral brand style. Rising or falling
/// is neither good nor bad (a low result rising into range is a rise); the
/// meaning stays in the points, coloured by their own flags.
const AppStatusTone trendDirectionTone = AppStatusTone.info;

/// Colour of every trend line, area and sparkline on a white surface (white
/// on navy). Never tied to the direction.
const Color trendLineColor = AppColors.brand;

/// ↗ ↘ → ∿ — per direction.
IconData trendDirectionIcon(TrendDirection direction) => switch (direction) {
  TrendDirection.increasing => Icons.north_east_rounded,
  TrendDirection.decreasing => Icons.south_east_rounded,
  TrendDirection.stable => Icons.east_rounded,
  TrendDirection.fluctuating => Icons.waves_rounded,
  TrendDirection.unknown => Icons.remove_rounded,
};

/// The direction chip of a list row or card.
AppStatusChip trendDirectionChip(
  TrendDirection direction,
  AppLocalizations l10n, {
  bool dense = true,
  bool long = false,
  Key? key,
}) {
  return AppStatusChip(
    key: key,
    tone: trendDirectionTone,
    label: long
        ? trendDirectionLabel(direction, l10n)
        : trendDirectionChipLabel(direction, l10n),
    icon: trendDirectionIcon(direction),
    dense: dense,
  );
}

// ---- Shapes ----

/// How a sparkline draws [trend]: ≥3 points with a known direction → line;
/// 2 points → dashed; an unknown direction → dots only; 1 point → one dot.
AppSparklineMode trendSparklineMode(Trend trend) {
  final count = trend.points.length;
  if (count <= 1 || trend.direction == TrendDirection.unknown) {
    return AppSparklineMode.dotsOnly;
  }
  if (count == 2) return AppSparklineMode.dashed;
  return AppSparklineMode.line;
}

/// The line of the larger chart, following [trendSparklineMode].
AppTrendChartLine trendChartLine(Trend trend) =>
    switch (trendSparklineMode(trend)) {
      AppSparklineMode.line => AppTrendChartLine.solid,
      AppSparklineMode.dashed => AppTrendChartLine.dashed,
      AppSparklineMode.dotsOnly => AppTrendChartLine.none,
    };

/// Plotted values, oldest → newest.
List<double> trendValues(Trend trend) => [
  for (final point in trend.points) point.value,
];

// ---- Flags ----

/// Dot colour of a point by its own backend flag; neutral without one.
Color trendFlagColor(String? flag) =>
    AppStatusColors.of(AppStatusChip.toneForFlag(flag)).mark;

/// Dot colour of the latest point by its flag, or null without a known flag
/// (the sparkline then keeps its usual hollow last dot).
Color? trendLastFlagColor(Trend trend) {
  final flag = trend.points.isEmpty ? null : trend.points.last.flag;
  return AppStatusChip.toneForFlag(flag) == AppStatusTone.neutral
      ? null
      : trendFlagColor(flag);
}

/// Sparkline dot colours by each point's own flag, or null when no point has
/// a known flag (the dots then follow the line colour, e.g. wearables).
List<Color>? trendDotColors(Trend trend) {
  final flagged = trend.points.any(
    (p) => AppStatusChip.toneForFlag(p.flag) != AppStatusTone.neutral,
  );
  if (!flagged) return null;
  return [for (final p in trend.points) trendFlagColor(p.flag)];
}

/// Legend under a chart: one entry per flag colour actually shown (in range,
/// high, low, no flag), only when more than one is present; otherwise empty.
List<AppChartLegendItem> trendLegendItems(
  List<TrendPoint> points,
  AppLocalizations l10n,
) {
  final tones = {
    for (final point in points) AppStatusChip.toneForFlag(point.flag),
  };
  if (tones.length < 2) return const [];
  return [
    for (final (tone, label) in [
      (AppStatusTone.normal, l10n.reportWithinRange),
      (AppStatusTone.high, l10n.high),
      (AppStatusTone.low, l10n.low),
      (AppStatusTone.neutral, l10n.trendLegendNoFlag),
    ])
      if (tones.contains(tone))
        AppChartLegendItem(color: AppStatusColors.of(tone).mark, label: label),
  ];
}

// ---- Names, units, values, dates ----

/// The name shown for [trend]: wearable trends by their code in the app
/// language, the health score by its label, lab results as returned.
String trendDisplayName(Trend trend, AppLocalizations l10n) {
  if (trend.category.trim().toUpperCase() == trendCategoryHealthScore) {
    return l10n.heartHealthScore;
  }
  if (isSensorTrend(trend)) {
    return switch (trend.code) {
      trendSensorHeartRate => l10n.heartRateDashboard,
      trendSensorSpo2 => l10n.spo2,
      trendSensorBodyTemperature => l10n.bodyTemperatureDashboard,
      _ => trend.name,
    };
  }
  return trend.name;
}

/// Whether [trendDisplayName] is in the app language (so it follows the
/// page direction) rather than a backend name with its own direction.
bool trendNameIsLocalized(Trend trend) =>
    trend.category.trim().toUpperCase() == trendCategoryHealthScore ||
    (isSensorTrend(trend) &&
        const {
          trendSensorHeartRate,
          trendSensorSpo2,
          trendSensorBodyTemperature,
        }.contains(trend.code));

/// The unit of [point] for display (falls back to the trend unit).
String? trendPointUnit(TrendPoint point, Trend trend) =>
    trendDisplayUnit(point.unit ?? trend.unit);

/// The number of [point] (wearable averages with at most one decimal).
String trendPointNumber(TrendPoint point, Trend trend, String locale) =>
    isSensorTrend(trend)
    ? trendSensorValue(point.value, locale)
    : trendValue(point.value, locale);

/// The value and unit of [point] as one LTR-isolated run.
String trendPointValueText(TrendPoint point, Trend trend, String locale) =>
    bidiValueUnit(
      trendPointNumber(point, trend, locale),
      trendPointUnit(point, trend),
    );

/// The value and unit of [point] for use inside a sentence: one
/// left-to-right run ([bidiLtrRun]) that keeps its order inside Arabic text
/// ("من 12.3% إلى 12%", "من 33 g/dL إلى 37.5 g/dL").
String trendSentenceValue(TrendPoint point, Trend trend, String locale) =>
    bidiLtrRun(
      bidiValueUnitText(
        trendPointNumber(point, trend, locale),
        trendPointUnit(point, trend),
      ),
    );

/// "{n} readings · {date range}" (or just the count without points).
String trendCountAndRange(Trend trend, AppLocalizations l10n, {DateTime? now}) {
  final count = l10n.trendReadingCount(trend.points.length);
  if (trend.points.isEmpty) return count;
  return '$count · ${trendDateRange(trend.points.first.recordedDate, trend.points.last.recordedDate, l10n.localeName, now: now)}';
}

/// A human span between two dates: "6 days", "3 weeks", "1 month",
/// "3 months", "2 years". Null for the same day.
String? trendPeriodLabel(DateTime first, DateTime last, AppLocalizations l10n) {
  final days = calendarDaysAgo(first, last).abs();
  if (days == 0) return null;
  if (days < 14) return l10n.trendPeriodDays(days);
  if (days < 28) return l10n.trendPeriodWeeks((days / 7).round());
  if (days < 730) {
    final months = (days / 30.44).round();
    return l10n.trendPeriodMonths(months < 1 ? 1 : months);
  }
  return l10n.trendPeriodYears(days ~/ 365);
}

/// "What changed?" in one plain sentence built only from the first and last
/// points: "From 112 mg/dL to 118 mg/dL over 1 month", or "One reading so
/// far: 118 mg/dL". Empty without points.
String trendChangeSentence(Trend trend, AppLocalizations l10n) {
  final points = trend.points;
  if (points.isEmpty) return '';
  final locale = l10n.localeName;
  final last = trendSentenceValue(points.last, trend, locale);
  if (points.length == 1) return l10n.trendOneReading(last);
  final first = trendSentenceValue(points.first, trend, locale);
  final period = trendPeriodLabel(
    points.first.recordedDate,
    points.last.recordedDate,
    l10n,
  );
  return period == null
      ? l10n.trendChangeSameDay(first, last)
      : l10n.trendChangeFromTo(first, last, period);
}

// ---- Backend free text ----

final _arabicLetter = RegExp(r'[؀-ۿݐ-ݿࢠ-ࣿﭐ-﷿ﹰ-﻿]');
final _latinLetter = RegExp('[A-Za-z]');

/// Whether a backend sentence is in the UI language: in Arabic only text
/// that is mostly Arabic letters, in English only Latin text without Arabic
/// letters. Text without letters never matches. Backend summaries are often
/// English whatever the UI language; they are hidden rather than shown as
/// English paragraphs inside the Arabic UI.
bool backendTextMatchesLocale(String text, String localeName) {
  final arabic = _arabicLetter.allMatches(text).length;
  final latin = _latinLetter.allMatches(text).length;
  if (localeName.startsWith('ar')) return arabic > 0 && arabic >= latin;
  return latin > 0 && arabic == 0;
}

/// The backend summary message of [trend] when it may be shown (non-empty
/// and in the UI language), otherwise null.
String? trendBackendSentence(Trend trend, AppLocalizations l10n) {
  final message = trend.summary.message.trim();
  if (message.isEmpty) return null;
  return backendTextMatchesLocale(message, l10n.localeName) ? message : null;
}

// ---- Selection ----

/// The trend the hero highlights: the first lab trend that is rising or
/// falling and whose latest point is flagged other than NORMAL; otherwise
/// the first rising or falling lab trend; otherwise none.
Trend? trendHighlight(List<Trend> biomarkerTrends) {
  bool moving(Trend t) =>
      t.direction == TrendDirection.increasing ||
      t.direction == TrendDirection.decreasing;
  bool flagged(Trend t) {
    if (t.points.isEmpty) return false;
    final flag = t.points.last.flag?.trim().toUpperCase();
    return flag != null && flag.isNotEmpty && flag != 'NORMAL';
  }

  return biomarkerTrends.where((t) => moving(t) && flagged(t)).firstOrNull ??
      biomarkerTrends.where(moving).firstOrNull;
}

/// Whether every point of [sensorTrends] lies within the last 7 calendar
/// days of [generatedAt] (so "Last 7 days" is true for the data).
bool trendsCoverLast7Days(List<Trend> sensorTrends, DateTime generatedAt) {
  final points = [for (final t in sensorTrends) ...t.points];
  if (points.isEmpty) return false;
  return points.every((p) {
    final days = calendarDaysAgo(p.recordedDate, generatedAt.toLocal());
    return days >= 0 && days < 7;
  });
}

// ---- Wearable identity ----

/// Colour of a wearable trend by its code.
Color trendSensorColor(String code) => switch (code) {
  trendSensorHeartRate => AppColors.heartRate,
  trendSensorSpo2 => AppColors.spo2,
  trendSensorBodyTemperature => AppColors.temperature,
  _ => AppColors.brand,
};

IconData trendSensorIcon(String code) => switch (code) {
  trendSensorHeartRate => Icons.favorite_rounded,
  trendSensorSpo2 => Icons.air_rounded,
  trendSensorBodyTemperature => Icons.thermostat_rounded,
  _ => Icons.watch_outlined,
};

// ---- Chat ----

/// "What does my {name} trend mean?", the name isolated.
String trendChatQuestion(Trend trend, AppLocalizations l10n) =>
    l10n.trendsAskQuestion(bidiIsolate(trendDisplayName(trend, l10n)));

/// Chat opened from a trend's ask bar (GENERAL context).
ChatLaunchIntent trendChatIntent(Trend trend, AppLocalizations l10n) =>
    ChatLaunchIntent(
      question: trendChatQuestion(trend, l10n),
      contextType: 'GENERAL',
    );
