import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/health_summary_model.dart';
import '../providers/dashboard_providers.dart';
import '../widgets/dashboard_bottom_navigation.dart';
import '../widgets/health_score_presentation.dart';

class HealthScoreDetailsPage extends ConsumerWidget {
  const HealthScoreDetailsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final state = ref.watch(dashboardControllerProvider);
    final l10n = AppLocalizations.of(context);
    return RouteLifecycleListener(
      onVisibleAgain: () =>
          unawaited(ref.read(dashboardControllerProvider.notifier).refresh()),
      onResumed: () =>
          unawaited(ref.read(dashboardControllerProvider.notifier).refresh()),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                child: Column(
                  children: [
                    Padding(
                      padding: const EdgeInsets.all(AppSpacing.md),
                      child: _Header(title: l10n.heartHealthScore),
                    ),
                    Expanded(
                      child: state.hasValue
                          ? RefreshIndicator(
                              onRefresh: () => ref
                                  .read(dashboardControllerProvider.notifier)
                                  .refresh(),
                              child: ListView(
                                padding: const EdgeInsets.fromLTRB(
                                  AppSpacing.md,
                                  0,
                                  AppSpacing.md,
                                  130,
                                ),
                                children: [
                                  HealthScoreDetailsContent(
                                    summary: state.requireValue.healthSummary,
                                  ),
                                ],
                              ),
                            )
                          : state.hasError
                          ? Center(
                              child: Column(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  Text(l10n.heartScoreError),
                                  TextButton(
                                    onPressed: () => ref
                                        .read(
                                          dashboardControllerProvider.notifier,
                                        )
                                        .retry(),
                                    child: Text(l10n.retry),
                                  ),
                                ],
                              ),
                            )
                          : const Center(child: CircularProgressIndicator()),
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

class _Header extends StatelessWidget {
  const _Header({required this.title});
  final String title;
  @override
  Widget build(BuildContext context) => Container(
    decoration: BoxDecoration(
      gradient: const LinearGradient(colors: [AppColors.sky, AppColors.blue]),
      borderRadius: BorderRadius.circular(29),
      boxShadow: AppShadows.card,
    ),
    child: Row(
      children: [
        IconButton(
          onPressed: () => context.canPop()
              ? context.pop()
              : context.go(AppRoutes.dashboard),
          tooltip: AppLocalizations.of(context).backTooltip,
          icon: Icon(
            Directionality.of(context) == TextDirection.rtl
                ? Icons.arrow_forward_ios_rounded
                : Icons.arrow_back_ios_new_rounded,
            color: Colors.white,
          ),
        ),
        Expanded(
          child: Padding(
            padding: const EdgeInsetsDirectional.only(end: AppSpacing.md),
            child: Text(
              title,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
        ),
      ],
    ),
  );
}

class HealthScoreDetailsContent extends StatelessWidget {
  const HealthScoreDetailsContent({required this.summary, super.key});
  final HealthSummaryModel summary;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final components = summary.scoreBasis;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Container(
          padding: const EdgeInsets.all(AppSpacing.lg),
          decoration: BoxDecoration(
            gradient: const LinearGradient(
              colors: [AppColors.blue, Color(0xFF3CB6C5)],
            ),
            borderRadius: BorderRadius.circular(24),
            boxShadow: AppShadows.card,
          ),
          child: Column(
            children: [
              HealthScoreRing(score: summary.healthScore),
              const SizedBox(height: AppSpacing.md),
              Text(
                l10n.heartScoreScope,
                textAlign: TextAlign.center,
                style: Theme.of(
                  context,
                ).textTheme.bodyMedium?.copyWith(color: Colors.white),
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        AppCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                l10n.heartScoreOverallStatus,
                style: Theme.of(context).textTheme.titleMedium,
              ),
              const SizedBox(height: AppSpacing.xs),
              Row(
                children: [
                  const Icon(Icons.info_outline_rounded, color: AppColors.blue),
                  const SizedBox(width: AppSpacing.sm),
                  Expanded(
                    child: Text(
                      heartStatusLabel(l10n, summary.overallStatus),
                      style: Theme.of(context).textTheme.bodyLarge?.copyWith(
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        Text(
          l10n.heartScoreBreakdown,
          style: Theme.of(context).textTheme.titleLarge,
        ),
        const SizedBox(height: AppSpacing.sm),
        if (components.isEmpty)
          AppCard(child: Text(l10n.heartScoreMissingInformation))
        else
          for (final component in components) ...[
            _ComponentCard(component: component),
            const SizedBox(height: AppSpacing.sm),
          ],
        if (summary.overallStatus.toUpperCase() == 'ATTENTION' &&
            summary.attentionItems.isNotEmpty) ...[
          const SizedBox(height: AppSpacing.md),
          Text(
            l10n.heartScoreAttentionItems,
            style: Theme.of(context).textTheme.titleLarge,
          ),
          const SizedBox(height: AppSpacing.sm),
          for (final item in summary.attentionItems) ...[
            _AttentionCard(item: item),
            const SizedBox(height: AppSpacing.sm),
          ],
        ],
        if (summary.latestSummary.trim().isNotEmpty) ...[
          const SizedBox(height: AppSpacing.md),
          Text(
            l10n.heartScoreLatestSummary,
            style: Theme.of(context).textTheme.titleLarge,
          ),
          const SizedBox(height: AppSpacing.sm),
          AppCard(
            child: Directionality(
              textDirection: TextDirection.ltr,
              child: Text(summary.latestSummary, textAlign: TextAlign.start),
            ),
          ),
        ],
        const SizedBox(height: AppSpacing.lg),
        AppCard(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Icon(
                Icons.info_outline_rounded,
                color: AppColors.textSecondary,
              ),
              const SizedBox(width: AppSpacing.sm),
              Expanded(
                child: Text(
                  l10n.heartScoreDisclaimer,
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _ComponentCard extends StatelessWidget {
  const _ComponentCard({required this.component});
  final ScoreBasisItemModel component;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final used =
        component.status.toUpperCase() == 'USED' && component.points != null;
    final reportId = component.sourceReportId?.trim();
    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(
                Icons.favorite_outline_rounded,
                color: AppColors.blue,
                size: 20,
              ),
              const SizedBox(width: AppSpacing.sm),
              Expanded(
                child: Text(
                  heartComponentLabel(l10n, component.component),
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
              ),
              Text(
                used
                    ? l10n.heartScoreUsed
                    : l10n.heartScoreComponentUnavailable,
                style: Theme.of(context).textTheme.labelMedium?.copyWith(
                  color: AppColors.textSecondary,
                ),
              ),
            ],
          ),
          const SizedBox(height: AppSpacing.sm),
          if (used)
            Directionality(
              textDirection: TextDirection.ltr,
              child: Text(
                l10n.heartScorePoints(component.points.toString()),
                style: Theme.of(
                  context,
                ).textTheme.titleLarge?.copyWith(color: AppColors.blue),
              ),
            )
          else if (!used)
            Text(heartReasonLabel(l10n, component.reason)),
          if (component.sourceType == 'PROFILE') ...[
            const SizedBox(height: AppSpacing.sm),
            Text('${l10n.heartScoreSource}: ${l10n.heartScoreSourceProfile}'),
            TextButton(
              onPressed: () => context.push(AppRoutes.profile),
              child: Text(l10n.heartScoreViewProfile),
            ),
          ] else if (component.sourceType == 'MEDICAL_REPORT') ...[
            const SizedBox(height: AppSpacing.sm),
            Text('${l10n.heartScoreSource}: ${l10n.heartScoreSourceReport}'),
          ],
          if (component.reportDate?.trim().isNotEmpty == true)
            _ReportDate(date: component.reportDate!),
          if (reportId != null &&
              reportId.isNotEmpty &&
              component.sourceType == 'MEDICAL_REPORT')
            TextButton(
              onPressed: () => context.push(
                AppRoutes.reportDetails(Uri.encodeComponent(reportId)),
              ),
              child: Text(l10n.viewReport),
            ),
          if (component.reason == 'MISSING_PROFILE_DATA' &&
              component.sourceType != 'PROFILE')
            TextButton(
              onPressed: () => context.push(AppRoutes.profile),
              child: Text(l10n.heartScoreViewProfile),
            ),
          if (component.reason == 'NO_RECENT_RESULT')
            TextButton(
              onPressed: () => context.push(AppRoutes.reportsUpload),
              child: Text(l10n.uploadReport),
            ),
        ],
      ),
    );
  }
}

class _AttentionCard extends StatelessWidget {
  const _AttentionCard({required this.item});
  final AttentionItemModel item;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final reportId = item.sourceReportId?.trim();
    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            item.type == 'PROFILE_BMI'
                ? l10n.heartScoreBmi
                : l10n.heartScoreReportAttention,
            style: Theme.of(
              context,
            ).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w700),
          ),
          const SizedBox(height: AppSpacing.xs),
          if (item.type == 'PROFILE_BMI') ...[
            Text(l10n.heartScoreProfileAttention),
            TextButton(
              onPressed: () => context.push(AppRoutes.profile),
              child: Text(l10n.heartScoreViewProfile),
            ),
          ] else if (item.type == 'MEDICAL_REPORT') ...[
            if (item.panel?.trim().isNotEmpty == true)
              Directionality(
                textDirection: TextDirection.ltr,
                child: Text(item.panel!),
              ),
            if (item.count != null)
              Text(l10n.heartScoreResultCount(item.count!)),
            if (item.reportDate?.trim().isNotEmpty == true)
              _ReportDate(date: item.reportDate!),
            if (reportId != null && reportId.isNotEmpty)
              TextButton(
                onPressed: () => context.push(
                  AppRoutes.reportDetails(Uri.encodeComponent(reportId)),
                ),
                child: Text(l10n.viewReport),
              ),
          ] else
            Text(l10n.heartScoreEvidenceUnavailable),
        ],
      ),
    );
  }
}

class _ReportDate extends StatelessWidget {
  const _ReportDate({required this.date});
  final String date;

  @override
  Widget build(BuildContext context) => Wrap(
    spacing: AppSpacing.xs,
    children: [
      Text('${AppLocalizations.of(context).reportDate}:'),
      Directionality(textDirection: TextDirection.ltr, child: Text(date)),
    ],
  );
}
