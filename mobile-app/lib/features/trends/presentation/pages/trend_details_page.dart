import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/trends_response.dart';
import '../providers/trends_providers.dart';
import '../widgets/trend_card.dart';
import '../widgets/trend_chart.dart';
import '../widgets/trend_display_format.dart';

class TrendDetailsPage extends ConsumerWidget {
  const TrendDetailsPage({required this.trendId, super.key});
  final String trendId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final provider = trendsControllerProvider(
      ref.watch(trendsUserIdProvider) ?? '',
    );
    final state = ref.watch(provider);
    final l10n = AppLocalizations.of(context);
    final trend = state.asData?.value.allTrends
        .where((t) => t.trendId == trendId)
        .firstOrNull;
    return RouteLifecycleListener(
      onVisibleAgain: () => unawaited(ref.read(provider.notifier).refresh()),
      onResumed: () => unawaited(ref.read(provider.notifier).refresh()),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                child: ListView(
                  padding: const EdgeInsets.fromLTRB(16, 16, 16, 130),
                  children: [
                    _DetailsHeader(title: trend?.name ?? l10n.trends),
                    const SizedBox(height: 20),
                    if (trend != null)
                      _DetailsContent(trend: trend)
                    else if (state.isLoading)
                      const Padding(
                        padding: EdgeInsets.only(top: 100),
                        child: Center(child: CircularProgressIndicator()),
                      )
                    else
                      Center(
                        child: Column(
                          children: [
                            Text(
                              state.hasError
                                  ? l10n.trendUnableToLoad
                                  : l10n.trendNoLongerAvailable,
                              textAlign: TextAlign.center,
                            ),
                            TextButton(
                              onPressed: () => state.hasError
                                  ? ref.read(provider.notifier).refresh()
                                  : context.pop(),
                              child: Text(
                                state.hasError ? l10n.retry : l10n.backTooltip,
                              ),
                            ),
                          ],
                        ),
                      ),
                  ],
                ),
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.navHorizontalInset,
              end: AppSpacing.navHorizontalInset,
              bottom:
                  MediaQuery.paddingOf(context).bottom +
                  AppSpacing.navBottomInset,
              child: const DashboardBottomNavigation(activeTab: null),
            ),
          ],
        ),
      ),
    );
  }
}

class _DetailsHeader extends StatelessWidget {
  const _DetailsHeader({required this.title});
  final String title;
  @override
  Widget build(BuildContext context) => Container(
    height: 58,
    decoration: BoxDecoration(
      gradient: const LinearGradient(colors: [AppColors.sky, AppColors.blue]),
      borderRadius: BorderRadius.circular(29),
      boxShadow: AppShadows.card,
    ),
    child: Row(
      children: [
        IconButton(
          onPressed: () =>
              context.canPop() ? context.pop() : context.go(AppRoutes.trends),
          tooltip: AppLocalizations.of(context).backTooltip,
          icon: Icon(
            Directionality.of(context) == TextDirection.rtl
                ? Icons.arrow_forward_ios_rounded
                : Icons.arrow_back_ios_new_rounded,
          ),
          color: Colors.white,
        ),
        Expanded(
          child: Text(
            title,
            textDirection: trendBackendDirection(title),
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: Theme.of(context).textTheme.titleMedium?.copyWith(
              color: Colors.white,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
      ],
    ),
  );
}

class _DetailsContent extends StatelessWidget {
  const _DetailsContent({required this.trend});
  final Trend trend;
  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final color = trendColor(trend.direction);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _Panel(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                trendCategory(trend.category, l10n),
                style: const TextStyle(color: AppColors.textSecondary),
              ),
              const SizedBox(height: 8),
              Text(
                trendDirection(trend.direction, l10n),
                style: TextStyle(color: color, fontWeight: FontWeight.w700),
              ),
              const SizedBox(height: 8),
              Text(
                trend.summary.title,
                textDirection: trendBackendDirection(trend.summary.title),
                style: Theme.of(
                  context,
                ).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w700),
              ),
              const SizedBox(height: 4),
              Text(
                trend.summary.message,
                textDirection: trendBackendDirection(trend.summary.message),
              ),
            ],
          ),
        ),
        const SizedBox(height: 16),
        _Panel(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                '${trend.points.length} ${l10n.trendDataPoints}',
                style: Theme.of(
                  context,
                ).textTheme.titleSmall?.copyWith(fontWeight: FontWeight.w700),
              ),
              if (trend.points.isNotEmpty)
                Text(
                  trendDateRange(
                    trend.points.first.recordedDate,
                    trend.points.last.recordedDate,
                    l10n.localeName,
                  ),
                  textDirection: TextDirection.ltr,
                  style: const TextStyle(color: AppColors.textSecondary),
                ),
              const SizedBox(height: 16),
              TrendChart(trend: trend, detailed: true, color: color),
              const SizedBox(height: 8),
              Text(
                l10n.trendTapChartPoint,
                style: Theme.of(
                  context,
                ).textTheme.bodySmall?.copyWith(color: AppColors.textSecondary),
              ),
            ],
          ),
        ),
        const SizedBox(height: 20),
        Text(
          l10n.trendHistory,
          style: Theme.of(
            context,
          ).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w700),
        ),
        const SizedBox(height: 10),
        for (final point in trend.points) ...[
          _HistoryPoint(point: point, fallbackUnit: trend.unit),
          const SizedBox(height: 10),
        ],
      ],
    );
  }
}

class _Panel extends StatelessWidget {
  const _Panel({required this.child});
  final Widget child;
  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.all(16),
    decoration: BoxDecoration(
      color: Colors.white,
      borderRadius: BorderRadius.circular(AppRadius.lg),
      boxShadow: AppShadows.card,
    ),
    child: child,
  );
}

class _HistoryPoint extends StatelessWidget {
  const _HistoryPoint({required this.point, required this.fallbackUnit});
  final TrendPoint point;
  final String? fallbackUnit;
  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final source = switch (point.sourceType) {
      'MEDICAL_REPORT' => l10n.trendLab,
      'SENSOR_READING' => l10n.trendSensor,
      'HEALTH_SUMMARY' => l10n.trendHealthScore,
      _ => point.sourceType,
    };
    final reportId =
        point.sourceType == 'MEDICAL_REPORT' &&
            point.sourceId?.trim().isNotEmpty == true
        ? point.sourceId!.trim()
        : null;
    return _Panel(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  trendDate(point.recordedDate, l10n.localeName),
                  textDirection: TextDirection.ltr,
                  style: const TextStyle(color: AppColors.textSecondary),
                ),
              ),
              Flexible(
                child: Text(
                  trendValueWithUnit(
                    point.value,
                    point.unit ?? fallbackUnit,
                    l10n.localeName,
                  ),
                  textDirection: TextDirection.ltr,
                  style: const TextStyle(fontWeight: FontWeight.w700),
                  textAlign: TextAlign.end,
                ),
              ),
            ],
          ),
          Text(source, style: Theme.of(context).textTheme.bodySmall),
          if (point.sourceId?.trim().isNotEmpty == true)
            SelectableText('${l10n.trendSourceId}: ${point.sourceId}'),
          if (point.flag != null)
            Text(
              '${l10n.trendReportFlag}: ${switch (point.flag) {
                'HIGH' => l10n.high,
                'LOW' => l10n.low,
                'NORMAL' => l10n.normal,
                _ => point.flag,
              }}',
            ),
          if (point.quality != null)
            Text(
              '${l10n.trendQuality}: ${switch (point.quality) {
                'VALID' => l10n.trendQualityValid,
                'SUSPECT' => l10n.trendQualitySuspect,
                'UNKNOWN' => l10n.trendQualityUnknown,
                _ => point.quality,
              }}',
            ),
          if (reportId != null)
            TextButton.icon(
              onPressed: () => context.push(AppRoutes.reportDetails(reportId)),
              icon: const Icon(Icons.description_outlined),
              label: Text(l10n.viewReport),
            ),
        ],
      ),
    );
  }
}
