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
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_list_group.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_segmented_tabs.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../../dashboard/presentation/widgets/dashboard_formatting.dart';
import '../../data/models/trends_response.dart';
import '../providers/trends_providers.dart';
import '../trend_presentation.dart';
import '../widgets/trend_card.dart';
import '../widgets/trend_highlight_card.dart';

/// Which trends the Trends screen lists.
enum TrendsTab { all, lab, wearable }

/// Lab rows shown before "Show {n} more".
const trendsLabPreviewCount = 6;

class TrendsPage extends ConsumerWidget {
  const TrendsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final provider = trendsControllerProvider(
      ref.watch(trendsUserIdProvider) ?? '',
    );
    final response = ref.watch(provider);
    final data = response.asData?.value;

    return RouteLifecycleListener(
      // Reopened with cached trends: show them and refresh in the background.
      onInitialVisible: data != null
          ? () => unawaited(ref.read(provider.notifier).refresh())
          : null,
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
                child: RefreshIndicator(
                  onRefresh: () => ref.read(provider.notifier).refresh(),
                  child: ListView(
                    key: const ValueKey('trends-list'),
                    physics: const AlwaysScrollableScrollPhysics(),
                    padding: EdgeInsets.fromLTRB(
                      AppSpacing.screenPadding,
                      AppSpacing.md,
                      AppSpacing.screenPadding,
                      DashboardBottomNavigation.scrollClearance(context),
                    ),
                    children: [
                      TrendsHeader(generatedAt: data?.generatedAt),
                      const SizedBox(height: AppSpacing.sectionGap),
                      if (data != null)
                        _TrendsContent(data: data)
                      else if (response.hasError)
                        AppErrorState(
                          key: const ValueKey('trends-error'),
                          title: l10n.trendUnableToLoad,
                          icon: Icons.cloud_off_rounded,
                          onRetry: () => ref.read(provider.notifier).refresh(),
                        )
                      else
                        const TrendsSkeleton(),
                    ],
                  ),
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

/// Back button, the muted "updated" time, the title and the one-line
/// explanation of the screen.
class TrendsHeader extends StatelessWidget {
  const TrendsHeader({this.generatedAt, this.now, super.key});

  final DateTime? generatedAt;

  /// Clock override for tests.
  final DateTime? now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final generated = generatedAt?.toLocal();
    return AppPageHeader(
      fallbackRoute: AppRoutes.dashboard,
      largeTitle: l10n.trends,
      subtitle: l10n.trendsExplainer,
      trailing: generated == null
          ? null
          : Text(
              l10n.trendsUpdatedAt(
                bidiIsolate(
                  dashboardRelativeTime(generated, now ?? DateTime.now(), l10n),
                ),
              ),
              key: const ValueKey('trends-updated'),
              style: AppTextStyles.caption,
            ),
    );
  }
}

class _TrendsContent extends StatefulWidget {
  const _TrendsContent({required this.data});

  final GetTrendsResponse data;

  @override
  State<_TrendsContent> createState() => _TrendsContentState();
}

class _TrendsContentState extends State<_TrendsContent> {
  TrendsTab _tab = TrendsTab.all;
  bool _showAllLab = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final lab = widget.data.biomarkerTrends;
    final wearable = widget.data.sensorTrends;

    if (lab.isEmpty && wearable.isEmpty) {
      return AppEmptyState(
        key: const ValueKey('trends-empty'),
        title: l10n.trendNoTrendsYet,
        message: l10n.trendEmptyExplanation,
        icon: Icons.show_chart_rounded,
        actionLabel: l10n.uploadReport,
        actionIcon: Icons.upload_rounded,
        onAction: () => context.push(AppRoutes.reportsUpload),
      );
    }

    // Tabs only when both groups exist; a group without trends has no tab.
    final tabs = lab.isNotEmpty && wearable.isNotEmpty
        ? const [TrendsTab.all, TrendsTab.lab, TrendsTab.wearable]
        : const <TrendsTab>[];
    final tab = tabs.contains(_tab) ? _tab : TrendsTab.all;
    final showLab = tab != TrendsTab.wearable && lab.isNotEmpty;
    final showWearable = tab != TrendsTab.lab && wearable.isNotEmpty;
    final highlight = showLab ? trendHighlight(lab) : null;
    final visible = [if (showLab) ...lab, if (showWearable) ...wearable];
    final anyUnknown = visible.any(
      (t) => t.direction == TrendDirection.unknown,
    );

    final children = <Widget>[
      if (tabs.isNotEmpty)
        AppSegmentedTabs(
          key: const ValueKey('trends-tabs'),
          labels: [
            for (final t in tabs)
              switch (t) {
                TrendsTab.all => l10n.reportTabAll(
                  lab.length + wearable.length,
                ),
                TrendsTab.lab => l10n.trendsTabLab(lab.length),
                TrendsTab.wearable => l10n.trendsTabWearable(wearable.length),
              },
          ],
          selectedIndex: tabs.indexOf(tab),
          onChanged: (index) => setState(() => _tab = tabs[index]),
        ),
      if (highlight != null) TrendHighlightCard(trend: highlight),
      if (showWearable)
        _WearableSection(
          trends: wearable,
          last7Days: trendsCoverLast7Days(wearable, widget.data.generatedAt),
        ),
      if (showLab)
        _LabSection(
          trends: lab,
          expanded: _showAllLab,
          onExpand: () => setState(() => _showAllLab = true),
        ),
      if (anyUnknown)
        AppInfoNote(
          key: const ValueKey('trends-unknown-note'),
          text: l10n.trendsNotEnoughNote,
        ),
    ];

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (var i = 0; i < children.length; i++) ...[
          if (i > 0) const SizedBox(height: AppSpacing.sectionGap),
          children[i],
        ],
      ],
    );
  }
}

class _WearableSection extends StatelessWidget {
  const _WearableSection({required this.trends, required this.last7Days});

  final List<Trend> trends;
  final bool last7Days;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const gap = 10.0;
    return Column(
      key: const ValueKey('trends-wearable-section'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(
          title: l10n.trendsFromWearable,
          trailingText: last7Days ? l10n.trendsLast7Days : null,
        ),
        const SizedBox(height: gap),
        for (var i = 0; i < trends.length; i += 2) ...[
          if (i > 0) const SizedBox(height: gap),
          IntrinsicHeight(
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Expanded(child: TrendWearableCard(trend: trends[i])),
                const SizedBox(width: gap),
                Expanded(
                  child: i + 1 < trends.length
                      ? TrendWearableCard(trend: trends[i + 1])
                      : const SizedBox.shrink(),
                ),
              ],
            ),
          ),
        ],
      ],
    );
  }
}

class _LabSection extends StatelessWidget {
  const _LabSection({
    required this.trends,
    required this.expanded,
    required this.onExpand,
  });

  final List<Trend> trends;
  final bool expanded;
  final VoidCallback onExpand;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final hidden = expanded
        ? 0
        : (trends.length - trendsLabPreviewCount).clamp(0, trends.length);
    final shown = trends.take(trends.length - hidden);
    return Column(
      key: const ValueKey('trends-lab-section'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(
          title: l10n.trendsFromLab,
          trailingText: l10n.trendsMarkerCount(trends.length),
        ),
        const SizedBox(height: 10),
        AppListGroup(
          children: [
            for (final trend in shown) TrendLabRow(trend: trend),
            if (hidden > 0)
              InkWell(
                key: const ValueKey('trends-show-more'),
                onTap: onExpand,
                child: Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: AppSpacing.md,
                    vertical: 12,
                  ),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.center,
                    children: [
                      Text(
                        l10n.trendsShowMore(hidden),
                        style: AppTextStyles.label.copyWith(
                          color: AppColors.brand,
                        ),
                      ),
                      const SizedBox(width: 6),
                      const Icon(
                        Icons.expand_more_rounded,
                        size: 18,
                        color: AppColors.brand,
                      ),
                    ],
                  ),
                ),
              ),
          ],
        ),
      ],
    );
  }
}

/// Loading placeholder: hero block, two wearable cards, four list rows.
class TrendsSkeleton extends StatelessWidget {
  const TrendsSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    return Column(
      key: const ValueKey('trends-skeleton'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const AppSkeleton.box(
          width: double.infinity,
          height: 280,
          radius: AppRadius.xl,
        ),
        const SizedBox(height: AppSpacing.sectionGap),
        const Row(
          children: [
            Expanded(
              child: AppSkeleton.box(
                width: double.infinity,
                height: 170,
                radius: AppRadius.lg,
              ),
            ),
            SizedBox(width: 10),
            Expanded(
              child: AppSkeleton.box(
                width: double.infinity,
                height: 170,
                radius: AppRadius.lg,
              ),
            ),
          ],
        ),
        const SizedBox(height: AppSpacing.sectionGap),
        AppListGroup(
          children: [
            for (var i = 0; i < 4; i++)
              const Padding(
                padding: EdgeInsets.symmetric(
                  horizontal: AppSpacing.md,
                  vertical: 16,
                ),
                child: Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          AppSkeleton.line(width: 140),
                          SizedBox(height: 8),
                          AppSkeleton.line(width: 90, height: 10),
                        ],
                      ),
                    ),
                    SizedBox(width: 12),
                    AppSkeleton.box(
                      width: 76,
                      height: 28,
                      radius: AppRadius.xs,
                    ),
                    SizedBox(width: 12),
                    AppSkeleton.line(width: 44),
                  ],
                ),
              ),
          ],
        ),
      ],
    );
  }
}
