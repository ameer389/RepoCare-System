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
import '../../../../core/utils/recency_labels.dart';
import '../../../../core/widgets/app_confirm_dialog.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/alert_response.dart';
import '../alert_presentation.dart';
import '../controllers/alerts_controller.dart';
import '../providers/alerts_providers.dart';
import '../services/alerts_polling_scheduler.dart';
import '../widgets/alert_row.dart';

/// The user's alerts, newest first, grouped Today · Yesterday · Previous
/// 7 days · by month. Tapping an alert marks it read and opens its target;
/// the overflow menu dismisses it after a confirmation. The list refreshes
/// while visible (polling) and on pull-to-refresh.
class AlertsPage extends ConsumerStatefulWidget {
  const AlertsPage({this.highlightAlertId, this.now, super.key});

  /// Alert a push notification pointed at; outlined when it is listed.
  final String? highlightAlertId;

  /// Clock for the recency sections and relative times (tests); defaults to
  /// the current time.
  final DateTime? now;

  @override
  ConsumerState<AlertsPage> createState() => _AlertsPageState();
}

class _AlertsPageState extends ConsumerState<AlertsPage> {
  AlertsPollingHandle? _pollingHandle;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final alertsState = ref.watch(alertsControllerProvider);

    final Widget body;
    if (alertsState.hasValue) {
      body = _AlertsContent(
        state: alertsState.requireValue,
        highlightAlertId: widget.highlightAlertId,
        now: widget.now ?? DateTime.now(),
      );
    } else if (alertsState.hasError) {
      body = ListView(
        padding: _listPadding(context),
        children: [
          AppErrorState(
            key: const ValueKey('alerts-error'),
            title: l10n.unableToLoadAlerts,
            icon: Icons.cloud_off_rounded,
            retryKey: const ValueKey('alerts-retry'),
            onRetry: () => ref.read(alertsControllerProvider.notifier).retry(),
          ),
        ],
      );
    } else {
      body = const _AlertsSkeleton();
    }

    return RouteLifecycleListener(
      onInitialVisible: _startPolling,
      onVisibleAgain: _refreshAndStartPolling,
      onHidden: _stopPolling,
      onResumed: _refreshAndStartPolling,
      onPaused: _stopPolling,
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                bottom: false,
                child: Column(
                  children: [
                    Padding(
                      padding: const EdgeInsets.fromLTRB(
                        AppSpacing.screenPadding,
                        AppSpacing.md,
                        AppSpacing.screenPadding,
                        AppSpacing.sm,
                      ),
                      child: AppPageHeader(
                        key: const ValueKey('alerts-header'),
                        title: l10n.alerts,
                        fallbackRoute: AppRoutes.dashboard,
                      ),
                    ),
                    Expanded(child: body),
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

  void _refreshAndStartPolling() {
    unawaited(ref.read(alertsControllerProvider.notifier).refresh());
    _startPolling();
  }

  void _startPolling() {
    if (_pollingHandle != null) {
      return;
    }
    _pollingHandle = ref
        .read(alertsPollingSchedulerProvider)
        .start(
          ref.read(alertsPollingIntervalProvider),
          () => ref.read(alertsControllerProvider.notifier).refresh(),
        );
  }

  void _stopPolling() {
    _pollingHandle?.cancel();
    _pollingHandle = null;
  }

  @override
  void dispose() {
    _stopPolling();
    super.dispose();
  }
}

EdgeInsets _listPadding(BuildContext context) => EdgeInsets.fromLTRB(
  AppSpacing.screenPadding,
  AppSpacing.sm,
  AppSpacing.screenPadding,
  DashboardBottomNavigation.scrollClearance(context),
);

class _AlertsContent extends ConsumerWidget {
  const _AlertsContent({
    required this.state,
    required this.now,
    this.highlightAlertId,
  });

  final AlertsState state;
  final DateTime now;
  final String? highlightAlertId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final unread = state.alerts.where((alert) => alert.isUnread).length;
    final groups = groupByRecency(
      state.alerts,
      (AlertResponse alert) => alert.createdAt,
      now: now,
    );

    return RefreshIndicator(
      onRefresh: () => ref.read(alertsControllerProvider.notifier).refetch(),
      child: ListView(
        key: const ValueKey('alerts-list'),
        physics: const AlwaysScrollableScrollPhysics(),
        padding: _listPadding(context),
        children: [
          if (unread > 0)
            Text(
              l10n.alertsUnreadCount(unread),
              key: const ValueKey('alerts-unread-summary'),
              style: AppTextStyles.bodySmall.copyWith(
                color: AppColors.textSecondary,
              ),
            ),
          if (state.isEmpty)
            Padding(
              padding: const EdgeInsets.only(top: AppSpacing.xl),
              child: AppEmptyState(
                key: const ValueKey('alerts-empty'),
                icon: Icons.notifications_none_rounded,
                title: l10n.noAlertsYet,
                message: l10n.alertsEmptyMessage,
              ),
            ),
          for (final group in groups) ...[
            const SizedBox(height: 18),
            Semantics(
              header: true,
              child: Text(
                recencyGroupTitle(group, l10n),
                key: ValueKey('alerts-section-${recencyGroupId(group)}'),
                style: AppTextStyles.subheading.copyWith(
                  color: AppColors.textSecondary,
                ),
              ),
            ),
            for (final alert in group.items) ...[
              const SizedBox(height: 10),
              AlertRow(
                alert: alert,
                now: now,
                isMutating: state.isMutating(alert.alertId),
                isHighlighted: alert.alertId == highlightAlertId,
                onOpen: () => _open(context, ref, alert),
                onDismiss: () => _confirmDismiss(context, ref, alert),
              ),
            ],
          ],
        ],
      ),
    );
  }

  /// Marks an unread alert read (as before), then opens its target.
  Future<void> _open(
    BuildContext context,
    WidgetRef ref,
    AlertResponse alert,
  ) async {
    if (alert.isUnread) {
      final result = await ref
          .read(alertsControllerProvider.notifier)
          .markRead(alert.alertId);
      if (!context.mounted) {
        return;
      }
      if (result == AlertMutationResult.failure) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(
            content: Text(AppLocalizations.of(context).unableToUpdateAlert),
          ),
        );
      }
    }

    if (!context.mounted) {
      return;
    }
    final route = alertRoute(alert);
    if (route != null) {
      context.push(route);
    }
  }

  Future<void> _confirmDismiss(
    BuildContext context,
    WidgetRef ref,
    AlertResponse alert,
  ) async {
    final l10n = AppLocalizations.of(context);
    final confirmed = await showAppConfirmDialog(
      context,
      dialogKey: const ValueKey('alert-dismiss-dialog'),
      confirmKey: const ValueKey('alert-dismiss-confirm'),
      cancelKey: const ValueKey('alert-dismiss-cancel'),
      icon: Icons.visibility_off_outlined,
      title: l10n.dismissAlertQuestion,
      message: l10n.dismissAlertConfirmation,
      confirmLabel: l10n.dismiss,
    );
    if (!confirmed || !context.mounted) {
      return;
    }

    final result = await ref
        .read(alertsControllerProvider.notifier)
        .dismiss(alert.alertId);
    if (!context.mounted || result != AlertMutationResult.failure) {
      return;
    }
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(AppLocalizations.of(context).unableToUpdateAlert)),
    );
  }
}

/// Placeholder rows while the alerts load.
class _AlertsSkeleton extends StatelessWidget {
  const _AlertsSkeleton();

  @override
  Widget build(BuildContext context) {
    return ListView(
      key: const ValueKey('alerts-loading'),
      padding: _listPadding(context),
      children: [
        const SizedBox(height: 18),
        const AppSkeleton.line(width: 90, height: 12),
        for (var i = 0; i < 3; i++) ...[
          const SizedBox(height: 10),
          Container(
            padding: const EdgeInsets.all(14),
            decoration: BoxDecoration(
              color: AppColors.surface,
              borderRadius: BorderRadius.circular(AppRadius.lg),
              border: Border.all(color: AppColors.border),
            ),
            child: const Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                AppSkeleton.box(width: 40, height: 40, radius: AppRadius.sm),
                SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      FractionallySizedBox(
                        widthFactor: 0.6,
                        child: AppSkeleton.line(height: 13),
                      ),
                      SizedBox(height: 8),
                      AppSkeleton.line(height: 10),
                      SizedBox(height: 10),
                      AppSkeleton.line(width: 80, height: 10),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ],
      ],
    );
  }
}
