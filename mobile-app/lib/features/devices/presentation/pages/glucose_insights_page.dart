import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_segmented_tabs.dart';
import '../../../../l10n/app_localizations.dart';
import '../controllers/glucose_comparison_controller.dart';
import '../providers/glucose_data_providers.dart';
import '../providers/glucose_meal_providers.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/device_detail_frame.dart';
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
    Future<void> refreshVisible() async {
      ref.invalidate(mealPromptsProvider);
      await nightscout.refresh();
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

    return DeviceDetailFrame(
      title: l10n.glucoseInsightsTitle,
      listKey: const ValueKey('glucose-insights'),
      onRefresh: refreshAll,
      onVisibleAgain: refreshVisible,
      headerTrailing: AppHeaderButton(
        key: const ValueKey('glucose-data-sources-open'),
        icon: Icons.sensors_rounded,
        semanticLabel: l10n.glucoseDataSourcesTitle,
        onPressed: () => context.push(AppRoutes.devicesGlucoseInsightsSources),
      ),
      children: [
        GlucoseInsightsTabs(selected: tab),
        const SizedBox(height: AppSpacing.md),
        switch (tab) {
          GlucoseInsightsTab.overview => const GlucoseOverviewTab(),
          GlucoseInsightsTab.trends => const GlucoseTrendsTab(),
          GlucoseInsightsTab.meals => const GlucoseMealsTab(),
        },
      ],
    );
  }
}

// The in-feature view selector (not a global navigation bar), in the
// shared segmented style.
class GlucoseInsightsTabs extends ConsumerWidget {
  const GlucoseInsightsTabs({required this.selected, super.key});

  final GlucoseInsightsTab selected;

  static const _tabs = GlucoseInsightsTab.values;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return AppSegmentedTabs(
      key: const ValueKey('glucose-insights-tabs'),
      labels: [
        for (final tab in _tabs)
          switch (tab) {
            GlucoseInsightsTab.overview => l10n.glucoseTabOverview,
            GlucoseInsightsTab.trends => l10n.glucoseTabTrends,
            GlucoseInsightsTab.meals => l10n.glucoseTabMeals,
          },
      ],
      segmentKeys: [
        for (final tab in _tabs) ValueKey('glucose-tab-${tab.name}'),
      ],
      selectedIndex: _tabs.indexOf(selected),
      onChanged: (index) =>
          ref.read(glucoseInsightsTabProvider.notifier).select(_tabs[index]),
    );
  }
}
