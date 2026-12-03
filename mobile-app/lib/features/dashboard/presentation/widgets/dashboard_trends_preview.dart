import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../trends/data/models/trends_response.dart';
import '../../../trends/presentation/widgets/trend_card.dart';
import '../../../trends/presentation/widgets/trend_chart.dart';
import '../../../trends/presentation/widgets/trend_display_format.dart';
import 'dashboard_section_header.dart';

/// Selects recent, chartable trends for presentation only. The Trends page
/// keeps the backend's complete list and ordering.
List<Trend> selectDashboardTrends(GetTrendsResponse response) {
  final trends = response.allTrends.where((trend) {
    final points = trend.points;
    if (points.length < 2 || points.any((point) => !point.value.isFinite)) {
      return false;
    }
    for (var i = 1; i < points.length; i++) {
      if (points[i].recordedDate.isBefore(points[i - 1].recordedDate)) {
        return false;
      }
    }
    return true;
  }).toList();
  trends.sort((a, b) {
    final dateOrder = b.points.last.recordedDate.compareTo(
      a.points.last.recordedDate,
    );
    return dateOrder != 0 ? dateOrder : a.trendId.compareTo(b.trendId);
  });
  return trends.take(2).toList(growable: false);
}

class DashboardTrendsPreview extends StatelessWidget {
  const DashboardTrendsPreview({
    required this.state,
    required this.onRetry,
    super.key,
  });

  final AsyncValue<GetTrendsResponse>? state;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final trends = state?.asData?.value == null
        ? const <Trend>[]
        : selectDashboardTrends(state!.asData!.value);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        DashboardSectionHeader(
          title: l10n.dashboardHealthTrends,
          actionLabel: l10n.dashboardTrendsViewAll,
          onActionTap: () => context.push(AppRoutes.trends),
        ),
        const SizedBox(height: AppSpacing.sm),
        if (trends.isNotEmpty)
          for (var i = 0; i < trends.length; i++) ...[
            _DashboardTrendCard(trend: trends[i]),
            if (i < trends.length - 1) const SizedBox(height: AppSpacing.sm),
          ]
        else if (state?.isLoading == true)
          _StatusCard(
            child: const SizedBox(
              height: 24,
              child: Center(
                child: SizedBox.square(
                  dimension: 20,
                  child: CircularProgressIndicator(strokeWidth: 2),
                ),
              ),
            ),
          )
        else if (state == null || state!.hasError)
          _StatusCard(
            child: Row(
              children: [
                const Icon(
                  Icons.cloud_off_rounded,
                  color: AppColors.textSecondary,
                ),
                const SizedBox(width: AppSpacing.sm),
                Expanded(child: Text(l10n.trendUnableToLoad)),
                if (state != null)
                  TextButton(onPressed: onRetry, child: Text(l10n.retry)),
              ],
            ),
          )
        else
          _StatusCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.dashboardTrendsEmptyTitle,
                  style: Theme.of(
                    context,
                  ).textTheme.titleSmall?.copyWith(fontWeight: FontWeight.w700),
                ),
                const SizedBox(height: AppSpacing.xs),
                Text(
                  l10n.dashboardTrendsEmptyExplanation,
                  style: Theme.of(context).textTheme.bodySmall?.copyWith(
                    color: AppColors.textSecondary,
                  ),
                ),
              ],
            ),
          ),
      ],
    );
  }
}

class _StatusCard extends StatelessWidget {
  const _StatusCard({required this.child});
  final Widget child;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.all(AppSpacing.md),
    decoration: BoxDecoration(
      color: AppColors.surface,
      borderRadius: BorderRadius.circular(AppRadius.lg),
      boxShadow: AppShadows.card,
    ),
    child: child,
  );
}

class _DashboardTrendCard extends StatelessWidget {
  const _DashboardTrendCard({required this.trend});
  final Trend trend;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final color = trendColor(trend.direction);
    final latest = trend.points.last;
    return Container(
      key: ValueKey('dashboard-trend-${trend.trendId}'),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: Material(
        color: Colors.transparent,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        clipBehavior: Clip.antiAlias,
        child: InkWell(
          onTap: () => context.push(AppRoutes.trendDetails(trend.trendId)),
          child: IntrinsicHeight(
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                ColoredBox(color: color, child: const SizedBox(width: 3)),
                Expanded(
                  child: Padding(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 12,
                      vertical: 10,
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Row(
                          children: [
                            Expanded(
                              child: Text(
                                trend.name,
                                textDirection: trendBackendDirection(
                                  trend.name,
                                ),
                                maxLines: 2,
                                overflow: TextOverflow.ellipsis,
                                style: Theme.of(context).textTheme.titleSmall
                                    ?.copyWith(
                                      color: AppColors.ink,
                                      fontWeight: FontWeight.w700,
                                    ),
                              ),
                            ),
                            const SizedBox(width: AppSpacing.sm),
                            ConstrainedBox(
                              constraints: const BoxConstraints(maxWidth: 116),
                              child: DecoratedBox(
                                decoration: BoxDecoration(
                                  color: color.withValues(alpha: .10),
                                  borderRadius: BorderRadius.circular(
                                    AppRadius.lg,
                                  ),
                                ),
                                child: Padding(
                                  padding: const EdgeInsets.symmetric(
                                    horizontal: 8,
                                    vertical: 4,
                                  ),
                                  child: Text(
                                    trendDirection(trend.direction, l10n),
                                    textAlign: TextAlign.center,
                                    maxLines: 2,
                                    overflow: TextOverflow.ellipsis,
                                    style: Theme.of(context)
                                        .textTheme
                                        .labelSmall
                                        ?.copyWith(
                                          color: color,
                                          fontWeight: FontWeight.w700,
                                        ),
                                  ),
                                ),
                              ),
                            ),
                          ],
                        ),
                        const SizedBox(height: AppSpacing.sm),
                        Directionality(
                          textDirection: TextDirection.ltr,
                          child: Row(
                            children: [
                              Expanded(
                                flex: 3,
                                child: TrendChart(trend: trend, color: color),
                              ),
                              const SizedBox(width: AppSpacing.sm),
                              Flexible(
                                flex: 2,
                                child: Text(
                                  trendValueWithUnit(
                                    latest.value,
                                    latest.unit ?? trend.unit,
                                    l10n.localeName,
                                  ),
                                  textDirection: TextDirection.ltr,
                                  textAlign: TextAlign.end,
                                  maxLines: 2,
                                  overflow: TextOverflow.ellipsis,
                                  style: Theme.of(context).textTheme.titleSmall
                                      ?.copyWith(
                                        color: AppColors.ink,
                                        fontWeight: FontWeight.w700,
                                      ),
                                ),
                              ),
                            ],
                          ),
                        ),
                        const SizedBox(height: AppSpacing.xs),
                        Row(
                          children: [
                            Expanded(
                              child: Text(
                                '${trend.points.length} ${l10n.trendDataPoints}',
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: Theme.of(context).textTheme.labelSmall
                                    ?.copyWith(color: AppColors.textSecondary),
                              ),
                            ),
                            Text(
                              trendCompactDate(
                                latest.recordedDate,
                                l10n.localeName,
                              ),
                              textDirection: TextDirection.ltr,
                              style: Theme.of(context).textTheme.labelSmall
                                  ?.copyWith(color: AppColors.textSecondary),
                            ),
                            const SizedBox(width: AppSpacing.xs),
                            Icon(
                              Directionality.of(context) == TextDirection.rtl
                                  ? Icons.chevron_left_rounded
                                  : Icons.chevron_right_rounded,
                              color: AppColors.blue,
                              size: 18,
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
      ),
    );
  }
}
