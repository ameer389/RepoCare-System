import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_trend_chart.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/trends_response.dart';
import '../trend_presentation.dart';
import 'trend_display_format.dart';

/// Where a [TrendChart] is shown.
enum TrendChartVariant {
  /// Navy highlight card: white line and area, hollow dots, the latest dot
  /// filled in its flag colour.
  hero,

  /// Trend details: grid, min / max labels, dots coloured by flag, tap or
  /// drag to see a point's value and date.
  detail,
}

/// A trend's chart with its first / last value tags, first / last dates
/// under it and, in [TrendChartVariant.detail], a flag legend when more than
/// one flag colour is shown. Time always runs left → right.
class TrendChart extends StatelessWidget {
  const TrendChart({required this.trend, required this.variant, super.key});

  final Trend trend;
  final TrendChartVariant variant;

  static const firstDateKey = ValueKey('trend-first-date');
  static const lastDateKey = ValueKey('trend-last-date');
  static const singleDateKey = ValueKey('trend-single-date');
  static const legendKey = ValueKey('trend-chart-legend');

  /// Chart points for [variant]; exposed for tests.
  static List<AppTrendChartPoint> chartPoints(
    Trend trend,
    TrendChartVariant variant,
  ) {
    final points = trend.points;
    return [
      for (var i = 0; i < points.length; i++)
        switch (variant) {
          TrendChartVariant.hero =>
            i == points.length - 1
                ? AppTrendChartPoint(
                    value: points[i].value,
                    date: points[i].recordedDate,
                    color: trendLastFlagColor(trend) ?? AppColors.onDark,
                  )
                : AppTrendChartPoint(
                    value: points[i].value,
                    date: points[i].recordedDate,
                    color: AppColors.onDark,
                    hollow: true,
                  ),
          TrendChartVariant.detail => AppTrendChartPoint(
            value: points[i].value,
            date: points[i].recordedDate,
            color: trendFlagColor(points[i].flag),
          ),
        },
    ];
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = l10n.localeName;
    final points = trend.points;
    if (points.isEmpty) return const SizedBox.shrink();
    final hero = variant == TrendChartVariant.hero;
    final values = trendValues(trend);
    final minIndex = values.indexOf(values.reduce((a, b) => a < b ? a : b));
    final maxIndex = values.indexOf(values.reduce((a, b) => a > b ? a : b));
    final legend = hero
        ? const <AppChartLegendItem>[]
        : trendLegendItems(points, l10n);
    final dateStyle = AppTextStyles.micro.copyWith(
      color: hero ? AppColors.onDarkMuted : AppColors.textSecondary,
    );
    final sameDay = DateUtils.isSameDay(
      points.first.recordedDate,
      points.last.recordedDate,
    );
    // Day and month only, unless the points span two years.
    final withYear =
        points.first.recordedDate.year != points.last.recordedDate.year;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        AppTrendChart(
          key: ValueKey('trend-chart-${variant.name}'),
          points: chartPoints(trend, variant),
          lineColor: hero ? AppColors.onDark : trendLineColor,
          line: trendChartLine(trend),
          onDark: hero,
          height: hero ? 110 : 220,
          showGrid: !hero,
          minLabel: hero
              ? null
              : trendPointNumber(points[minIndex], trend, locale),
          maxLabel: hero
              ? null
              : trendPointNumber(points[maxIndex], trend, locale),
          firstValueLabel: trendPointValueText(points.first, trend, locale),
          lastValueLabel: trendPointValueText(points.last, trend, locale),
          tooltipText: hero
              ? null
              : (index) =>
                    '${trendPointValueText(points[index], trend, locale)} · '
                    '${trendDate(points[index].recordedDate, locale, withYear: true)}',
          semanticLabel: trendChangeSentence(trend, l10n),
        ),
        const SizedBox(height: 6),
        ExcludeSemantics(
          child: points.length == 1 || sameDay
              ? Text(
                  trendDate(
                    points.last.recordedDate,
                    locale,
                    withYear: withYear,
                  ),
                  key: singleDateKey,
                  textAlign: TextAlign.center,
                  style: dateStyle,
                )
              : Directionality(
                  textDirection: TextDirection.ltr,
                  child: Row(
                    children: [
                      Expanded(
                        child: Text(
                          trendDate(
                            points.first.recordedDate,
                            locale,
                            withYear: withYear,
                          ),
                          key: firstDateKey,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: dateStyle,
                        ),
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Text(
                          trendDate(
                            points.last.recordedDate,
                            locale,
                            withYear: withYear,
                          ),
                          key: lastDateKey,
                          textAlign: TextAlign.right,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: dateStyle,
                        ),
                      ),
                    ],
                  ),
                ),
        ),
        if (legend.length > 1) ...[
          const SizedBox(height: 10),
          AppChartLegend(key: legendKey, items: legend, onDark: hero),
        ],
      ],
    );
  }
}
