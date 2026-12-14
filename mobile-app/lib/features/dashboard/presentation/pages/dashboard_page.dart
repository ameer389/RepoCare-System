import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../alerts/presentation/providers/alerts_providers.dart';
import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../../meal_analysis/presentation/providers/meal_providers.dart';
import '../../../reports/presentation/providers/reports_providers.dart';
import '../../../trends/data/models/trends_response.dart';
import '../../../trends/presentation/providers/trends_providers.dart';
import '../../domain/dashboard_vitals.dart';
import '../controllers/dashboard_controller.dart';
import '../providers/dashboard_providers.dart';
import '../providers/dashboard_report_details_provider.dart';
import '../widgets/dashboard_attention_section.dart';
import '../widgets/dashboard_bottom_navigation.dart';
import '../widgets/dashboard_home_header.dart';
import '../widgets/dashboard_loading_skeleton.dart';
import '../widgets/dashboard_quick_actions.dart';
import '../widgets/dashboard_readings_card.dart';
import '../widgets/dashboard_score_hero.dart';

// Composes dashboard state into loading, error, and content branches.
class DashboardPage extends ConsumerWidget {
  const DashboardPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final dashboardState = ref.watch(dashboardControllerProvider);
    final dashboard = dashboardState.isLoading
        ? null
        : dashboardState.asData?.value;
    final trendsUserId = ref.watch(trendsUserIdProvider);
    final trendsState = trendsUserId == null
        ? null
        : ref.watch(trendsControllerProvider(trendsUserId));
    final firebaseSession = ref
        .watch(authRepositoryProvider)
        .getCurrentFirebaseSession();
    final displayName = firebaseSession?.displayName?.trim();

    return RouteLifecycleListener(
      onInitialVisible: dashboardState.hasValue
          ? () => _refreshDashboard(ref)
          : null,
      onVisibleAgain: () => _refreshDashboard(ref),
      onResumed: () => _refreshDashboard(ref),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                child: dashboard != null
                    ? _DashboardContent(
                        displayName: displayName,
                        state: dashboard,
                        trendsState: trendsState,
                      )
                    : dashboardState.hasError
                    // Full-page error only when the health summary failed
                    // and nothing is cached.
                    ? Center(
                        child: SingleChildScrollView(
                          padding: const EdgeInsets.symmetric(
                            horizontal: AppSpacing.screenPadding,
                          ),
                          child: AppErrorState(
                            key: const ValueKey('dashboard-error'),
                            title: l10n.unableToLoadDashboard,
                            icon: Icons.cloud_off_rounded,
                            onRetry: () => ref
                                .read(dashboardControllerProvider.notifier)
                                .retry(),
                          ),
                        ),
                      )
                    : const DashboardLoadingSkeleton(),
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.navHorizontalInset,
              end: AppSpacing.navHorizontalInset,
              bottom:
                  MediaQuery.paddingOf(context).bottom +
                  AppSpacing.navBottomInset,
              child: const DashboardBottomNavigation(),
            ),
          ],
        ),
      ),
    );
  }
}

class _DashboardContent extends ConsumerWidget {
  const _DashboardContent({
    required this.displayName,
    required this.state,
    required this.trendsState,
  });

  final String? displayName;
  final DashboardState state;
  final AsyncValue<GetTrendsResponse>? trendsState;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final summary = state.healthSummary;
    // Optional sources: nothing extra is shown while they load or fail.
    final externalState = ref.watch(dashboardHealthSourcesProvider);
    final external = externalState.isLoading
        ? DashboardExternalReadings.none
        : externalState.asData?.value ?? DashboardExternalReadings.none;

    return RefreshIndicator(
      onRefresh: () => _refreshDashboardData(ref),
      child: ListView(
        padding: EdgeInsets.fromLTRB(
          AppSpacing.screenPadding,
          AppSpacing.md,
          AppSpacing.screenPadding,
          DashboardBottomNavigation.scrollClearance(context),
        ),
        children: [
          // Sections receive prepared state and avoid direct API access.
          DashboardHomeHeader(
            key: const ValueKey('dashboard-header'),
            displayName: displayName,
          ),
          const SizedBox(height: AppSpacing.sectionGap),
          DashboardScoreHero(summary: summary),
          const SizedBox(height: AppSpacing.sectionGap),
          DashboardReadingsCard(
            summary: summary,
            readings: state.latestReadings,
            readingsFailed: state.latestReadingsFailed,
            external: external,
            heartRateTrend: _heartRateTrend(trendsState),
            onRetry: () => ref
                .read(dashboardControllerProvider.notifier)
                .retryLatestReadings(),
          ),
          const SizedBox(height: AppSpacing.sectionGap),
          DashboardAttentionSection(summary: summary),
          const SizedBox(height: AppSpacing.sectionGap),
          const DashboardQuickActions(),
        ],
      ),
    );
  }

  /// Heart-rate daily values from the Trends API (never synthesized). Empty
  /// while trends load, fail, or have no heart-rate trend.
  static List<double> _heartRateTrend(AsyncValue<GetTrendsResponse>? state) {
    final response = state == null || state.hasError ? null : state.value;
    final trend = response?.sensorTrends
        .where((t) => t.code == dashboardHeartRateTrendCode)
        .firstOrNull;
    return [
      for (final point in trend?.points ?? const <TrendPoint>[])
        if (point.value.isFinite) point.value,
    ];
  }
}

void _refreshDashboard(WidgetRef ref) {
  unawaited(_refreshDashboardData(ref));
}

Future<void> _refreshDashboardData(WidgetRef ref) async {
  final trendsUserId = ref.read(trendsUserIdProvider);
  final mealUserId = ref.read(mealUserIdProvider);
  // Section-only sources reload in the background and fail independently.
  ref.invalidate(dashboardReportBiomarkersProvider);
  if (mealUserId != null) ref.invalidate(mealHistoryProvider(mealUserId));
  await Future.wait([
    ref.read(dashboardControllerProvider.notifier).refresh(),
    ref.read(dashboardHealthSourcesProvider.notifier).refresh(),
    ref.read(reportsControllerProvider.notifier).refresh(),
    ref.read(alertsControllerProvider.notifier).refresh(),
    if (trendsUserId != null)
      ref.read(trendsControllerProvider(trendsUserId).notifier).refresh(),
  ]);
}
