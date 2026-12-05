import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_sparkline.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/trends_response.dart';
import '../trend_presentation.dart';

void _openTrend(BuildContext context, Trend trend) =>
    context.push(AppRoutes.trendDetails(trend.trendId));

/// The latest value of [trend] with its unit, or "—" without points.
class TrendLatestValue extends StatelessWidget {
  const TrendLatestValue({
    required this.trend,
    required this.valueStyle,
    this.unitStyle = AppTextStyles.unit,
    this.textAlign,
    super.key,
  });

  final Trend trend;
  final TextStyle valueStyle;
  final TextStyle unitStyle;
  final TextAlign? textAlign;

  @override
  Widget build(BuildContext context) {
    final locale = AppLocalizations.of(context).localeName;
    final latest = trend.points.isEmpty ? null : trend.points.last;
    return BidiValueUnit(
      value: latest == null ? '—' : trendPointNumber(latest, trend, locale),
      unit: latest == null ? null : trendPointUnit(latest, trend),
      valueStyle: valueStyle,
      unitStyle: unitStyle,
      textAlign: textAlign,
    );
  }
}

/// "{n} readings", or "2 readings · one more needed" for exactly two.
String trendReadingsLine(Trend trend, AppLocalizations l10n) =>
    trend.points.length == 2
    ? l10n.trendTwoReadingsNote
    : l10n.trendReadingCount(trend.points.length);

/// A white card of one wearable trend for the two-column grid: icon + name,
/// direction chip, latest value, sparkline in the sensor colour, the "what
/// changed" sentence and the number of readings.
class TrendWearableCard extends StatelessWidget {
  const TrendWearableCard({required this.trend, super.key});

  final Trend trend;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final color = trendSensorColor(trend.code);
    return AppCard(
      key: ValueKey('trend-card-${trend.trendId}'),
      padding: const EdgeInsets.all(14),
      onTap: () => _openTrend(context, trend),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(trendSensorIcon(trend.code), size: 15, color: color),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  trendDisplayName(trend, l10n),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.caption,
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          trendDirectionChip(trend.direction, l10n),
          const SizedBox(height: 8),
          TrendLatestValue(trend: trend, valueStyle: AppTextStyles.metricM),
          const SizedBox(height: 6),
          ExcludeSemantics(
            child: AppSparkline(
              key: ValueKey('trend-sparkline-${trend.trendId}'),
              values: trendValues(trend),
              color: trendLineColor,
              mode: trendSparklineMode(trend),
              dotColors: trendDotColors(trend),
              lastDotColor: trendLastFlagColor(trend),
            ),
          ),
          const SizedBox(height: 6),
          Text(
            trendChangeSentence(trend, l10n),
            key: ValueKey('trend-sentence-${trend.trendId}'),
            maxLines: 2,
            overflow: TextOverflow.ellipsis,
            style: AppTextStyles.caption,
          ),
          const Spacer(),
          const SizedBox(height: 4),
          Text(
            trendReadingsLine(trend, l10n),
            style: AppTextStyles.micro.copyWith(color: AppColors.textTertiary),
          ),
        ],
      ),
    );
  }
}

/// One lab trend row of the list: name, direction chip and readings, the
/// "what changed" sentence, a small sparkline and the latest value.
class TrendLabRow extends StatelessWidget {
  const TrendLabRow({required this.trend, super.key});

  final Trend trend;

  /// Minimum width of the value column, so values line up.
  static const double valueMinWidth = 56;

  /// Longer values are cut with an ellipsis.
  static const double valueMaxWidth = 104;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return InkWell(
      key: ValueKey('trend-card-${trend.trendId}'),
      onTap: () => _openTrend(context, trend),
      child: Padding(
        padding: const EdgeInsets.symmetric(
          horizontal: AppSpacing.md,
          vertical: 14,
        ),
        child: Row(
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisSize: MainAxisSize.min,
                children: [
                  BidiNameText(
                    trendDisplayName(trend, l10n),
                    style: AppTextStyles.body.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Wrap(
                    spacing: 6,
                    runSpacing: 4,
                    crossAxisAlignment: WrapCrossAlignment.center,
                    children: [
                      trendDirectionChip(trend.direction, l10n),
                      Text(
                        l10n.trendReadingCount(trend.points.length),
                        style: AppTextStyles.micro.copyWith(
                          color: AppColors.textTertiary,
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 4),
                  Text(
                    trendChangeSentence(trend, l10n),
                    key: ValueKey('trend-sentence-${trend.trendId}'),
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: AppTextStyles.caption,
                  ),
                ],
              ),
            ),
            const SizedBox(width: 12),
            ExcludeSemantics(
              child: AppSparkline(
                key: ValueKey('trend-sparkline-${trend.trendId}'),
                values: trendValues(trend),
                color: trendLineColor,
                mode: trendSparklineMode(trend),
                dotColors: trendDotColors(trend),
                lastDotColor: trendLastFlagColor(trend),
                width: 76,
                height: 32,
              ),
            ),
            const SizedBox(width: 12),
            ConstrainedBox(
              constraints: const BoxConstraints(
                minWidth: valueMinWidth,
                maxWidth: valueMaxWidth,
              ),
              child: TrendLatestValue(
                trend: trend,
                valueStyle: AppTextStyles.metricS,
                textAlign: TextAlign.end,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
