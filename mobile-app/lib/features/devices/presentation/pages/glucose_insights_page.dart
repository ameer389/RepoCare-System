import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../controllers/glucose_comparison_controller.dart';
import '../providers/glucose_data_providers.dart';
import '../providers/glucose_meal_providers.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/devices_header.dart';
import '../widgets/glucose_meals_tab.dart';
import '../widgets/glucose_overview_tab.dart';
import '../widgets/glucose_trends_tab.dart';

// Glucose Insights: three views of the same stored data (Overview, Trends,
// Meals) with Data Sources as a secondary screen. One scrolling list per view,
// no nested scrolling. The selected view is kept while details are open.
class GlucoseInsightsPage extends ConsumerWidget {
  const GlucoseInsightsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final tab = ref.watch(glucoseInsightsTabProvider);
    final nightscout = ref.read(nightscoutControllerProvider.notifier);

    // Back from a detail screen: only what can change there. The views keep
    // their periods and sources; imports and syncs refresh their own data.
    void refreshVisible() {
      unawaited(nightscout.refresh());
      ref.invalidate(mealPromptsProvider);
    }

    Future<void> refreshAll() async {
      ref.invalidate(glucoseSourcesProvider);
      ref.invalidate(mealPromptsProvider);
      ref.invalidate(mealLogsProvider);
      await Future.wait([
        nightscout.refresh(),
        ref.read(glucoseHistoryControllerProvider.notifier).reload(),
      ]);
    }

    return RouteLifecycleListener(
      onVisibleAgain: refreshVisible,
      onResumed: refreshVisible,
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                child: RefreshIndicator(
                  onRefresh: refreshAll,
                  child: ListView(
                    key: const ValueKey('glucose-insights'),
                    padding: devicesPagePadding,
                    children: [
                      DevicesHeader(
                        title: l10n.glucoseInsightsTitle,
                        onBack: () => context.canPop()
                            ? context.pop()
                            : context.go(AppRoutes.devices),
                        trailing: IconButton(
                          key: const ValueKey('glucose-data-sources-open'),
                          tooltip: l10n.glucoseDataSourcesTitle,
                          onPressed: () => context.push(
                            AppRoutes.devicesGlucoseInsightsSources,
                          ),
                          icon: const Icon(Icons.sensors_rounded),
                          color: Colors.white,
                        ),
                      ),
                      const SizedBox(height: AppSpacing.md),
                      GlucoseInsightsTabs(selected: tab),
                      const SizedBox(height: AppSpacing.md),
                      switch (tab) {
                        GlucoseInsightsTab.overview =>
                          const GlucoseOverviewTab(),
                        GlucoseInsightsTab.trends => const GlucoseTrendsTab(),
                        GlucoseInsightsTab.meals => const GlucoseMealsTab(),
                      },
                    ],
                  ),
                ),
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.lg,
              end: AppSpacing.lg,
              bottom: MediaQuery.paddingOf(context).bottom + AppSpacing.md,
              child: const DashboardBottomNavigation(
                activeTab: DashboardBottomNavTab.devices,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

// The in-feature view selector (not a global navigation bar).
class GlucoseInsightsTabs extends ConsumerWidget {
  const GlucoseInsightsTabs({required this.selected, super.key});

  final GlucoseInsightsTab selected;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return SegmentedButton<GlucoseInsightsTab>(
      key: const ValueKey('glucose-insights-tabs'),
      showSelectedIcon: false,
      expandedInsets: EdgeInsets.zero,
      segments: [
        for (final (tab, label) in [
          (GlucoseInsightsTab.overview, l10n.glucoseTabOverview),
          (GlucoseInsightsTab.trends, l10n.glucoseTabTrends),
          (GlucoseInsightsTab.meals, l10n.glucoseTabMeals),
        ])
          ButtonSegment(
            value: tab,
            label: Text(
              label,
              key: ValueKey('glucose-tab-${tab.name}'),
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
            ),
          ),
      ],
      selected: {selected},
      onSelectionChanged: (value) =>
          ref.read(glucoseInsightsTabProvider.notifier).select(value.first),
    );
  }
}
