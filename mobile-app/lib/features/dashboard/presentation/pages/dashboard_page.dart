import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../alerts/presentation/providers/alerts_providers.dart';
import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../../reports/presentation/providers/reports_providers.dart';
import '../../../trends/data/models/trends_response.dart';
import '../../../trends/presentation/providers/trends_providers.dart';
import '../controllers/dashboard_controller.dart';
import '../providers/dashboard_providers.dart';
import '../widgets/dashboard_bottom_navigation.dart';
import '../widgets/dashboard_header.dart';
import '../widgets/dashboard_trends_preview.dart';
import '../widgets/health_score_card.dart';
import '../widgets/latest_readings_section.dart';
import '../widgets/latest_report_section.dart';
import '../widgets/quick_actions_section.dart';

// Composes dashboard state into loading, error, and content branches.
class DashboardPage extends ConsumerWidget {
  const DashboardPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final dashboardState = ref.watch(dashboardControllerProvider);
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
                child: dashboardState.hasValue
                    ? _DashboardContent(
                        displayName: displayName,
                        state: dashboardState.requireValue,
                        trendsState: trendsState,
                      )
                    : dashboardState.hasError
                    ? _DashboardError(
                        message: l10n.unableToLoadDashboard,
                        onRetry: () => ref
                            .read(dashboardControllerProvider.notifier)
                            .retry(),
                      )
                    : const _DashboardLoading(),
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
    return RefreshIndicator(
      onRefresh: () => _refreshDashboardData(ref),
      child: ListView(
        padding: const EdgeInsets.fromLTRB(
          AppSpacing.md,
          AppSpacing.md,
          AppSpacing.md,
          120,
        ),
        children: [
          // Sections receive prepared state and avoid direct API access.
          DashboardHeader(displayName: displayName),
          const SizedBox(height: AppSpacing.lg),
          HealthScoreCard(summary: state.healthSummary),
          const SizedBox(height: AppSpacing.lg),
          LatestReadingsSection(
            readings: state.latestReadings,
            hasError: state.latestReadingsFailed,
            onRetry: () => ref
                .read(dashboardControllerProvider.notifier)
                .retryLatestReadings(),
          ),
          const SizedBox(height: AppSpacing.lg),
          const QuickActionsSection(),
          const SizedBox(height: AppSpacing.lg),
          DashboardTrendsPreview(
            state: trendsState,
            onRetry: () {
              final userId = ref.read(trendsUserIdProvider);
              if (userId != null) {
                unawaited(
                  ref.read(trendsControllerProvider(userId).notifier).refresh(),
                );
              }
            },
          ),
          const SizedBox(height: AppSpacing.lg),
          const LatestReportSection(),
        ],
      ),
    );
  }
}

void _refreshDashboard(WidgetRef ref) {
  unawaited(_refreshDashboardData(ref));
}

Future<void> _refreshDashboardData(WidgetRef ref) async {
  final trendsUserId = ref.read(trendsUserIdProvider);
  await Future.wait([
    ref.read(dashboardControllerProvider.notifier).refresh(),
    ref.read(reportsControllerProvider.notifier).refresh(),
    ref.read(alertsControllerProvider.notifier).refresh(),
    if (trendsUserId != null)
      ref.read(trendsControllerProvider(trendsUserId).notifier).refresh(),
  ]);
}

class _DashboardLoading extends StatelessWidget {
  const _DashboardLoading();

  @override
  Widget build(BuildContext context) {
    return const Center(child: CircularProgressIndicator());
  }
}

// Full-page error is reserved for primary health summary failure.
class _DashboardError extends StatelessWidget {
  const _DashboardError({required this.message, required this.onRetry});

  final String message;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Center(
      child: Padding(
        padding: const EdgeInsets.all(AppSpacing.lg),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(
              Icons.cloud_off_rounded,
              color: AppColors.textSecondary,
              size: 48,
            ),
            const SizedBox(height: AppSpacing.md),
            Text(
              message,
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(height: AppSpacing.md),
            FilledButton.icon(
              onPressed: onRetry,
              icon: const Icon(Icons.refresh_rounded),
              label: Text(l10n.retry),
            ),
          ],
        ),
      ),
    );
  }
}
