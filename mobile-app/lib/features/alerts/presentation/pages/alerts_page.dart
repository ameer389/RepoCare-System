import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/alert_response.dart';
import '../controllers/alerts_controller.dart';
import '../providers/alerts_providers.dart';
import '../services/alerts_polling_scheduler.dart';

class AlertsPage extends ConsumerStatefulWidget {
  const AlertsPage({this.highlightAlertId, super.key});

  final String? highlightAlertId;

  @override
  ConsumerState<AlertsPage> createState() => _AlertsPageState();
}

class _AlertsPageState extends ConsumerState<AlertsPage> {
  AlertsPollingHandle? _pollingHandle;

  @override
  Widget build(BuildContext context) {
    final alertsState = ref.watch(alertsControllerProvider);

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
                child: alertsState.hasValue
                    ? _AlertsContent(
                        state: alertsState.requireValue,
                        highlightAlertId: widget.highlightAlertId,
                      )
                    : alertsState.hasError
                    ? _AlertsError(
                        onRetry: () =>
                            ref.read(alertsControllerProvider.notifier).retry(),
                      )
                    : const _AlertsLoading(),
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

class _AlertsContent extends ConsumerWidget {
  const _AlertsContent({required this.state, this.highlightAlertId});

  final AlertsState state;
  final String? highlightAlertId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return RefreshIndicator(
      onRefresh: () => ref.read(alertsControllerProvider.notifier).refetch(),
      child: ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.fromLTRB(
          AppSpacing.md,
          AppSpacing.md,
          AppSpacing.md,
          128,
        ),
        children: [
          const _AlertsHeader(),
          const SizedBox(height: AppSpacing.lg),
          if (state.isEmpty)
            const _AlertsEmptyState()
          else
            for (final alert in state.alerts) ...[
              _AlertCard(
                alert: alert,
                isMutating: state.isMutating(alert.alertId),
                isHighlighted: alert.alertId == highlightAlertId,
              ),
              const SizedBox(height: AppSpacing.md),
            ],
        ],
      ),
    );
  }
}

class _AlertsLoading extends StatelessWidget {
  const _AlertsLoading();

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.md,
        AppSpacing.md,
        AppSpacing.md,
        128,
      ),
      children: const [
        _AlertsHeader(),
        SizedBox(height: 180),
        Center(child: CircularProgressIndicator()),
      ],
    );
  }
}

class _AlertsError extends StatelessWidget {
  const _AlertsError({required this.onRetry});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.md,
        AppSpacing.md,
        AppSpacing.md,
        128,
      ),
      children: [
        const _AlertsHeader(),
        const SizedBox(height: 112),
        const Icon(
          Icons.notifications_off_outlined,
          color: AppColors.textSecondary,
          size: 48,
        ),
        const SizedBox(height: AppSpacing.md),
        Text(
          l10n.unableToLoadAlerts,
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.titleMedium?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w700,
          ),
        ),
        const SizedBox(height: AppSpacing.xs),
        Text(
          l10n.tryAgain,
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.bodyMedium?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w600,
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        Center(
          child: FilledButton.icon(
            onPressed: onRetry,
            icon: const Icon(Icons.refresh_rounded),
            label: Text(l10n.retry),
          ),
        ),
      ],
    );
  }
}

class _AlertsHeader extends StatelessWidget {
  const _AlertsHeader();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      height: 58,
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          colors: [AppColors.sky, AppColors.blue],
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
        ),
        borderRadius: BorderRadius.circular(28),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        children: [
          Container(
            width: 48,
            height: 48,
            decoration: BoxDecoration(
              color: Colors.white.withValues(alpha: 0.14),
              shape: BoxShape.circle,
            ),
            child: IconButton(
              tooltip: l10n.backTooltip,
              onPressed: () {
                if (context.canPop()) {
                  context.pop();
                } else {
                  context.go(AppRoutes.dashboard);
                }
              },
              icon: const BackButtonIcon(),
              color: Colors.white,
            ),
          ),
          const SizedBox(width: AppSpacing.xs),
          Expanded(
            child: Text(
              l10n.alerts,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
          const Padding(
            padding: EdgeInsetsDirectional.only(end: AppSpacing.md),
            child: Icon(Icons.notifications_rounded, color: Colors.white),
          ),
        ],
      ),
    );
  }
}

class _AlertsEmptyState extends StatelessWidget {
  const _AlertsEmptyState();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Padding(
      padding: const EdgeInsets.only(top: 112),
      child: Column(
        children: [
          Container(
            width: 64,
            height: 64,
            decoration: BoxDecoration(
              color: AppColors.sky.withValues(alpha: 0.12),
              borderRadius: BorderRadius.circular(AppRadius.lg),
            ),
            child: const Icon(
              Icons.done_all_rounded,
              color: AppColors.blue,
              size: 32,
            ),
          ),
          const SizedBox(height: AppSpacing.md),
          Text(
            l10n.noAlertsYet,
            textAlign: TextAlign.center,
            style: Theme.of(context).textTheme.titleMedium?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w700,
            ),
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(
            l10n.youAreAllCaughtUp,
            textAlign: TextAlign.center,
            style: Theme.of(context).textTheme.bodyMedium?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ),
    );
  }
}

enum _AlertMenuAction { dismiss }

class _AlertCard extends ConsumerWidget {
  const _AlertCard({
    required this.alert,
    required this.isMutating,
    required this.isHighlighted,
  });

  final AlertResponse alert;
  final bool isMutating;
  final bool isHighlighted;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final isUnread = alert.status == AlertStatus.unread;

    return Container(
      key: ValueKey('alert-card-${alert.alertId}'),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        border: Border.all(
          color: isHighlighted
              ? AppColors.blue
              : isUnread
              ? AppColors.sky.withValues(alpha: 0.55)
              : const Color(0xFFE6EDF5),
          width: isHighlighted
              ? 2
              : isUnread
              ? 1.5
              : 1,
        ),
        boxShadow: AppShadows.card,
      ),
      child: Material(
        color: Colors.transparent,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        child: InkWell(
          onTap: isMutating ? null : () => _open(context, ref),
          borderRadius: BorderRadius.circular(AppRadius.lg),
          child: Padding(
            padding: const EdgeInsets.all(AppSpacing.md),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                _SeverityIndicator(severity: alert.severity),
                const SizedBox(width: AppSpacing.md),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Expanded(
                            child: Text(
                              alert.title,
                              style: Theme.of(context).textTheme.titleMedium
                                  ?.copyWith(
                                    color: AppColors.textPrimary,
                                    fontWeight: isUnread
                                        ? FontWeight.w700
                                        : FontWeight.w700,
                                  ),
                            ),
                          ),
                          const SizedBox(width: AppSpacing.xs),
                          if (isMutating)
                            const Padding(
                              padding: EdgeInsets.all(AppSpacing.sm),
                              child: SizedBox.square(
                                dimension: 18,
                                child: CircularProgressIndicator(
                                  strokeWidth: 2,
                                ),
                              ),
                            )
                          else
                            PopupMenuButton<_AlertMenuAction>(
                              key: ValueKey(
                                'alert-dismiss-menu-${alert.alertId}',
                              ),
                              tooltip: l10n.alertActions,
                              onSelected: (_) => _confirmDismiss(context, ref),
                              itemBuilder: (_) => [
                                PopupMenuItem(
                                  value: _AlertMenuAction.dismiss,
                                  child: Row(
                                    children: [
                                      const Icon(Icons.close_rounded),
                                      const SizedBox(width: AppSpacing.sm),
                                      Text(l10n.dismiss),
                                    ],
                                  ),
                                ),
                              ],
                              icon: const Icon(
                                Icons.more_vert_rounded,
                                color: AppColors.textSecondary,
                              ),
                            ),
                        ],
                      ),
                      const SizedBox(height: AppSpacing.xs),
                      Text(
                        alert.message,
                        style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                          color: AppColors.textSecondary,
                          fontWeight: isUnread
                              ? FontWeight.w600
                              : FontWeight.w500,
                          height: 1.35,
                        ),
                      ),
                      const SizedBox(height: AppSpacing.md),
                      Wrap(
                        spacing: AppSpacing.sm,
                        runSpacing: AppSpacing.sm,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          if (alert.reasonCode == 'REPORT_UNSUPPORTED' &&
                              alert.sourceType == AlertSourceType.medicalReport)
                            const _UnsupportedBadge()
                          else
                            _SeverityBadge(severity: alert.severity),
                          _StatusBadge(status: alert.status),
                          Text(
                            intl.DateFormat.yMMMd(
                              l10n.localeName,
                            ).add_jm().format(alert.createdAt.toLocal()),
                            style: Theme.of(context).textTheme.bodySmall
                                ?.copyWith(
                                  color: AppColors.textSecondary,
                                  fontWeight: FontWeight.w600,
                                ),
                          ),
                        ],
                      ),
                      if (alert.navigableReportId != null) ...[
                        const SizedBox(height: AppSpacing.sm),
                        Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Text(
                              l10n.viewReport,
                              style: Theme.of(context).textTheme.labelLarge
                                  ?.copyWith(
                                    color: AppColors.blue,
                                    fontWeight: FontWeight.w700,
                                  ),
                            ),
                            const SizedBox(width: AppSpacing.xs),
                            const Icon(
                              Icons.arrow_forward_rounded,
                              color: AppColors.blue,
                              size: 18,
                            ),
                          ],
                        ),
                      ],
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Future<void> _open(BuildContext context, WidgetRef ref) async {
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
    final reportId = alert.navigableReportId;
    if (reportId != null) {
      context.push(AppRoutes.reportDetails(reportId));
    }
  }

  Future<void> _confirmDismiss(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: Text(l10n.dismissAlertQuestion),
        content: Text(l10n.dismissAlertConfirmation),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(dialogContext).pop(false),
            child: Text(l10n.cancel),
          ),
          FilledButton(
            onPressed: () => Navigator.of(dialogContext).pop(true),
            child: Text(l10n.dismiss),
          ),
        ],
      ),
    );
    if (confirmed != true || !context.mounted) {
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

class _SeverityIndicator extends StatelessWidget {
  const _SeverityIndicator({required this.severity});

  final AlertSeverity severity;

  @override
  Widget build(BuildContext context) {
    final colors = _severityColors(severity);
    return Container(
      width: 44,
      height: 44,
      decoration: BoxDecoration(
        color: colors.background,
        borderRadius: BorderRadius.circular(AppRadius.md),
      ),
      child: Icon(
        Icons.notifications_active_outlined,
        color: colors.foreground,
        size: 24,
      ),
    );
  }
}

class _SeverityBadge extends StatelessWidget {
  const _SeverityBadge({required this.severity});

  final AlertSeverity severity;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final colors = _severityColors(severity);
    final label = switch (severity) {
      AlertSeverity.low => l10n.low,
      AlertSeverity.medium => l10n.medium,
      AlertSeverity.high => l10n.high,
      AlertSeverity.unknown => l10n.unknown,
    };

    return Container(
      key: ValueKey('alert-severity-${severity.apiValue}'),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        color: colors.background,
        borderRadius: BorderRadius.circular(16),
      ),
      child: Text(
        label,
        style: Theme.of(context).textTheme.labelMedium?.copyWith(
          color: colors.foreground,
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}

class _UnsupportedBadge extends StatelessWidget {
  const _UnsupportedBadge();

  @override
  Widget build(BuildContext context) {
    return Container(
      key: const ValueKey('alert-unsupported-badge'),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        color: const Color(0xFFE8EEF6),
        borderRadius: BorderRadius.circular(16),
      ),
      child: Text(
        AppLocalizations.of(context).unsupported,
        style: Theme.of(context).textTheme.labelMedium?.copyWith(
          color: AppColors.textSecondary,
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}

class _StatusBadge extends StatelessWidget {
  const _StatusBadge({required this.status});

  final AlertStatus status;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final isUnread = status == AlertStatus.unread;
    final label = switch (status) {
      AlertStatus.unread => l10n.unread,
      AlertStatus.read => l10n.read,
      AlertStatus.dismissed => l10n.dismissed,
      AlertStatus.unknown => l10n.unknown,
    };

    return Container(
      key: ValueKey('alert-status-${status.apiValue}'),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        color: isUnread
            ? AppColors.blue.withValues(alpha: 0.12)
            : const Color(0xFFE8EEF6),
        borderRadius: BorderRadius.circular(16),
      ),
      child: Text(
        label,
        style: Theme.of(context).textTheme.labelMedium?.copyWith(
          color: isUnread ? AppColors.deep : AppColors.textSecondary,
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}

({Color background, Color foreground}) _severityColors(AlertSeverity severity) {
  return switch (severity) {
    AlertSeverity.low => (
      background: const Color(0xFFDDF7EE),
      foreground: const Color(0xFF087A60),
    ),
    AlertSeverity.medium => (
      background: const Color(0xFFFFF0C2),
      foreground: const Color(0xFF9A5B00),
    ),
    AlertSeverity.high => (
      background: const Color(0xFFFFE1E7),
      foreground: const Color(0xFFB42343),
    ),
    AlertSeverity.unknown => (
      background: const Color(0xFFE8EEF6),
      foreground: AppColors.textSecondary,
    ),
  };
}
