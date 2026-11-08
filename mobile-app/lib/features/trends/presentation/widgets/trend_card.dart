import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/trends_response.dart';
import 'trend_chart.dart';
import 'trend_display_format.dart';

String trendCategory(String category, AppLocalizations l10n) =>
    switch (category) {
      'BIOMARKER' => l10n.trendLab,
      'SENSOR' => l10n.trendSensor,
      'HEALTH_SCORE' => l10n.trendHealthScore,
      _ => category,
    };

String trendDirection(TrendDirection direction, AppLocalizations l10n) =>
    switch (direction) {
      TrendDirection.increasing => l10n.trendIncreasing,
      TrendDirection.decreasing => l10n.trendDecreasing,
      TrendDirection.stable => l10n.trendStable,
      TrendDirection.fluctuating => l10n.trendFluctuating,
      TrendDirection.unknown => l10n.trendDirectionUnavailable,
    };

Color trendColor(TrendDirection direction) => switch (direction) {
  TrendDirection.increasing => AppColors.blue,
  TrendDirection.decreasing => AppColors.teal,
  TrendDirection.stable => const Color(0xFF17845F),
  TrendDirection.fluctuating => const Color(0xFF8966C9),
  TrendDirection.unknown => AppColors.textSecondary,
};

class TrendCard extends StatelessWidget {
  const TrendCard({required this.trend, super.key});
  final Trend trend;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final color = trendColor(trend.direction);
    final latest = trend.points.isEmpty ? null : trend.points.last;
    return Container(
      key: ValueKey('trend-card-${trend.trendId}'),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(AppRadius.lg),
        child: IntrinsicHeight(
          child: Row(
            children: [
              Container(width: 4, color: color),
              Expanded(
                child: Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 14,
                    vertical: 12,
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Wrap(
                        spacing: 6,
                        runSpacing: 4,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 9,
                              vertical: 3,
                            ),
                            decoration: BoxDecoration(
                              color: color.withValues(alpha: .10),
                              borderRadius: BorderRadius.circular(20),
                            ),
                            child: Text(
                              trendDirection(trend.direction, l10n),
                              style: Theme.of(context).textTheme.labelMedium
                                  ?.copyWith(
                                    color: color,
                                    fontWeight: FontWeight.w800,
                                  ),
                            ),
                          ),
                          Text(
                            trendCategory(trend.category, l10n),
                            style: Theme.of(context).textTheme.labelMedium
                                ?.copyWith(color: AppColors.textSecondary),
                          ),
                        ],
                      ),
                      const SizedBox(height: 6),
                      Text(
                        trend.name,
                        textDirection: trendBackendDirection(trend.name),
                        style: Theme.of(context).textTheme.titleMedium
                            ?.copyWith(
                              color: AppColors.ink,
                              fontWeight: FontWeight.w900,
                              height: 1.15,
                            ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        trend.summary.message,
                        textDirection: trendBackendDirection(
                          trend.summary.message,
                        ),
                        style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                          color: AppColors.textSecondary,
                          height: 1.25,
                        ),
                      ),
                      const SizedBox(height: 8),
                      Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 10,
                          vertical: 8,
                        ),
                        decoration: BoxDecoration(
                          color: AppColors.background,
                          borderRadius: BorderRadius.circular(AppRadius.md),
                          border: Border.all(
                            color: AppColors.blue.withValues(alpha: .09),
                          ),
                        ),
                        child: Directionality(
                          textDirection: TextDirection.ltr,
                          child: Row(
                            children: [
                              Expanded(
                                flex: 3,
                                child: TrendChart(trend: trend, color: color),
                              ),
                              if (latest != null) ...[
                                const SizedBox(width: 8),
                                Flexible(
                                  flex: 2,
                                  child: Text(
                                    trendValueWithUnit(
                                      latest.value,
                                      latest.unit ?? trend.unit,
                                      l10n.localeName,
                                    ),
                                    textDirection: TextDirection.ltr,
                                    textAlign: TextAlign.right,
                                    maxLines: 2,
                                    overflow: TextOverflow.ellipsis,
                                    style: Theme.of(context)
                                        .textTheme
                                        .titleSmall
                                        ?.copyWith(fontWeight: FontWeight.w900),
                                  ),
                                ),
                              ],
                            ],
                          ),
                        ),
                      ),
                      const SizedBox(height: 3),
                      Row(
                        crossAxisAlignment: CrossAxisAlignment.center,
                        children: [
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  '${trend.points.length} ${l10n.trendDataPoints}',
                                  style: Theme.of(context).textTheme.labelSmall
                                      ?.copyWith(
                                        color: AppColors.textSecondary,
                                      ),
                                ),
                                if (trend.points.isNotEmpty)
                                  Text(
                                    trendDateRange(
                                      trend.points.first.recordedDate,
                                      trend.points.last.recordedDate,
                                      l10n.localeName,
                                      compact: true,
                                    ),
                                    textDirection: TextDirection.ltr,
                                    maxLines: 2,
                                    overflow: TextOverflow.ellipsis,
                                    style: Theme.of(context)
                                        .textTheme
                                        .labelSmall
                                        ?.copyWith(
                                          color: AppColors.textSecondary,
                                        ),
                                  ),
                              ],
                            ),
                          ),
                          const SizedBox(width: 4),
                          TextButton.icon(
                            onPressed: () => context.push(
                              AppRoutes.trendDetails(trend.trendId),
                            ),
                            iconAlignment: IconAlignment.end,
                            icon: Icon(
                              Directionality.of(context) == TextDirection.rtl
                                  ? Icons.arrow_back
                                  : Icons.arrow_forward,
                              size: 16,
                            ),
                            label: Text(l10n.trendExplore),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
