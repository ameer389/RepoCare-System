import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_confirm_dialog.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/nightscout_models.dart';
import '../../domain/device_source.dart';
import '../controllers/nightscout_controller.dart';
import '../providers/nightscout_providers.dart';
import '../providers/glucose_data_providers.dart';
import '../providers/glucose_meal_providers.dart';
import 'carelink_import_entry.dart';
import 'device_detail_frame.dart';
import 'device_source_hero.dart';
import 'glucose_formatting.dart';
import 'nightscout_connect_form.dart';
import 'nightscout_formatting.dart';

// Data Sources screen for a stored Nightscout connection: connection state,
// the last successful sync and Sync now, reconnect after an access problem,
// disconnect, and the CareLink CSV import. The glucose data itself is shown on
// the Glucose Insights views (Overview, Trends, Meals).
class NightscoutConnectedView extends ConsumerWidget {
  const NightscoutConnectedView({required this.state, super.key});

  final NightscoutState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(nightscoutControllerProvider.notifier);
    final status = state.status;
    final authFailed = status.state == NightscoutConnectionState.authFailed;
    final connectError = state.connectError;
    final siteHost = status.siteHost;

    return DeviceDetailFrame(
      title: l10n.glucoseDataSourcesTitle,
      listKey: const ValueKey('nightscout-connected'),
      fallbackRoute: AppRoutes.devicesGlucoseInsights,
      // The status is shown once, in the source hero below.
      onRefresh: () => _refreshAll(ref, controller),
      onVisibleAgain: controller.refresh,
      // The reconnect form has text fields.
      hideNavigationWhileTyping: authFailed,
      children: [
        DeviceSourceHero(
          source: DeviceSource.glucoseInsights,
          status: nightscoutSourceStatus(status),
          now: ref.watch(nightscoutClockProvider)(),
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
            initialSiteUrl: siteHost == null ? null : 'https://$siteHost',
            errorMessage: connectError == null
                ? null
                : nightscoutErrorMessage(connectError, l10n),
            onSubmit: (siteUrl, accessKey) =>
                controller.connect(siteUrl: siteUrl, accessKey: accessKey),
            onOpenGuide: () =>
                context.push(AppRoutes.devicesGlucoseInsightsGuide),
          ),
        ],
        const SizedBox(height: AppSpacing.lg),
        _SyncCard(
          state: state,
          onSync: authFailed || state.connecting || state.disconnecting
              ? null
              : controller.sync,
        ),
        const SizedBox(height: AppSpacing.md),
        const CareLinkImportEntry(),
        const SizedBox(height: AppSpacing.md),
        _ConnectionCard(
          status: status,
          disconnecting: state.disconnecting,
          onDisconnect: state.busy
              ? null
              : () => unawaited(_confirmDisconnect(context, controller)),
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
    );
  }
}

// Pull to refresh: the connection and the stored sources.
Future<void> _refreshAll(WidgetRef ref, NightscoutController controller) async {
  ref.invalidate(glucoseSourcesProvider);
  ref.invalidate(mealPromptsProvider);
  await controller.refresh();
}

// Disconnect needs explicit confirmation; stored data is kept.
Future<void> _confirmDisconnect(
  BuildContext context,
  NightscoutController controller,
) async {
  final l10n = AppLocalizations.of(context);
  final confirmed = await showAppConfirmDialog(
    context,
    title: l10n.nightscoutDisconnectTitle,
    message: l10n.nightscoutDisconnectMessage,
    confirmLabel: l10n.nightscoutDisconnect,
    icon: Icons.link_off_rounded,
    destructive: true,
    dialogKey: const ValueKey('nightscout-disconnect-dialog'),
    cancelKey: const ValueKey('nightscout-disconnect-cancel'),
    confirmKey: const ValueKey('nightscout-disconnect-confirm'),
  );
  if (confirmed) {
    await controller.disconnect();
  }
}

// The latest stored Nightscout reading with its measurement time and
// freshness (Overview). No trend arrow: a direction reported by the uploader
// is not computed or verified by RepoCare.
class NightscoutLatestReadingCard extends StatelessWidget {
  const NightscoutLatestReadingCard({
    required this.status,
    required this.now,
    super.key,
  });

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
                child: AppStatusChip(
                  key: ValueKey(
                    current
                        ? 'nightscout-reading-current'
                        : 'nightscout-reading-not-current',
                  ),
                  label: current
                      ? l10n.nightscoutReadingCurrent
                      : l10n.nightscoutReadingNotCurrent,
                  tone: current
                      ? AppStatusTone.normal
                      : AppStatusTone.fluctuating,
                  dense: true,
                ),
              ),
            ],
          ),
          const SizedBox(height: AppSpacing.sm),
          Text(
            l10n.glucoseValueMgDl(formatMgDl(reading.valueMgDl, locale)),
            key: const ValueKey('nightscout-latest-value'),
            style: AppTextStyles.metricL.copyWith(color: accent),
          ),
          Text(
            l10n.glucoseOverviewLatestSource(l10n.glucoseSourceNightscout),
            key: const ValueKey('nightscout-latest-source'),
            style: _captionStyle(context),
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
    return AppInfoNote(
      text: message,
      icon:
          icon ??
          (warning
              ? Icons.info_outline_rounded
              : Icons.check_circle_outline_rounded),
      tone: warning
          ? AppInfoNoteTone.warning
          : icon == null
          ? AppInfoNoteTone.success
          : AppInfoNoteTone.info,
      liveRegion: icon == null,
    );
  }
}

class _Card extends StatelessWidget {
  const _Card({required this.child, super.key});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    // The shared design-system card, full width.
    return SizedBox(
      width: double.infinity,
      child: AppCard(child: child),
    );
  }
}

TextStyle? _titleStyle(BuildContext context) => AppTextStyles.itemTitle;

TextStyle? _bodyStyle(BuildContext context) => AppTextStyles.body;

TextStyle? _captionStyle(BuildContext context) => AppTextStyles.caption;
