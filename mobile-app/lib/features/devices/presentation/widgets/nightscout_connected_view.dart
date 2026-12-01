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
import '../../data/models/glucose_models.dart';
import '../../data/models/nightscout_models.dart';
import '../../domain/device_source.dart';
import '../controllers/nightscout_controller.dart';
import '../providers/nightscout_providers.dart';
import 'device_source_card.dart';
import 'devices_header.dart';
import 'glucose_chart.dart';
import 'glucose_formatting.dart';
import 'nightscout_connect_form.dart';
import 'nightscout_formatting.dart';

// Glucose Insights screen for a stored Nightscout connection: connection
// state, the latest reading with its measurement time and freshness, the last
// successful sync (shown separately), and the stored glucose history. Only
// stored values are shown; no statistics or estimates.
class NightscoutConnectedView extends ConsumerWidget {
  const NightscoutConnectedView({required this.state, super.key});

  final NightscoutState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(nightscoutControllerProvider.notifier);
    final now = ref.watch(nightscoutClockProvider)();
    final status = state.status;
    final authFailed = status.state == NightscoutConnectionState.authFailed;
    final connectError = state.connectError;
    final siteHost = status.siteHost;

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
                    key: const ValueKey('nightscout-connected'),
                    padding: devicesPagePadding,
                    children: [
                      DevicesHeader(
                        title: l10n.glucoseInsightsTitle,
                        onBack: () => context.canPop()
                            ? context.pop()
                            : context.go(AppRoutes.devices),
                      ),
                      const SizedBox(height: AppSpacing.lg),
                      DeviceSourceCard(
                        source: DeviceSource.glucoseInsights,
                        status: nightscoutSourceStatus(status),
                        lastSyncedAt: status.lastSyncAt,
                      ),
                      if (state.notice case final notice?) ...[
                        const SizedBox(height: AppSpacing.md),
                        _Banner(
                          key: const ValueKey('nightscout-notice'),
                          message: nightscoutNoticeMessage(notice, l10n),
                          warning: notice == NightscoutNotice.disconnectFailed,
                        ),
                      ],
                      if (authFailed) ...[
                        const SizedBox(height: AppSpacing.md),
                        _Banner(
                          key: const ValueKey('nightscout-auth-failed'),
                          message: l10n.nightscoutAuthFailedNotice,
                          warning: true,
                        ),
                        const SizedBox(height: AppSpacing.sm),
                        NightscoutConnectForm(
                          key: const ValueKey('nightscout-reconnect-form'),
                          submitLabel: l10n.nightscoutReconnect,
                          enabled: !state.busy,
                          loading: state.connecting,
                          initialSiteUrl: siteHost == null
                              ? null
                              : 'https://$siteHost',
                          errorMessage: connectError == null
                              ? null
                              : nightscoutErrorMessage(connectError, l10n),
                          onSubmit: (siteUrl, accessKey) => controller.connect(
                            siteUrl: siteUrl,
                            accessKey: accessKey,
                          ),
                          onOpenGuide: () => context.push(
                            AppRoutes.devicesGlucoseInsightsGuide,
                          ),
                        ),
                      ],
                      const SizedBox(height: AppSpacing.lg),
                      _LatestReadingCard(status: status, now: now),
                      const SizedBox(height: AppSpacing.md),
                      _SyncCard(
                        state: state,
                        onSync:
                            authFailed ||
                                state.connecting ||
                                state.disconnecting
                            ? null
                            : controller.sync,
                      ),
                      const SizedBox(height: AppSpacing.lg),
                      _SectionTitle(l10n.nightscoutHistoryTitle),
                      const SizedBox(height: AppSpacing.sm),
                      _HistoryCard(
                        state: state,
                        now: now,
                        onPeriod: (period) =>
                            unawaited(controller.selectPeriod(period)),
                      ),
                      const SizedBox(height: AppSpacing.md),
                      _ConnectionCard(
                        status: status,
                        disconnecting: state.disconnecting,
                        onDisconnect: state.busy
                            ? null
                            : () => unawaited(
                                _confirmDisconnect(context, controller),
                              ),
                      ),
                      const SizedBox(height: AppSpacing.lg),
                      _Banner(
                        key: const ValueKey('nightscout-safety-notice'),
                        message: l10n.glucoseInsightsSafetyNotice,
                        warning: false,
                        icon: Icons.info_outline_rounded,
                      ),
                      const SizedBox(height: AppSpacing.md),
                      Text(
                        l10n.nightscoutProvenanceNote,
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

// Disconnect needs explicit confirmation; stored data is kept.
Future<void> _confirmDisconnect(
  BuildContext context,
  NightscoutController controller,
) async {
  final l10n = AppLocalizations.of(context);
  final confirmed = await showDialog<bool>(
    context: context,
    builder: (dialogContext) => AlertDialog(
      key: const ValueKey('nightscout-disconnect-dialog'),
      title: Text(l10n.nightscoutDisconnectTitle),
      content: Text(l10n.nightscoutDisconnectMessage),
      actions: [
        TextButton(
          key: const ValueKey('nightscout-disconnect-cancel'),
          onPressed: () => Navigator.of(dialogContext).pop(false),
          child: Text(l10n.cancel),
        ),
        TextButton(
          key: const ValueKey('nightscout-disconnect-confirm'),
          onPressed: () => Navigator.of(dialogContext).pop(true),
          style: TextButton.styleFrom(foregroundColor: const Color(0xFFE91E63)),
          child: Text(l10n.nightscoutDisconnect),
        ),
      ],
    ),
  );
  if (confirmed == true) {
    await controller.disconnect();
  }
}

class _LatestReadingCard extends StatelessWidget {
  const _LatestReadingCard({required this.status, required this.now});

  final NightscoutStatus status;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = l10n.localeName;
    final reading = status.latestReading;

    if (reading == null) {
      final noData = status.state == NightscoutConnectionState.noData;
      return _Card(
        key: const ValueKey('nightscout-latest'),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              l10n.nightscoutLatestReadingTitle,
              style: _titleStyle(context),
            ),
            const SizedBox(height: AppSpacing.xs),
            Text(
              noData
                  ? l10n.nightscoutNoDataMessage
                  : l10n.nightscoutNoReadingYet,
              key: ValueKey(
                noData ? 'nightscout-no-data' : 'nightscout-no-reading',
              ),
              style: _bodyStyle(context),
            ),
          ],
        ),
      );
    }

    final current = nightscoutReadingIsCurrent(status, reading, now);
    final age = now.toUtc().difference(reading.recordedAt);
    final trend = reading.trend;
    final accent = current ? AppColors.textPrimary : AppColors.textSecondary;

    return _Card(
      key: const ValueKey('nightscout-latest'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  l10n.nightscoutLatestReadingTitle,
                  style: _titleStyle(context),
                ),
              ),
              Flexible(
                child: _Pill(
                  key: ValueKey(
                    current
                        ? 'nightscout-reading-current'
                        : 'nightscout-reading-not-current',
                  ),
                  label: current
                      ? l10n.nightscoutReadingCurrent
                      : l10n.nightscoutReadingNotCurrent,
                  background: current
                      ? const Color(0xFFD8F8E5)
                      : const Color(0xFFFFF0C2),
                  foreground: current
                      ? const Color(0xFF00833E)
                      : const Color(0xFFB46A00),
                ),
              ),
            ],
          ),
          const SizedBox(height: AppSpacing.sm),
          Wrap(
            crossAxisAlignment: WrapCrossAlignment.center,
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.xs,
            children: [
              Text(
                l10n.glucoseValueMgDl(formatMgDl(reading.valueMgDl, locale)),
                key: const ValueKey('nightscout-latest-value'),
                style: Theme.of(context).textTheme.headlineSmall?.copyWith(
                  color: accent,
                  fontWeight: FontWeight.w900,
                ),
              ),
              if (trend != null)
                Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Icon(trendIcon(trend), size: 20, color: accent),
                    const SizedBox(width: 4),
                    Text(trendLabel(trend, l10n), style: _bodyStyle(context)),
                  ],
                ),
            ],
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(
            l10n.nightscoutMeasuredAt(
              formatReadingTime(reading.recordedAt, now, locale),
            ),
            key: const ValueKey('nightscout-latest-time'),
            style: _bodyStyle(context),
          ),
          Text(
            nightscoutAgeLabel(age, l10n),
            key: const ValueKey('nightscout-latest-age'),
            style: _captionStyle(context),
          ),
          if (!current) ...[
            const SizedBox(height: AppSpacing.sm),
            Text(
              l10n.nightscoutReadingNotCurrentHint,
              key: const ValueKey('nightscout-not-current-hint'),
              style: _bodyStyle(context),
            ),
          ],
        ],
      ),
    );
  }
}

class _SyncCard extends StatelessWidget {
  const _SyncCard({required this.state, required this.onSync});

  final NightscoutState state;
  final Future<void> Function()? onSync;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = state.status;
    final lastSync = status.lastSyncAt;
    final feedback = state.feedback;
    final sync = onSync;

    return _Card(
      key: const ValueKey('nightscout-sync'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.nightscoutSyncTitle, style: _titleStyle(context)),
          const SizedBox(height: AppSpacing.xs),
          Text(
            nightscoutStateLabel(status.state, l10n),
            key: ValueKey('nightscout-state-${status.state.name}'),
            style: _bodyStyle(context),
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(
            lastSync == null
                ? l10n.nightscoutNeverSynced
                : l10n.nightscoutLastSuccessfulSync(
                    intl.DateFormat.yMMMd(
                      l10n.localeName,
                    ).add_jm().format(lastSync.toLocal()),
                  ),
            key: const ValueKey('nightscout-last-sync'),
            style: _bodyStyle(context),
          ),
          if (status.automaticSync == true) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(l10n.nightscoutAutomaticSync, style: _captionStyle(context)),
          ],
          const SizedBox(height: AppSpacing.md),
          AppButton(
            key: const ValueKey('nightscout-sync-now'),
            label: l10n.nightscoutSyncNow,
            icon: Icons.sync_rounded,
            isLoading: state.syncing,
            onPressed: sync == null || state.busy
                ? null
                : () => unawaited(sync()),
          ),
          if (feedback != null) ...[
            const SizedBox(height: AppSpacing.sm),
            _Banner(
              key: const ValueKey('nightscout-sync-feedback'),
              message: nightscoutSyncFeedbackMessage(feedback, l10n),
              warning: nightscoutSyncFeedbackIsWarning(feedback),
            ),
          ],
        ],
      ),
    );
  }
}

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({
    required this.state,
    required this.now,
    required this.onPeriod,
  });

  final NightscoutState state;
  final DateTime now;
  final ValueChanged<GlucosePeriod> onPeriod;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = state.history;

    final Widget content;
    if (state.loadingHistory) {
      content = const SizedBox(
        height: 120,
        child: Center(child: CircularProgressIndicator()),
      );
    } else if (state.historyFailed) {
      content = Text(
        l10n.nightscoutHistoryFailed,
        key: const ValueKey('nightscout-history-failed'),
        style: _bodyStyle(context),
      );
    } else if (history == null || history.readings.isEmpty) {
      content = Text(
        l10n.nightscoutHistoryEmpty,
        key: const ValueKey('nightscout-history-empty'),
        style: _bodyStyle(context),
      );
    } else {
      content = GlucoseChart(history: history, now: now);
    }

    return _Card(
      key: const ValueKey('nightscout-history'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.xs,
            children: [
              for (final period in GlucosePeriod.values)
                ChoiceChip(
                  key: ValueKey('nightscout-period-${period.apiValue}'),
                  label: Text(
                    l10n.nightscoutPeriodHours(period.duration.inHours),
                  ),
                  selected: state.period == period,
                  onSelected: (_) => onPeriod(period),
                ),
            ],
          ),
          const SizedBox(height: AppSpacing.md),
          content,
        ],
      ),
    );
  }
}

class _ConnectionCard extends StatelessWidget {
  const _ConnectionCard({
    required this.status,
    required this.disconnecting,
    required this.onDisconnect,
  });

  final NightscoutStatus status;
  final bool disconnecting;
  final VoidCallback? onDisconnect;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final connectedAt = status.connectedAt;
    final siteHost = status.siteHost;

    return _Card(
      key: const ValueKey('nightscout-connection'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.nightscoutSiteTitle, style: _titleStyle(context)),
          if (siteHost != null) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              siteHost,
              key: const ValueKey('nightscout-site-host'),
              textDirection: TextDirection.ltr,
              style: _bodyStyle(context),
            ),
          ],
          if (connectedAt != null) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.nightscoutConnectedSince(
                intl.DateFormat.yMMMd(
                  l10n.localeName,
                ).format(connectedAt.toLocal()),
              ),
              style: _captionStyle(context),
            ),
          ],
          const SizedBox(height: AppSpacing.md),
          AppButton(
            key: const ValueKey('nightscout-disconnect'),
            label: l10n.nightscoutDisconnect,
            icon: Icons.link_off_rounded,
            variant: AppButtonVariant.secondary,
            isLoading: disconnecting,
            onPressed: onDisconnect,
          ),
        ],
      ),
    );
  }
}

class _Banner extends StatelessWidget {
  const _Banner({
    required this.message,
    required this.warning,
    this.icon,
    super.key,
  });

  final String message;
  final bool warning;
  final IconData? icon;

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
            icon ??
                (warning
                    ? Icons.info_outline_rounded
                    : Icons.check_circle_outline),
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
    super.key,
  });

  final String label;
  final Color background;
  final Color foreground;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(16),
      ),
      child: Text(
        label,
        maxLines: 1,
        overflow: TextOverflow.ellipsis,
        style: Theme.of(context).textTheme.labelMedium?.copyWith(
          color: foreground,
          fontWeight: FontWeight.w900,
          height: 1.1,
        ),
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
        fontWeight: FontWeight.w800,
      ),
    );
  }
}

TextStyle? _titleStyle(BuildContext context) {
  return Theme.of(context).textTheme.titleSmall?.copyWith(
    color: AppColors.textPrimary,
    fontWeight: FontWeight.w800,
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
