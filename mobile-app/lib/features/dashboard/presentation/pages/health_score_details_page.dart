import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_hero_card.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_list_group.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_score_rings.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../core/widgets/app_sparkline.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../reports/presentation/report_formatting.dart';
import '../../../reports/presentation/report_presentation.dart';
import '../../../trends/data/models/trends_response.dart';
import '../../../trends/presentation/providers/trends_providers.dart';
import '../../../trends/presentation/trend_presentation.dart';
import '../../../trends/presentation/widgets/trend_display_format.dart';
import '../../data/models/health_summary_model.dart';
import '../providers/dashboard_providers.dart';
import '../widgets/dashboard_bottom_navigation.dart';
import '../widgets/dashboard_score_hero.dart';
import '../widgets/health_score_presentation.dart';

class HealthScoreDetailsPage extends ConsumerWidget {
  const HealthScoreDetailsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final state = ref.watch(dashboardControllerProvider);
    final l10n = AppLocalizations.of(context);
    // Score history is read-only and optional: while loading or on failure
    // the card is simply not shown.
    final trendsUserId = ref.watch(trendsUserIdProvider);
    final scoreTrend = trendsUserId == null
        ? null
        : ref
              .watch(trendsControllerProvider(trendsUserId))
              .asData
              ?.value
              .healthScoreTrend;

    final header = AppPageHeader(
      title: l10n.heartHealthScore,
      fallbackRoute: AppRoutes.dashboard,
    );
    final padding = EdgeInsets.fromLTRB(
      AppSpacing.screenPadding,
      AppSpacing.md,
      AppSpacing.screenPadding,
      DashboardBottomNavigation.scrollClearance(context),
    );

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
                bottom: false,
                child: state.hasValue
                    ? RefreshIndicator(
                        onRefresh: () => ref
                            .read(dashboardControllerProvider.notifier)
                            .refresh(),
                        child: ListView(
                          key: const ValueKey('health-score-list'),
                          physics: const AlwaysScrollableScrollPhysics(),
                          padding: padding,
                          children: [
                            header,
                            const SizedBox(height: AppSpacing.sectionGap),
                            HealthScoreDetailsContent(
                              summary: state.requireValue.healthSummary,
                              scoreTrend: scoreTrend,
                            ),
                          ],
                        ),
                      )
                    : ListView(
                        padding: padding,
                        children: [
                          header,
                          const SizedBox(height: AppSpacing.sectionGap),
                          if (state.hasError)
                            AppErrorState(
                              key: const ValueKey('health-score-error'),
                              title: l10n.heartScoreError,
                              icon: Icons.cloud_off_rounded,
                              onRetry: () => ref
                                  .read(dashboardControllerProvider.notifier)
                                  .retry(),
                            )
                          else
                            const _HealthScoreSkeleton(),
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

/// What is my score → what pulled it down → what can I open to learn more.
class HealthScoreDetailsContent extends StatelessWidget {
  const HealthScoreDetailsContent({
    required this.summary,
    this.scoreTrend,
    super.key,
  });

  final HealthSummaryModel summary;

  /// The Trends API's health score trend; its card shows with ≥ 2 points.
  final Trend? scoreTrend;

  /// Size of the hero rings.
  static const double ringSize = 180;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = scoreTrend;
    final showSummary =
        summary.latestSummary.trim().isNotEmpty &&
        backendTextMatchesLocale(summary.latestSummary, l10n.localeName);

    final sections = <Widget>[
      _ScoreHero(summary: summary),
      if (history != null && history.points.length >= 2)
        _ScoreHistoryCard(trend: history),
      _Breakdown(basis: summary.scoreBasis),
      if (summary.attentionItems.isNotEmpty)
        _AttentionList(items: summary.attentionItems),
      if (showSummary)
        Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            AppSectionHeader(title: l10n.heartScoreLatestSummary),
            const SizedBox(height: 10),
            AppCard(
              key: const ValueKey('health-score-latest-summary'),
              child: Text(
                summary.latestSummary.trim(),
                textDirection: bidiContentDirection(
                  summary.latestSummary,
                  fallback: Directionality.of(context),
                ),
                style: AppTextStyles.bodyLong,
              ),
            ),
          ],
        ),
      AppInfoNote(
        key: const ValueKey('health-score-disclaimer'),
        text: l10n.heartScoreDisclaimer,
      ),
    ];

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (var i = 0; i < sections.length; i++) ...[
          if (i > 0) const SizedBox(height: AppSpacing.lg),
          sections[i],
        ],
      ],
    );
  }
}

class _ScoreHero extends StatelessWidget {
  const _ScoreHero({required this.summary});

  final HealthSummaryModel summary;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final components = dashboardScoreComponents(summary.scoreBasis);
    return AppHeroCard(
      key: const ValueKey('health-score-hero'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          LayoutBuilder(
            builder: (context, constraints) => Center(
              child: AppScoreRings(
                key: const ValueKey('health-score-rings'),
                rings: [
                  for (final c in components)
                    AppScoreRing(fraction: c.fraction, color: c.color),
                ],
                score: summary.healthScore,
                size: math.min(
                  HealthScoreDetailsContent.ringSize,
                  constraints.maxWidth * 0.6,
                ),
              ),
            ),
          ),
          const SizedBox(height: 14),
          // The overall status only accompanies a score; without one the
          // block says why and what to provide instead.
          if (summary.healthScore != null)
            Row(
              key: const ValueKey('health-score-status'),
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                const Icon(
                  Icons.info_outline_rounded,
                  size: 18,
                  color: AppColors.onDarkMuted,
                ),
                const SizedBox(width: 6),
                Flexible(
                  child: Text(
                    heartStatusLabel(l10n, summary.overallStatus),
                    textAlign: TextAlign.center,
                    style: AppTextStyles.label.copyWith(
                      color: AppColors.onDark,
                    ),
                  ),
                ),
              ],
            )
          else
            ScoreIncompleteExplanation(
              key: const ValueKey('health-score-incomplete'),
              basis: summary.scoreBasis,
            ),
        ],
      ),
    );
  }
}

class _ScoreHistoryCard extends StatelessWidget {
  const _ScoreHistoryCard({required this.trend});

  final Trend trend;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = l10n.localeName;
    final points = trend.points;
    final dateStyle = AppTextStyles.micro.copyWith(
      color: AppColors.textSecondary,
    );
    return AppCard(
      key: const ValueKey('health-score-history'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  l10n.heartScoreHistoryTitle,
                  style: AppTextStyles.cardTitle,
                ),
              ),
              BidiValueUnit(
                value: trendValue(points.last.value, locale),
                valueStyle: AppTextStyles.metricS,
              ),
            ],
          ),
          const SizedBox(height: 12),
          ExcludeSemantics(
            child: AppSparkline(
              values: trendValues(trend),
              color: AppColors.brand,
              fill: true,
              height: 44,
            ),
          ),
          const SizedBox(height: 6),
          Directionality(
            textDirection: TextDirection.ltr,
            child: Row(
              children: [
                Expanded(
                  child: Text(
                    trendDate(points.first.recordedDate, locale),
                    style: dateStyle,
                  ),
                ),
                Text(
                  trendDate(points.last.recordedDate, locale),
                  style: dateStyle,
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _Breakdown extends StatelessWidget {
  const _Breakdown({required this.basis});

  final List<ScoreBasisItemModel> basis;

  /// [basis] in ring order (BMI, lipids, glucose), unknown components last.
  static List<ScoreBasisItemModel> ordered(List<ScoreBasisItemModel> basis) {
    int rank(ScoreBasisItemModel item) {
      final code = item.component.trim().toUpperCase();
      final index = dashboardScoreComponentOrder.indexWhere(
        (entry) => entry.$1 == code,
      );
      return index < 0 ? dashboardScoreComponentOrder.length : index;
    }

    final indexed = [for (var i = 0; i < basis.length; i++) (i, basis[i])];
    indexed.sort((a, b) {
      final byRank = rank(a.$2).compareTo(rank(b.$2));
      return byRank != 0 ? byRank : a.$1.compareTo(b.$1);
    });
    return [for (final entry in indexed) entry.$2];
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      key: const ValueKey('health-score-breakdown'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(title: l10n.heartScoreBreakdown),
        const SizedBox(height: 10),
        if (basis.isEmpty)
          AppCard(
            child: Text(
              l10n.heartScoreMissingInformation,
              style: AppTextStyles.bodySmall,
            ),
          )
        else
          for (final (i, item) in ordered(basis).indexed) ...[
            if (i > 0) const SizedBox(height: 10),
            _FactorCard(item: item),
          ],
      ],
    );
  }
}

class _FactorCard extends StatelessWidget {
  const _FactorCard({required this.item});

  final ScoreBasisItemModel item;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final code = item.component.trim().toUpperCase();
    final color =
        dashboardScoreComponentOrder
            .where((entry) => entry.$1 == code)
            .firstOrNull
            ?.$2 ??
        AppColors.neutralMark;
    final status = item.status.trim().toUpperCase();
    final points = status == 'USED' ? item.points : null;
    final pointsText = points == null ? null : heartScorePointsText(points);
    final chip = switch (status) {
      'USED' => AppStatusChip.info(label: l10n.heartScoreUsed, dense: true),
      'UNAVAILABLE' => AppStatusChip.neutral(
        label: l10n.heartScoreComponentUnavailable,
        dense: true,
      ),
      _ => AppStatusChip.neutral(
        label: l10n.heartScoreMissingInformation,
        dense: true,
      ),
    };
    final sentence = pointsText != null
        ? l10n.heartScoreContributes(bidiLtrIsolate(pointsText))
        : heartUnavailableSentence(l10n, code, item.reason);

    return AppCard(
      key: ValueKey('health-score-factor-$code'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Container(
                width: 8,
                height: 8,
                decoration: BoxDecoration(color: color, shape: BoxShape.circle),
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  heartComponentLabel(l10n, item.component),
                  style: AppTextStyles.cardTitle.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
              const SizedBox(width: 8),
              chip,
            ],
          ),
          const SizedBox(height: 12),
          Row(
            children: [
              Expanded(
                child: ClipRRect(
                  key: ValueKey('health-score-bar-$code'),
                  borderRadius: BorderRadius.circular(AppRadius.pill),
                  child: Container(
                    height: 8,
                    color: AppColors.segmentedTrack,
                    alignment: AlignmentDirectional.centerStart,
                    child: FractionallySizedBox(
                      widthFactor: points == null
                          ? 0
                          : (points / 100).clamp(0.0, 1.0).toDouble(),
                      heightFactor: 1,
                      child: ColoredBox(color: color),
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 12),
              Text(
                pointsText ?? '—',
                key: ValueKey('health-score-points-$code'),
                style: AppTextStyles.metricS,
              ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            sentence,
            key: ValueKey('health-score-sentence-$code'),
            maxLines: 2,
            overflow: TextOverflow.ellipsis,
            style: AppTextStyles.caption,
          ),
          _SourceLine(item: item),
        ],
      ),
    );
  }
}

/// "From a report · {date}" / "From your profile" and the matching action;
/// for an unavailable factor without a source, the action that can fix it.
class _SourceLine extends StatelessWidget {
  const _SourceLine({required this.item});

  final ScoreBasisItemModel item;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final source = item.sourceType?.trim().toUpperCase();
    final reportId = item.sourceReportId?.trim();
    final reportDate = item.reportDate?.trim();
    final reason = item.reason?.trim().toUpperCase();

    final String? label = switch (source) {
      'PROFILE' => l10n.heartScoreFromProfile,
      'MEDICAL_REPORT' =>
        reportDate == null || reportDate.isEmpty
            ? l10n.heartScoreFromReportNoDate
            : l10n.heartScoreFromReport(
                bidiIsolate(formatReportDate(reportDate, l10n.localeName)),
              ),
      _ => null,
    };
    // A factor missing because of profile data gets the hero's action
    // (complete the profile); an included profile factor opens the profile.
    final missingProfileData =
        item.points == null && reason == 'MISSING_PROFILE_DATA';
    final (String, VoidCallback)? action = switch (source) {
      _ when missingProfileData => (
        l10n.heartScoreCompleteProfileAction,
        () => context.push(AppRoutes.profileEdit),
      ),
      'PROFILE' => (
        l10n.heartScoreViewProfile,
        () => context.push(AppRoutes.profile),
      ),
      'MEDICAL_REPORT' when reportId != null && reportId.isNotEmpty => (
        l10n.viewReport,
        () => context.push(
          AppRoutes.reportDetails(Uri.encodeComponent(reportId)),
        ),
      ),
      _ when reason == 'NO_RECENT_RESULT' => (
        l10n.uploadReport,
        () => context.push(AppRoutes.reportsUpload),
      ),
      _ => null,
    };
    if (label == null && action == null) return const SizedBox.shrink();

    return Padding(
      padding: const EdgeInsets.only(top: 8),
      child: Row(
        children: [
          if (label != null) ...[
            Icon(
              source == 'PROFILE'
                  ? Icons.person_outline_rounded
                  : Icons.description_outlined,
              size: 15,
              color: AppColors.textTertiary,
            ),
            const SizedBox(width: 6),
          ],
          Expanded(
            child: label == null
                ? const SizedBox.shrink()
                : Text(
                    label,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: AppTextStyles.micro,
                  ),
          ),
          if (action != null)
            Flexible(
              child: TextButton(
                key: ValueKey(
                  'health-score-action-${item.component.trim().toUpperCase()}',
                ),
                onPressed: action.$2,
                style: TextButton.styleFrom(
                  foregroundColor: AppColors.brand,
                  padding: const EdgeInsets.symmetric(horizontal: 8),
                  minimumSize: const Size(44, 36),
                  tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                  textStyle: AppTextStyles.label,
                ),
                child: Text(
                  action.$1,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
            ),
        ],
      ),
    );
  }
}

class _AttentionList extends StatelessWidget {
  const _AttentionList({required this.items});

  final List<AttentionItemModel> items;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      key: const ValueKey('health-score-attention'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(title: l10n.heartScoreAttentionItems),
        const SizedBox(height: 10),
        AppListGroup(
          children: [
            for (final (i, item) in items.indexed)
              _AttentionRow(
                key: ValueKey('health-score-attention-$i'),
                item: item,
              ),
          ],
        ),
      ],
    );
  }
}

class _AttentionRow extends StatelessWidget {
  const _AttentionRow({required this.item, super.key});

  final AttentionItemModel item;

  static const _chevron = Icon(
    // Mirrored in RTL: points toward the end edge.
    Icons.chevron_right_rounded,
    size: 20,
    color: AppColors.textTertiary,
  );

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final type = item.type.trim().toUpperCase();
    if (type == 'PROFILE_BMI') {
      return AppListRow(
        onTap: () => context.push(AppRoutes.profile),
        leading: const AppIconTile(
          icon: Icons.person_outline_rounded,
          size: 40,
        ),
        title: Text(l10n.heartScoreBmi, style: AppTextStyles.itemTitle),
        subtitle: Text(
          l10n.heartScoreViewProfile,
          style: AppTextStyles.caption,
        ),
        trailing: _chevron,
      );
    }
    if (type != 'MEDICAL_REPORT') {
      return AppListRow(
        leading: const AppIconTile(
          icon: Icons.layers_outlined,
          size: 40,
          color: AppColors.textSecondary,
          tint: AppColors.neutralTint,
        ),
        title: Text(
          l10n.heartScoreEvidenceUnavailable,
          style: AppTextStyles.itemTitle,
        ),
      );
    }

    final panel = item.panel?.trim() ?? '';
    final identity = reportPanelIdentity(panel);
    final reportId = item.sourceReportId?.trim();
    final date = item.reportDate?.trim();
    final count = item.count;
    final details = [
      if (count != null) l10n.heartScoreAttentionResults(count),
      if (date != null && date.isNotEmpty)
        bidiIsolate(formatReportDate(date, l10n.localeName)),
    ].join(' · ');
    final canOpen = reportId != null && reportId.isNotEmpty;

    return AppListRow(
      onTap: canOpen
          ? () => context.push(
              AppRoutes.reportDetails(Uri.encodeComponent(reportId)),
            )
          : null,
      leading: AppIconTile(
        icon: identity.icon,
        color: identity.color,
        tint: identity.tint,
        size: 40,
      ),
      title: Text(
        panel.isEmpty
            ? l10n.heartScoreReportAttention
            : reportPanelLabel(panel, l10n),
        maxLines: 1,
        overflow: TextOverflow.ellipsis,
        style: AppTextStyles.itemTitle,
      ),
      subtitle: details.isEmpty
          ? null
          : Text(details, style: AppTextStyles.caption),
      trailing: canOpen ? _chevron : null,
    );
  }
}

class _HealthScoreSkeleton extends StatelessWidget {
  const _HealthScoreSkeleton();

  @override
  Widget build(BuildContext context) {
    return const Column(
      key: ValueKey('health-score-skeleton'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSkeleton.box(
          width: double.infinity,
          height: 280,
          radius: AppRadius.hero,
          color: AppColors.navy,
        ),
        SizedBox(height: AppSpacing.lg),
        AppSkeleton.line(width: 140),
        SizedBox(height: 10),
        AppSkeleton.box(
          width: double.infinity,
          height: 120,
          radius: AppRadius.lg,
        ),
        SizedBox(height: 10),
        AppSkeleton.box(
          width: double.infinity,
          height: 120,
          radius: AppRadius.lg,
        ),
      ],
    );
  }
}
