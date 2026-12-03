import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/google_health_exception.dart';
import '../../data/models/google_health_models.dart';
import '../../domain/device_source.dart';
import '../../domain/google_health_metrics.dart';
import '../controllers/google_health_controller.dart';
import '../providers/google_health_providers.dart';
import 'device_source_card.dart';
import 'devices_header.dart';
import 'google_health_formatting.dart';

// Google Health screen for a linked account: account, sync, and the latest
// value of every metric that has data. Everything shown comes from the
// backend; nothing is estimated or shown as zero when there is no data.
class GoogleHealthConnectedView extends ConsumerWidget {
  const GoogleHealthConnectedView({required this.state, super.key});

  final GoogleHealthState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(googleHealthControllerProvider.notifier);
    final now = ref.watch(googleHealthClockProvider)();
    final status = state.status;
    final needsReauth =
        status.status == GoogleHealthConnectionStatus.needsReauth;

    final withData = <GoogleHealthMetricDefinition>[];
    final others = <GoogleHealthMetricDefinition>[];
    for (final definition in googleHealthDisplayedMetrics) {
      final availability = status.availabilityOf(definition.key);
      if (availability == GoogleHealthAvailability.hasData &&
          definition.kind != GoogleHealthMetricKind.availabilityOnly) {
        withData.add(definition);
      } else if (status.metrics.any((m) => m.metric == definition.key)) {
        others.add(definition);
      }
    }

    return RouteLifecycleListener(
      onVisibleAgain: () => unawaited(controller.refresh()),
      onResumed: () => unawaited(controller.refresh()),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                child: RefreshIndicator(
                  onRefresh: controller.refresh,
                  child: ListView(
                    key: const ValueKey('google-health-connected'),
                    padding: devicesPagePadding,
                    children: [
                      DevicesHeader(
                        title: l10n.googleHealthTitle,
                        onBack: () => context.canPop()
                            ? context.pop()
                            : context.go(AppRoutes.devices),
                      ),
                      const SizedBox(height: AppSpacing.lg),
                      DeviceSourceCard(
                        source: DeviceSource.googleHealth,
                        status: needsReauth
                            ? DeviceSourceStatus.reconnectRequired
                            : DeviceSourceStatus.connected,
                        lastSyncedAt: status.lastSyncAt,
                      ),
                      if (state.notice case final notice?) ...[
                        const SizedBox(height: AppSpacing.md),
                        _Banner(
                          key: const ValueKey('google-health-notice'),
                          message: googleHealthNoticeMessage(notice, l10n),
                          warning: !googleHealthNoticeIsPositive(notice),
                        ),
                      ],
                      if (needsReauth) ...[
                        const SizedBox(height: AppSpacing.md),
                        _Banner(
                          key: const ValueKey('google-health-reconnect'),
                          message: l10n.googleHealthReconnectNotice,
                          warning: true,
                        ),
                        const SizedBox(height: AppSpacing.sm),
                        AppButton(
                          key: const ValueKey('google-health-reconnect-action'),
                          label: l10n.googleHealthReconnect,
                          icon: Icons.link_rounded,
                          isLoading: state.connecting,
                          onPressed: state.busy
                              ? null
                              : () => unawaited(controller.connect()),
                        ),
                        if (state.connecting) ...[
                          const SizedBox(height: AppSpacing.xs),
                          Text(
                            l10n.googleHealthConnectingHint,
                            textAlign: TextAlign.center,
                            style: _captionStyle(context),
                          ),
                        ],
                      ],
                      const SizedBox(height: AppSpacing.lg),
                      _AccountCard(
                        status: status,
                        disconnecting: state.disconnecting,
                        onDisconnect: state.busy
                            ? null
                            : () => unawaited(
                                _confirmDisconnect(context, controller),
                              ),
                      ),
                      const SizedBox(height: AppSpacing.md),
                      _SyncCard(
                        state: state,
                        onSync:
                            needsReauth ||
                                state.connecting ||
                                state.disconnecting
                            ? null
                            : controller.sync,
                      ),
                      const SizedBox(height: AppSpacing.lg),
                      _SectionTitle(l10n.googleHealthYourData),
                      const SizedBox(height: AppSpacing.sm),
                      if (withData.isEmpty)
                        _Card(
                          child: Text(
                            l10n.googleHealthNoDataYet,
                            key: const ValueKey('google-health-no-data'),
                            style: _bodyStyle(context),
                          ),
                        )
                      else
                        for (final definition in withData) ...[
                          _MetricValueCard(
                            definition: definition,
                            latest: state.latest[definition.key],
                            failed: state.failedValues.contains(definition.key),
                            now: now,
                          ),
                          const SizedBox(height: AppSpacing.sm),
                        ],
                      if (others.isNotEmpty) ...[
                        const SizedBox(height: AppSpacing.md),
                        _SectionTitle(l10n.googleHealthOtherData),
                        const SizedBox(height: AppSpacing.sm),
                        _OtherMetricsCard(definitions: others, status: status),
                      ],
                      const SizedBox(height: AppSpacing.lg),
                      Text(
                        l10n.googleHealthProvenanceNote,
                        textAlign: TextAlign.center,
                        style: _captionStyle(context),
                      ),
                      const SizedBox(height: AppSpacing.sm),
                      Text(
                        l10n.devicesInformationalNotice,
                        textAlign: TextAlign.center,
                        style: _captionStyle(context),
                      ),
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

// Disconnect needs explicit confirmation; stored data is kept.
Future<void> _confirmDisconnect(
  BuildContext context,
  GoogleHealthController controller,
) async {
  final l10n = AppLocalizations.of(context);
  final confirmed = await showDialog<bool>(
    context: context,
    builder: (dialogContext) => AlertDialog(
      key: const ValueKey('google-health-disconnect-dialog'),
      title: Text(l10n.googleHealthDisconnectTitle),
      content: Text(l10n.googleHealthDisconnectMessage),
      actions: [
        TextButton(
          key: const ValueKey('google-health-disconnect-cancel'),
          onPressed: () => Navigator.of(dialogContext).pop(false),
          child: Text(l10n.cancel),
        ),
        TextButton(
          key: const ValueKey('google-health-disconnect-confirm'),
          onPressed: () => Navigator.of(dialogContext).pop(true),
          style: TextButton.styleFrom(foregroundColor: const Color(0xFFE91E63)),
          child: Text(l10n.googleHealthDisconnect),
        ),
      ],
    ),
  );
  if (confirmed == true) {
    await controller.disconnect();
  }
}

class _AccountCard extends StatelessWidget {
  const _AccountCard({
    required this.status,
    required this.disconnecting,
    required this.onDisconnect,
  });

  final GoogleHealthStatus status;
  final bool disconnecting;
  final VoidCallback? onDisconnect;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final connectedAt = status.connectedAt;
    final scopes = [
      for (final scope in status.grantedScopes) ?_scopeLabel(scope, l10n),
    ];

    return _Card(
      key: const ValueKey('google-health-account'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.googleHealthAccountTitle, style: _titleStyle(context)),
          if (connectedAt != null) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.googleHealthConnectedSince(
                intl.DateFormat.yMMMd(
                  l10n.localeName,
                ).format(connectedAt.toLocal()),
              ),
              style: _bodyStyle(context),
            ),
          ],
          if (scopes.isNotEmpty) ...[
            const SizedBox(height: AppSpacing.md),
            Text(
              l10n.googleHealthSharedWithRepoCare,
              style: _captionStyle(context),
            ),
            const SizedBox(height: AppSpacing.xs),
            Wrap(
              spacing: AppSpacing.sm,
              runSpacing: AppSpacing.xs,
              children: [
                for (final label in scopes)
                  _Pill(
                    label: label,
                    background: AppColors.blue.withValues(alpha: 0.1),
                    foreground: AppColors.blue,
                  ),
              ],
            ),
          ],
          const SizedBox(height: AppSpacing.md),
          AppButton(
            key: const ValueKey('google-health-disconnect'),
            label: l10n.googleHealthDisconnect,
            icon: Icons.link_off_rounded,
            variant: AppButtonVariant.secondary,
            isLoading: disconnecting,
            onPressed: onDisconnect,
          ),
        ],
      ),
    );
  }

  static String? _scopeLabel(String scope, AppLocalizations l10n) {
    if (scope.contains('activity_and_fitness')) {
      return l10n.googleHealthScopeActivity;
    }
    if (scope.contains('health_metrics_and_measurements')) {
      return l10n.googleHealthScopeHealthMetrics;
    }
    if (scope.contains('sleep')) {
      return l10n.googleHealthScopeSleep;
    }
    return null;
  }
}

class _SyncCard extends StatelessWidget {
  const _SyncCard({required this.state, required this.onSync});

  final GoogleHealthState state;
  final Future<void> Function()? onSync;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = state.status;
    final lastSync = status.lastSyncAt;
    final partial = status.lastSyncResult == GoogleHealthSyncResultKind.partial;
    final feedback = state.feedback;
    final sync = onSync;

    return _Card(
      key: const ValueKey('google-health-sync'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  l10n.googleHealthSyncTitle,
                  style: _titleStyle(context),
                ),
              ),
              if (lastSync != null)
                Flexible(
                  child: _Pill(
                    key: ValueKey(
                      'google-health-last-result-${status.lastSyncResult.name}',
                    ),
                    label: partial
                        ? l10n.googleHealthSyncPartial
                        : l10n.googleHealthSyncUpToDate,
                    background: partial
                        ? const Color(0xFFFFF0C2)
                        : const Color(0xFFD8F8E5),
                    foreground: partial
                        ? const Color(0xFFB46A00)
                        : const Color(0xFF00833E),
                  ),
                ),
            ],
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(
            lastSync == null
                ? l10n.googleHealthNeverSynced
                : l10n.deviceLastSynced(
                    intl.DateFormat.yMMMd(
                      l10n.localeName,
                    ).add_jm().format(lastSync.toLocal()),
                  ),
            style: _bodyStyle(context),
          ),
          if (partial && feedback == null) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.googleHealthSyncPartialHint,
              key: const ValueKey('google-health-partial-hint'),
              style: _captionStyle(context),
            ),
          ],
          const SizedBox(height: AppSpacing.md),
          AppButton(
            key: const ValueKey('google-health-sync-now'),
            label: l10n.googleHealthSyncNow,
            icon: Icons.sync_rounded,
            isLoading: state.syncing,
            onPressed: sync == null ? null : () => unawaited(sync()),
          ),
          if (feedback != null) ...[
            const SizedBox(height: AppSpacing.sm),
            _Banner(
              key: const ValueKey('google-health-sync-feedback'),
              message: _feedbackMessage(feedback, l10n),
              warning: _isWarning(feedback),
            ),
          ],
        ],
      ),
    );
  }

  static bool _isWarning(GoogleHealthSyncFeedback feedback) {
    final result = feedback.result;
    return result == null ||
        result.result == GoogleHealthSyncResultKind.partial;
  }

  static String _feedbackMessage(
    GoogleHealthSyncFeedback feedback,
    AppLocalizations l10n,
  ) {
    final result = feedback.result;
    if (result != null) {
      return switch (result.result) {
        GoogleHealthSyncResultKind.partial => l10n.googleHealthSyncDonePartial,
        GoogleHealthSyncResultKind.skippedRecent =>
          l10n.googleHealthSyncSkipped,
        GoogleHealthSyncResultKind.success ||
        GoogleHealthSyncResultKind.unknown => l10n.googleHealthSyncDone,
      };
    }
    final retryAfter = feedback.retryAfter;
    return switch (feedback.error) {
      GoogleHealthErrorKind.throttled =>
        retryAfter == null
            ? l10n.googleHealthSyncThrottledShort
            : l10n.googleHealthSyncThrottled(retryAfter.inSeconds),
      GoogleHealthErrorKind.syncInProgress => l10n.googleHealthSyncInProgress,
      GoogleHealthErrorKind.providerUnavailable =>
        l10n.googleHealthSyncProviderUnavailable,
      GoogleHealthErrorKind.needsReauth => l10n.googleHealthReconnectNotice,
      GoogleHealthErrorKind.network => l10n.googleHealthSyncNetworkError,
      GoogleHealthErrorKind.sessionExpired =>
        l10n.googleHealthNoticeSessionExpired,
      _ => l10n.googleHealthSyncFailed,
    };
  }
}

class _MetricValueCard extends StatelessWidget {
  const _MetricValueCard({
    required this.definition,
    required this.latest,
    required this.failed,
    required this.now,
  });

  final GoogleHealthMetricDefinition definition;
  final HealthLatestValue? latest;
  final bool failed;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;
    final colors = googleHealthGroupColors(definition.group);
    final value = latest;
    final display = value == null
        ? null
        : googleHealthDisplayValue(definition.key, value, l10n, now);

    return _Card(
      key: ValueKey('google-health-metric-${definition.key}'),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 44,
            height: 44,
            decoration: BoxDecoration(
              color: colors.background,
              borderRadius: BorderRadius.circular(AppRadius.md),
            ),
            child: Icon(
              googleHealthMetricIcon(definition.key),
              color: colors.accent,
              size: 24,
            ),
          ),
          const SizedBox(width: AppSpacing.md),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  googleHealthMetricLabel(definition.key, l10n),
                  style: textTheme.titleSmall?.copyWith(
                    color: AppColors.textPrimary,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 2),
                if (display != null)
                  Text.rich(
                    TextSpan(
                      children: [
                        TextSpan(
                          text: display.value,
                          style: textTheme.titleLarge?.copyWith(
                            color: AppColors.textPrimary,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                        if (display.unit != null)
                          TextSpan(
                            text: ' ${display.unit}',
                            style: textTheme.bodySmall?.copyWith(
                              color: AppColors.textSecondary,
                              fontWeight: FontWeight.w700,
                            ),
                          ),
                      ],
                    ),
                  )
                else
                  Text(
                    failed
                        ? l10n.googleHealthValueUnavailable
                        : l10n.googleHealthNoRecentValue,
                    style: _captionStyle(context),
                  ),
                if (display != null && value != null) ...[
                  const SizedBox(height: AppSpacing.xs),
                  Wrap(
                    spacing: AppSpacing.sm,
                    runSpacing: AppSpacing.xs,
                    crossAxisAlignment: WrapCrossAlignment.center,
                    children: [
                      Text(display.caption, style: _captionStyle(context)),
                      _OriginPill(origin: value.origin, metric: definition.key),
                    ],
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}

// Manual entries are marked distinctly from wearable measurements.
class _OriginPill extends StatelessWidget {
  const _OriginPill({required this.origin, required this.metric});

  final HealthDataOrigin origin;
  final String metric;

  @override
  Widget build(BuildContext context) {
    final manual = origin == HealthDataOrigin.manual;
    return _Pill(
      key: ValueKey('google-health-origin-$metric-${origin.name}'),
      label: healthOriginLabel(origin, AppLocalizations.of(context)),
      // Only wearable measurements get the watch icon.
      icon: switch (origin) {
        HealthDataOrigin.wearable => Icons.watch_outlined,
        HealthDataOrigin.manual => Icons.edit_outlined,
        HealthDataOrigin.phone => Icons.smartphone_outlined,
        HealthDataOrigin.derived ||
        HealthDataOrigin.other => Icons.cloud_outlined,
      },
      background: manual
          ? const Color(0xFFFFF0C2)
          : AppColors.teal.withValues(alpha: 0.12),
      foreground: manual ? const Color(0xFFB46A00) : AppColors.teal,
    );
  }
}

class _OtherMetricsCard extends StatelessWidget {
  const _OtherMetricsCard({required this.definitions, required this.status});

  final List<GoogleHealthMetricDefinition> definitions;
  final GoogleHealthStatus status;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return _Card(
      key: const ValueKey('google-health-other-metrics'),
      child: Column(
        children: [
          for (var index = 0; index < definitions.length; index++) ...[
            if (index > 0) const SizedBox(height: AppSpacing.sm),
            Row(
              children: [
                Icon(
                  googleHealthMetricIcon(definitions[index].key),
                  size: 20,
                  color: AppColors.textSecondary,
                ),
                const SizedBox(width: AppSpacing.sm),
                Expanded(
                  flex: 3,
                  child: Text(
                    googleHealthMetricLabel(definitions[index].key, l10n),
                    style: _bodyStyle(context),
                  ),
                ),
                const SizedBox(width: AppSpacing.sm),
                Flexible(
                  flex: 2,
                  child: Align(
                    alignment: AlignmentDirectional.centerEnd,
                    child: _AvailabilityPill(
                      metric: definitions[index].key,
                      availability: status.availabilityOf(
                        definitions[index].key,
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

class _AvailabilityPill extends StatelessWidget {
  const _AvailabilityPill({required this.metric, required this.availability});

  final String metric;
  final GoogleHealthAvailability availability;

  @override
  Widget build(BuildContext context) {
    final error = availability == GoogleHealthAvailability.error;
    return _Pill(
      key: ValueKey('google-health-availability-$metric-${availability.name}'),
      label: googleHealthAvailabilityLabel(
        availability,
        AppLocalizations.of(context),
      ),
      background: error ? const Color(0xFFFFE1EA) : const Color(0xFFE8EEF6),
      foreground: error ? const Color(0xFFE91E63) : AppColors.textSecondary,
    );
  }
}

class _Banner extends StatelessWidget {
  const _Banner({required this.message, required this.warning, super.key});

  final String message;
  final bool warning;

  @override
  Widget build(BuildContext context) {
    final accent = warning ? const Color(0xFFB46A00) : AppColors.blue;
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: warning
            ? const Color(0xFFFFF0C2)
            : AppColors.blue.withValues(alpha: 0.10),
        borderRadius: BorderRadius.circular(AppRadius.md),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(
            warning ? Icons.info_outline_rounded : Icons.check_circle_outline,
            color: accent,
            size: 20,
          ),
          const SizedBox(width: AppSpacing.sm),
          Expanded(
            child: Text(
              message,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w600,
                height: 1.35,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _Pill extends StatelessWidget {
  const _Pill({
    required this.label,
    required this.background,
    required this.foreground,
    this.icon,
    super.key,
  });

  final String label;
  final Color background;
  final Color foreground;
  final IconData? icon;

  @override
  Widget build(BuildContext context) {
    final iconData = icon;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(16),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (iconData != null) ...[
            Icon(iconData, size: 14, color: foreground),
            const SizedBox(width: 4),
          ],
          Flexible(
            child: Text(
              label,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.labelMedium?.copyWith(
                color: foreground,
                fontWeight: FontWeight.w700,
                height: 1.1,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _Card extends StatelessWidget {
  const _Card({required this.child, super.key});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: child,
    );
  }
}

class _SectionTitle extends StatelessWidget {
  const _SectionTitle(this.title);

  final String title;

  @override
  Widget build(BuildContext context) {
    return Text(
      title,
      style: Theme.of(context).textTheme.titleMedium?.copyWith(
        color: AppColors.textPrimary,
        fontWeight: FontWeight.w700,
      ),
    );
  }
}

TextStyle? _titleStyle(BuildContext context) {
  return Theme.of(context).textTheme.titleSmall?.copyWith(
    color: AppColors.textPrimary,
    fontWeight: FontWeight.w700,
  );
}

TextStyle? _bodyStyle(BuildContext context) {
  return Theme.of(context).textTheme.bodyMedium?.copyWith(
    color: AppColors.textPrimary,
    fontWeight: FontWeight.w600,
    height: 1.3,
  );
}

TextStyle? _captionStyle(BuildContext context) {
  return Theme.of(context).textTheme.bodySmall?.copyWith(
    color: AppColors.textSecondary,
    fontWeight: FontWeight.w600,
    height: 1.3,
  );
}
