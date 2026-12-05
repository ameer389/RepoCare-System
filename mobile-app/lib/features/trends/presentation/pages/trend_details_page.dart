import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/utils/date_grouping.dart';
import '../../../../core/widgets/app_ask_bar.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_list_group.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../../reports/presentation/report_formatting.dart';
import '../../../reports/presentation/report_presentation.dart';
import '../../data/models/trends_response.dart';
import '../providers/trends_providers.dart';
import '../trend_presentation.dart';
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
    final title = trend == null ? l10n.trends : trendDisplayName(trend, l10n);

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
                bottom: false,
                child: ListView(
                  key: const ValueKey('trend-details-list'),
                  padding: EdgeInsets.fromLTRB(
                    AppSpacing.screenPadding,
                    AppSpacing.md,
                    AppSpacing.screenPadding,
                    DashboardBottomNavigation.scrollClearance(context),
                  ),
                  children: [
                    AppPageHeader(
                      title: title,
                      titleKey: const ValueKey('trend-details-title'),
                      titleTextDirection:
                          trend == null || trendNameIsLocalized(trend)
                          ? null
                          : bidiNameDirection(title),
                      fallbackRoute: AppRoutes.trends,
                    ),
                    const SizedBox(height: AppSpacing.sectionGap),
                    if (trend != null)
                      TrendDetailsContent(trend: trend)
                    else if (state.isLoading)
                      const _DetailsSkeleton()
                    else if (state.hasError)
                      AppErrorState(
                        key: const ValueKey('trend-details-error'),
                        title: l10n.trendUnableToLoad,
                        icon: Icons.cloud_off_rounded,
                        onRetry: () => ref.read(provider.notifier).refresh(),
                      )
                    else
                      AppEmptyState(
                        key: const ValueKey('trend-details-missing'),
                        title: l10n.trendNoLongerAvailable,
                        icon: Icons.show_chart_rounded,
                        actionLabel: l10n.backTooltip,
                        onAction: () => context.canPop()
                            ? context.pop()
                            : context.go(AppRoutes.trends),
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

/// Summary, chart, history and ask bar of one trend.
class TrendDetailsContent extends StatelessWidget {
  const TrendDetailsContent({required this.trend, super.key});

  final Trend trend;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final backend = trendBackendSentence(trend, l10n);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppCard(
          key: const ValueKey('trend-summary'),
          radius: AppRadius.xl,
          padding: const EdgeInsets.all(18),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                crossAxisAlignment: CrossAxisAlignment.center,
                children: [
                  Expanded(
                    child: Align(
                      alignment: AlignmentDirectional.centerStart,
                      child: TrendLatestValue(
                        trend: trend,
                        valueStyle: AppTextStyles.metricHero,
                        unitStyle: AppTextStyles.body.copyWith(
                          color: AppColors.textTertiary,
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(width: 12),
                  trendDirectionChip(
                    trend.direction,
                    l10n,
                    dense: false,
                    long: true,
                    key: const ValueKey('trend-details-direction'),
                  ),
                ],
              ),
              const SizedBox(height: 8),
              Text(
                trendCountAndRange(trend, l10n),
                style: AppTextStyles.caption,
              ),
              const SizedBox(height: 12),
              Text(
                trendChangeSentence(trend, l10n),
                key: const ValueKey('trend-change-sentence'),
                style: AppTextStyles.label.copyWith(color: AppColors.textBody),
              ),
              if (backend != null) ...[
                const SizedBox(height: 6),
                Text(
                  backend,
                  key: const ValueKey('trend-backend-summary'),
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.caption,
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.sectionGap),
        AppCard(
          key: const ValueKey('trend-chart-card'),
          padding: const EdgeInsets.fromLTRB(12, 14, 12, 14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              TrendChart(trend: trend, variant: TrendChartVariant.detail),
              if (trend.points.length > 1) ...[
                const SizedBox(height: 10),
                Text(
                  l10n.trendTapChartPoint,
                  textAlign: TextAlign.center,
                  style: AppTextStyles.micro.copyWith(
                    color: AppColors.textTertiary,
                  ),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        AppSectionHeader(title: l10n.trendHistory),
        const SizedBox(height: 10),
        _TrendHistory(trend: trend),
        const SizedBox(height: AppSpacing.lg),
        AppAskBar(
          key: const ValueKey('trend-details-ask'),
          onDark: false,
          text: trendChatQuestion(trend, l10n),
          onAsk: () => context.push(
            AppRoutes.aiChat,
            extra: trendChatIntent(trend, l10n),
          ),
        ),
      ],
    );
  }
}

/// The points, newest first, one group per month.
class _TrendHistory extends StatelessWidget {
  const _TrendHistory({required this.trend});

  final Trend trend;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final indexed = [
      for (var i = 0; i < trend.points.length; i++)
        (index: i, point: trend.points[i]),
    ];
    final groups = groupByMonth(indexed, (e) => e.point.recordedDate);
    return Column(
      key: const ValueKey('trend-history'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (var g = 0; g < groups.length; g++) ...[
          if (g > 0) const SizedBox(height: 14),
          if (groups[g].month != null) ...[
            Padding(
              padding: const EdgeInsetsDirectional.only(start: 4, bottom: 8),
              child: Text(
                formatReportMonth(groups[g].month!, l10n.localeName),
                key: ValueKey('trend-history-month-$g'),
                style: AppTextStyles.caption,
              ),
            ),
          ],
          AppListGroup(
            children: [
              for (final entry in groups[g].items)
                _HistoryRow(
                  key: ValueKey('trend-history-row-${entry.index}'),
                  trend: trend,
                  point: entry.point,
                ),
            ],
          ),
        ],
      ],
    );
  }
}

class _HistoryRow extends StatelessWidget {
  const _HistoryRow({required this.trend, required this.point, super.key});

  final Trend trend;
  final TrendPoint point;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = l10n.localeName;
    final source = point.sourceType.trim().toUpperCase();
    final fromReport = source == trendSourceMedicalReport;
    final reportId = fromReport && point.sourceId?.trim().isNotEmpty == true
        ? point.sourceId!.trim()
        : null;
    final (icon, sourceLabel) = switch (source) {
      trendSourceMedicalReport => (
        Icons.description_outlined,
        l10n.trendSourceReport,
      ),
      trendSourceSensorReading => (
        Icons.watch_outlined,
        l10n.trendsFromWearable,
      ),
      _ => (Icons.favorite_outline_rounded, l10n.heartHealthScore),
    };
    final flagged =
        point.flag?.trim().isNotEmpty == true &&
        AppStatusChip.toneForFlag(point.flag) != AppStatusTone.normal;

    return AppListRow(
      onTap: reportId == null
          ? null
          : () => context.push(AppRoutes.reportDetails(reportId)),
      leading: AppIconTile(icon: icon, size: 40),
      title: Text(
        trendDate(point.recordedDate, locale, withYear: true),
        style: AppTextStyles.label,
      ),
      subtitle: Padding(
        padding: const EdgeInsets.only(top: 2),
        child: Text(sourceLabel, style: AppTextStyles.caption),
      ),
      trailing: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Column(
            crossAxisAlignment: CrossAxisAlignment.end,
            mainAxisSize: MainAxisSize.min,
            children: [
              BidiValueUnit(
                value: trendPointNumber(point, trend, locale),
                unit: trendPointUnit(point, trend),
                valueStyle: AppTextStyles.metricS.copyWith(
                  color: reportValueColor(point.flag),
                ),
                unitStyle: AppTextStyles.unit,
              ),
              if (flagged) ...[
                const SizedBox(height: 4),
                AppStatusChip.fromFlag(point.flag, dense: true),
              ],
            ],
          ),
          if (reportId != null) ...[
            const SizedBox(width: 6),
            // Mirrored in RTL: points toward the end edge.
            const Icon(
              Icons.chevron_right_rounded,
              size: 20,
              color: AppColors.textTertiary,
            ),
          ],
        ],
      ),
    );
  }
}

class _DetailsSkeleton extends StatelessWidget {
  const _DetailsSkeleton();

  @override
  Widget build(BuildContext context) {
    return const Column(
      key: ValueKey('trend-details-skeleton'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSkeleton.box(
          width: double.infinity,
          height: 150,
          radius: AppRadius.xl,
        ),
        SizedBox(height: AppSpacing.sectionGap),
        AppSkeleton.box(
          width: double.infinity,
          height: 260,
          radius: AppRadius.lg,
        ),
        SizedBox(height: AppSpacing.sectionGap),
        AppSkeleton.box(
          width: double.infinity,
          height: 180,
          radius: AppRadius.lg,
        ),
      ],
    );
  }
}
