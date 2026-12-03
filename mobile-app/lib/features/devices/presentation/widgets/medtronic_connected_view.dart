import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/medtronic_models.dart';
import '../../domain/device_source.dart';
import '../controllers/medtronic_controller.dart';
import '../providers/medtronic_providers.dart';
import 'device_source_card.dart';
import 'devices_header.dart';
import 'glucose_chart.dart';
import 'medtronic_connect_dialog.dart';
import 'medtronic_formatting.dart';

// Medtronic screen for an account that has (or had) a Medtronic link:
// connected, needing reauthentication, or disconnected. Stored history stays
// visible in every case. Everything shown comes from the backend; nothing is
// estimated, smoothed, or presented as current when it is not.
class MedtronicConnectedView extends ConsumerWidget {
  const MedtronicConnectedView({required this.state, super.key});

  final MedtronicState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(
      medtronicControllerProvider(ref.watch(medtronicAccountProvider)).notifier,
    );
    final now =
        ref.watch(medtronicNowProvider).value ??
        ref.read(medtronicClockProvider)();
    final connection = state.status.status;
    final connected = connection == MedtronicConnectionStatus.connected;
    final needsReauth = connection == MedtronicConnectionStatus.needsReauth;
    final disconnected = connection == MedtronicConnectionStatus.disconnected;

    Future<void> reconnect() async {
      final username = await showMedtronicConnectDialog(context);
      if (username != null) {
        await controller.connect(username);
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
                    key: const ValueKey('medtronic-connected'),
                    padding: devicesPagePadding,
                    children: [
                      DevicesHeader(
                        title: l10n.medtronicTitle,
                        onBack: () => context.canPop()
                            ? context.pop()
                            : context.go(AppRoutes.devices),
                      ),
                      const SizedBox(height: AppSpacing.lg),
                      DeviceSourceCard(
                        source: DeviceSource.medtronic,
                        status: medtronicSourceStatus(state.status),
                        lastSyncedAt: state.status.lastSyncAt,
                      ),
                      if (_firstSyncBanner(state, l10n) case final banner?) ...[
                        const SizedBox(height: AppSpacing.md),
                        banner,
                      ],
                      if (state.notice case final notice?) ...[
                        const SizedBox(height: AppSpacing.md),
                        _Banner(
                          key: const ValueKey('medtronic-notice'),
                          message: medtronicNoticeMessage(notice, l10n),
                          warning: !medtronicNoticeIsPositive(notice),
                        ),
                      ],
                      if (needsReauth || disconnected) ...[
                        const SizedBox(height: AppSpacing.md),
                        _Banner(
                          key: ValueKey(
                            needsReauth
                                ? 'medtronic-reauth-banner'
                                : 'medtronic-disconnected-banner',
                          ),
                          message: needsReauth
                              ? l10n.medtronicReconnectNotice
                              : l10n.medtronicDisconnectedBanner,
                          warning: true,
                        ),
                        const SizedBox(height: AppSpacing.sm),
                        AppButton(
                          key: const ValueKey('medtronic-reconnect-action'),
                          label: l10n.medtronicReconnect,
                          icon: Icons.link_rounded,
                          isLoading: state.connecting,
                          onPressed: state.busy
                              ? null
                              : () => unawaited(reconnect()),
                        ),
                        if (state.connecting) ...[
                          const SizedBox(height: AppSpacing.xs),
                          Text(
                            l10n.medtronicConnectingHint,
                            textAlign: TextAlign.center,
                            style: _captionStyle(context),
                          ),
                        ],
                      ],
                      const SizedBox(height: AppSpacing.lg),
                      _LatestCard(state: state, now: now),
                      const SizedBox(height: AppSpacing.md),
                      _HistoryCard(
                        state: state,
                        now: now,
                        onSelect: (period) =>
                            unawaited(controller.selectPeriod(period)),
                        onRetry: () =>
                            unawaited(controller.selectPeriod(state.period)),
                      ),
                      const SizedBox(height: AppSpacing.md),
                      _StatisticsCard(statistics: state.history?.statistics),
                      const SizedBox(height: AppSpacing.md),
                      _SyncCard(
                        state: state,
                        now: now,
                        onSync: connected && !state.busy
                            ? controller.sync
                            : null,
                      ),
                      if (connected || needsReauth) ...[
                        const SizedBox(height: AppSpacing.md),
                        _AccountCard(
                          status: state.status,
                          now: now,
                          disconnecting: state.disconnecting,
                          onDisconnect: state.busy
                              ? null
                              : () => unawaited(
                                  _confirmDisconnect(context, controller),
                                ),
                        ),
                      ],
                      const SizedBox(height: AppSpacing.lg),
                      Text(
                        l10n.medtronicDataNote,
                        textAlign: TextAlign.center,
                        style: _captionStyle(context),
                      ),
                      const SizedBox(height: AppSpacing.sm),
                      Text(
                        l10n.medtronicGlucoseNotice,
                        key: const ValueKey('medtronic-safety-notice'),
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

// A connected account whose first sync has not completed yet. With automatic
// sync the backend does it on its own (shown as in progress while the screen
// checks); otherwise the user is told to sync. Null when it does not apply.
Widget? _firstSyncBanner(MedtronicState state, AppLocalizations l10n) {
  if (!state.status.awaitingFirstSync) {
    return null;
  }
  if (state.firstSyncPending) {
    return _Banner(
      key: const ValueKey('medtronic-first-sync-pending'),
      message:
          '${l10n.medtronicFirstSyncPending} ${l10n.medtronicFirstSyncPendingHint}',
      warning: false,
      busy: true,
    );
  }
  return _Banner(
    key: ValueKey(
      state.firstSyncTimedOut
          ? 'medtronic-first-sync-slow'
          : 'medtronic-first-sync-manual',
    ),
    message: state.firstSyncTimedOut
        ? l10n.medtronicFirstSyncSlow
        : l10n.medtronicFirstSyncManual,
    warning: state.firstSyncTimedOut,
  );
}

// Disconnect needs explicit confirmation; stored readings are kept.
Future<void> _confirmDisconnect(
  BuildContext context,
  MedtronicController controller,
) async {
  final l10n = AppLocalizations.of(context);
  final confirmed = await showDialog<bool>(
    context: context,
    builder: (dialogContext) => AlertDialog(
      key: const ValueKey('medtronic-disconnect-dialog'),
      title: Text(l10n.medtronicDisconnectTitle),
      content: Text(l10n.medtronicDisconnectMessage),
      actions: [
        TextButton(
          key: const ValueKey('medtronic-disconnect-cancel'),
          onPressed: () => Navigator.of(dialogContext).pop(false),
          child: Text(l10n.cancel),
        ),
        TextButton(
          key: const ValueKey('medtronic-disconnect-confirm'),
          onPressed: () => Navigator.of(dialogContext).pop(true),
          style: TextButton.styleFrom(foregroundColor: const Color(0xFFE91E63)),
          child: Text(l10n.medtronicDisconnect),
        ),
      ],
    ),
  );
  if (confirmed == true) {
    await controller.disconnect();
  }
}

// ---- latest reading ---------------------------------------------------------------------------------------------

class _LatestCard extends StatelessWidget {
  const _LatestCard({required this.state, required this.now});

  final MedtronicState state;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = l10n.localeName;
    final latest = state.latest;
    final reading = latest?.reading;
    // Recomputed on every tick: the backend's age is only true at load time.
    final stale = latest?.staleAt(now) ?? true;
    final age = latest?.ageAt(now);

    return _Card(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _SectionTitle(l10n.medtronicLatestTitle),
          const SizedBox(height: AppSpacing.sm),
          if (state.latestFailed)
            Text(
              l10n.medtronicReadingUnavailable,
              key: const ValueKey('medtronic-latest-failed'),
              style: _bodyStyle(context),
            )
          else if (reading == null && state.firstSyncPending)
            Text(
              l10n.medtronicFirstSyncPending,
              key: const ValueKey('medtronic-latest-pending'),
              style: _bodyStyle(context),
            )
          else if (reading == null)
            Text(
              l10n.medtronicNoReading,
              key: const ValueKey('medtronic-latest-empty'),
              style: _bodyStyle(context),
            )
          else ...[
            Semantics(
              container: true,
              label: [
                l10n.medtronicValueMgDl(formatMgDl(reading.value, locale)),
                if (reading.trend case final trend?) trendLabel(trend, l10n),
                l10n.medtronicMeasuredAt(
                  formatReadingTime(reading.recordedAt, now, locale),
                ),
                if (stale) l10n.medtronicStale,
              ].join(', '),
              child: ExcludeSemantics(
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.end,
                  children: [
                    // Value and unit shrink together on narrow screens with
                    // large text instead of overflowing.
                    Expanded(
                      child: FittedBox(
                        fit: BoxFit.scaleDown,
                        alignment: AlignmentDirectional.centerStart,
                        child: Row(
                          crossAxisAlignment: CrossAxisAlignment.end,
                          children: [
                            Text(
                              formatMgDl(reading.value, locale),
                              key: const ValueKey('medtronic-latest-value'),
                              style: Theme.of(context).textTheme.displaySmall
                                  ?.copyWith(
                                    color: stale
                                        ? AppColors.textSecondary
                                        : AppColors.textPrimary,
                                    fontWeight: FontWeight.w700,
                                  ),
                            ),
                            const SizedBox(width: AppSpacing.xs),
                            Padding(
                              padding: const EdgeInsets.only(bottom: 6),
                              child: Text(
                                'mg/dL',
                                style: _captionStyle(context),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                    if (reading.trend case final trend?) ...[
                      const SizedBox(width: AppSpacing.sm),
                      Flexible(
                        child: Column(
                          key: ValueKey('medtronic-trend-${trend.name}'),
                          crossAxisAlignment: CrossAxisAlignment.end,
                          children: [
                            Icon(
                              trendIcon(trend),
                              size: 30,
                              color: AppColors.primary,
                            ),
                            Text(
                              trendLabel(trend, l10n),
                              textAlign: TextAlign.end,
                              maxLines: 2,
                              style: _captionStyle(context),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            ),
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.medtronicMeasuredAt(
                formatReadingTime(reading.recordedAt, now, locale),
              ),
              key: const ValueKey('medtronic-latest-time'),
              style: _bodyStyle(context),
            ),
            if (age != null)
              Text(
                formatAge(age.inMinutes, l10n),
                key: const ValueKey('medtronic-latest-age'),
                style: _captionStyle(context),
              ),
            if (stale) ...[
              const SizedBox(height: AppSpacing.sm),
              _Pill(
                key: const ValueKey('medtronic-stale'),
                label: l10n.medtronicStale,
                icon: Icons.schedule_rounded,
              ),
              const SizedBox(height: AppSpacing.xs),
              Text(l10n.medtronicStaleHint, style: _captionStyle(context)),
            ],
            if (reading.trend != null) ...[
              const SizedBox(height: AppSpacing.xs),
              Text(l10n.medtronicTrendReported, style: _captionStyle(context)),
            ],
          ],
        ],
      ),
    );
  }
}

// ---- history ----------------------------------------------------------------------------------------------------

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({
    required this.state,
    required this.now,
    required this.onSelect,
    required this.onRetry,
  });

  final MedtronicState state;
  final DateTime now;
  final ValueChanged<GlucosePeriod> onSelect;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = state.history;

    final Widget body;
    if (state.historyLoading) {
      body = const SizedBox(
        key: ValueKey('medtronic-history-loading'),
        height: 200,
        child: Center(child: CircularProgressIndicator()),
      );
    } else if (state.historyFailed || history == null) {
      body = Column(
        key: const ValueKey('medtronic-history-error'),
        children: [
          Text(l10n.medtronicHistoryError, style: _bodyStyle(context)),
          TextButton(
            key: const ValueKey('medtronic-history-retry'),
            onPressed: onRetry,
            child: Text(l10n.medtronicRetry),
          ),
        ],
      );
    } else if (history.readings.isEmpty) {
      body = SizedBox(
        key: const ValueKey('medtronic-history-empty'),
        height: 120,
        child: Center(
          child: Text(l10n.medtronicHistoryEmpty, style: _bodyStyle(context)),
        ),
      );
    } else {
      body = Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          GlucoseChart(history: history, now: now),
          const SizedBox(height: AppSpacing.xs),
          Text(l10n.medtronicChartGapNote, style: _captionStyle(context)),
          Text(l10n.medtronicChartRangeNote, style: _captionStyle(context)),
        ],
      );
    }

    return _Card(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _SectionTitle(l10n.medtronicHistoryTitle),
          const SizedBox(height: AppSpacing.sm),
          Wrap(
            spacing: AppSpacing.sm,
            children: [
              for (final period in GlucosePeriod.values)
                ChoiceChip(
                  key: ValueKey('medtronic-period-${period.apiValue}'),
                  label: Text(
                    l10n.medtronicPeriodHours(period.duration.inHours),
                  ),
                  selected: state.period == period,
                  onSelected: state.historyLoading
                      ? null
                      : (_) => onSelect(period),
                ),
            ],
          ),
          const SizedBox(height: AppSpacing.md),
          body,
        ],
      ),
    );
  }
}

// ---- statistics -------------------------------------------------------------------------------------------------

class _StatisticsCard extends StatelessWidget {
  const _StatisticsCard({required this.statistics});

  final GlucoseStatistics? statistics;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = l10n.localeName;
    final stats = statistics;
    String mg(double? value) => value == null
        ? '—'
        : l10n.medtronicValueMgDl(formatMgDl(value, locale));
    String pct(double? value) => value == null
        ? '—'
        : l10n.medtronicPercent(formatPercent(value, locale));

    return _Card(
      child: Column(
        key: const ValueKey('medtronic-statistics'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _SectionTitle(l10n.medtronicStatsTitle),
          const SizedBox(height: AppSpacing.sm),
          if (stats == null || stats.count == 0)
            Text(
              l10n.medtronicStatsNone,
              key: const ValueKey('medtronic-statistics-empty'),
              style: _bodyStyle(context),
            )
          else ...[
            Row(
              children: [
                _Stat(
                  key: const ValueKey('medtronic-stat-min'),
                  label: l10n.medtronicStatsMin,
                  value: mg(stats.min),
                ),
                _Stat(
                  key: const ValueKey('medtronic-stat-average'),
                  label: l10n.medtronicStatsAverage,
                  value: mg(stats.average),
                ),
                _Stat(
                  key: const ValueKey('medtronic-stat-max'),
                  label: l10n.medtronicStatsMax,
                  value: mg(stats.max),
                ),
              ],
            ),
            const SizedBox(height: AppSpacing.md),
            Text(l10n.medtronicStatsRangeTitle, style: _titleStyle(context)),
            const SizedBox(height: AppSpacing.xs),
            Row(
              children: [
                _Stat(
                  key: const ValueKey('medtronic-stat-below'),
                  label: l10n.medtronicStatsBelow(stats.rangeLowMgDl),
                  value: pct(stats.belowRangePercent),
                ),
                _Stat(
                  key: const ValueKey('medtronic-stat-in-range'),
                  label: l10n.medtronicStatsInRange(
                    stats.rangeLowMgDl,
                    stats.rangeHighMgDl,
                  ),
                  value: pct(stats.inRangePercent),
                ),
                _Stat(
                  key: const ValueKey('medtronic-stat-above'),
                  label: l10n.medtronicStatsAbove(stats.rangeHighMgDl),
                  value: pct(stats.aboveRangePercent),
                ),
              ],
            ),
            const SizedBox(height: AppSpacing.sm),
            Text(
              l10n.medtronicStatsRangeNote,
              key: const ValueKey('medtronic-range-note'),
              style: _captionStyle(context),
            ),
            if (stats.coveragePercent case final coverage?) ...[
              const SizedBox(height: AppSpacing.xs),
              Text(
                l10n.medtronicStatsCoverage(formatPercent(coverage, locale)),
                key: const ValueKey('medtronic-coverage'),
                style: _captionStyle(context),
              ),
            ],
          ],
        ],
      ),
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat({required this.label, required this.value, super.key});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Semantics(
        container: true,
        label: '$label: $value',
        child: ExcludeSemantics(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(label, style: _captionStyle(context), maxLines: 2),
              Text(value, style: _titleStyle(context)),
            ],
          ),
        ),
      ),
    );
  }
}

// ---- sync and account -------------------------------------------------------------------------------------------

class _SyncCard extends StatelessWidget {
  const _SyncCard({
    required this.state,
    required this.now,
    required this.onSync,
  });

  final MedtronicState state;
  final DateTime now;
  final Future<void> Function()? onSync;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final lastSync = state.status.lastSyncAt;
    final feedback = state.feedback;
    final sync = onSync;
    return _Card(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _SectionTitle(l10n.medtronicSyncTitle),
          const SizedBox(height: AppSpacing.xs),
          Text(
            state.status.automaticSync
                ? l10n.medtronicSyncAutomatic
                : l10n.medtronicSyncManualOnly,
            key: ValueKey(
              state.status.automaticSync
                  ? 'medtronic-sync-automatic'
                  : 'medtronic-sync-manual-only',
            ),
            style: _captionStyle(context),
          ),
          const SizedBox(height: AppSpacing.sm),
          Text(
            lastSync == null
                ? l10n.medtronicNeverSynced
                : l10n.medtronicLastSync(
                    formatReadingTime(lastSync, now, l10n.localeName),
                  ),
            key: const ValueKey('medtronic-last-sync'),
            style: _bodyStyle(context),
          ),
          if (state.status.lastSyncFailed) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.medtronicLastSyncFailed,
              key: const ValueKey('medtronic-last-sync-failed'),
              style: _captionStyle(context),
            ),
          ],
          const SizedBox(height: AppSpacing.md),
          AppButton(
            key: const ValueKey('medtronic-sync-action'),
            label: state.syncing
                ? l10n.medtronicSyncing
                : l10n.medtronicSyncNow,
            icon: Icons.sync_rounded,
            isLoading: state.syncing,
            variant: AppButtonVariant.secondary,
            onPressed: sync == null ? null : () => unawaited(sync()),
          ),
          if (feedback != null) ...[
            const SizedBox(height: AppSpacing.sm),
            _Banner(
              key: const ValueKey('medtronic-sync-feedback'),
              message: medtronicSyncFeedbackMessage(feedback, l10n),
              warning: !medtronicSyncFeedbackIsPositive(feedback),
            ),
          ],
        ],
      ),
    );
  }
}

class _AccountCard extends StatelessWidget {
  const _AccountCard({
    required this.status,
    required this.now,
    required this.disconnecting,
    required this.onDisconnect,
  });

  final MedtronicStatus status;
  final DateTime now;
  final bool disconnecting;
  final VoidCallback? onDisconnect;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final since = status.connectedAt;
    return _Card(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _SectionTitle(l10n.medtronicAccountTitle),
          if (since != null) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.medtronicConnectedSince(
                formatReadingTime(since, now, l10n.localeName),
              ),
              style: _bodyStyle(context),
            ),
          ],
          const SizedBox(height: AppSpacing.md),
          AppButton(
            key: const ValueKey('medtronic-disconnect-action'),
            label: l10n.medtronicDisconnect,
            icon: Icons.link_off_rounded,
            isLoading: disconnecting,
            variant: AppButtonVariant.secondary,
            onPressed: onDisconnect,
          ),
        ],
      ),
    );
  }
}

// ---- shared bits (same tokens as the Google Health screen) ------------------------------------------------------

class _Banner extends StatelessWidget {
  const _Banner({
    required this.message,
    required this.warning,
    this.busy = false,
    super.key,
  });

  final String message;
  final bool warning;
  final bool busy;

  @override
  Widget build(BuildContext context) {
    final accent = warning ? const Color(0xFFB46A00) : AppColors.blue;
    return Semantics(
      liveRegion: true,
      child: Container(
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
            if (busy)
              SizedBox(
                width: 20,
                height: 20,
                child: CircularProgressIndicator(
                  strokeWidth: 2.4,
                  color: accent,
                ),
              )
            else
              Icon(
                warning
                    ? Icons.info_outline_rounded
                    : Icons.check_circle_outline,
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
      ),
    );
  }
}

class _Pill extends StatelessWidget {
  const _Pill({required this.label, this.icon, super.key});

  final String label;
  final IconData? icon;

  @override
  Widget build(BuildContext context) {
    const foreground = Color(0xFFB46A00);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
      decoration: BoxDecoration(
        color: const Color(0xFFFFF0C2),
        borderRadius: BorderRadius.circular(16),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (icon case final iconData?) ...[
            Icon(iconData, size: 14, color: foreground),
            const SizedBox(width: 4),
          ],
          Text(
            label,
            style: Theme.of(context).textTheme.labelMedium?.copyWith(
              color: foreground,
              fontWeight: FontWeight.w700,
            ),
          ),
        ],
      ),
    );
  }
}

class _Card extends StatelessWidget {
  const _Card({required this.child});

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
    return Semantics(
      header: true,
      child: Text(
        title,
        style: Theme.of(context).textTheme.titleMedium?.copyWith(
          color: AppColors.textPrimary,
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}

TextStyle? _titleStyle(BuildContext context) => Theme.of(context)
    .textTheme
    .titleSmall
    ?.copyWith(color: AppColors.textPrimary, fontWeight: FontWeight.w700);

TextStyle? _bodyStyle(BuildContext context) =>
    Theme.of(context).textTheme.bodyMedium?.copyWith(
      color: AppColors.textPrimary,
      fontWeight: FontWeight.w600,
      height: 1.3,
    );

TextStyle? _captionStyle(BuildContext context) => Theme.of(
  context,
).textTheme.bodySmall?.copyWith(color: AppColors.textSecondary, height: 1.3);
