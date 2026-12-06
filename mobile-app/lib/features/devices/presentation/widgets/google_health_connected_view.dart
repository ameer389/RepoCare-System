import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_confirm_dialog.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/google_health_models.dart';
import '../../domain/device_source.dart';
import '../../domain/google_health_metrics.dart';
import '../controllers/google_health_controller.dart';
import '../providers/google_health_providers.dart';
import 'device_detail_frame.dart';
import 'device_status_chip.dart';
import 'google_health/google_health_account_card.dart';
import 'google_health/google_health_metric_grid.dart';
import 'google_health/google_health_other_metrics.dart';
import 'google_health/google_health_sync_card.dart';
import 'google_health_formatting.dart';

// Google Health screen for a linked account: sync, the latest value of every
// metric that has data, and the account. Everything shown comes from the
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

    return DeviceDetailFrame(
      title: l10n.googleHealthTitle,
      headerTrailing: DeviceStatusChip(
        status: needsReauth
            ? DeviceSourceStatus.reconnectRequired
            : DeviceSourceStatus.connected,
      ),
      onRefresh: controller.refresh,
      listKey: const ValueKey('google-health-connected'),
      children: [
        if (state.notice case final notice?) ...[
          AppInfoNote(
            key: const ValueKey('google-health-notice'),
            text: googleHealthNoticeMessage(notice, l10n),
            icon: googleHealthNoticeIsPositive(notice)
                ? Icons.check_circle_outline_rounded
                : Icons.info_outline_rounded,
            tone: googleHealthNoticeIsPositive(notice)
                ? AppInfoNoteTone.success
                : AppInfoNoteTone.warning,
            liveRegion: true,
          ),
          const SizedBox(height: 12),
        ],
        if (needsReauth) ...[
          AppInfoNote(
            key: const ValueKey('google-health-reconnect'),
            text: l10n.googleHealthReconnectNotice,
            icon: Icons.link_off_rounded,
            tone: AppInfoNoteTone.warning,
            action: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                AppButton(
                  key: const ValueKey('google-health-reconnect-action'),
                  label: l10n.googleHealthReconnect,
                  icon: Icons.link_rounded,
                  dense: true,
                  expand: false,
                  isLoading: state.connecting,
                  onPressed: state.busy
                      ? null
                      : () => unawaited(controller.connect()),
                ),
                if (state.connecting) ...[
                  const SizedBox(height: 6),
                  Text(
                    l10n.googleHealthConnectingHint,
                    style: AppTextStyles.micro,
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(height: 12),
        ],
        GoogleHealthSyncCard(
          state: state,
          now: now,
          onSync: needsReauth || state.connecting || state.disconnecting
              ? null
              : controller.sync,
        ),
        const SizedBox(height: AppSpacing.lg),
        AppSectionHeader(title: l10n.googleHealthYourData),
        const SizedBox(height: 10),
        if (withData.isEmpty)
          AppCard(
            padding: EdgeInsets.zero,
            child: AppEmptyState(
              key: const ValueKey('google-health-no-data'),
              title: l10n.googleHealthAvailabilityNoData,
              message: l10n.googleHealthNoDataYet,
              icon: Icons.insights_rounded,
              dense: true,
            ),
          )
        else
          GoogleHealthMetricGrid(
            definitions: withData,
            latest: state.latest,
            failed: state.failedValues,
            now: now,
          ),
        if (others.isNotEmpty) ...[
          const SizedBox(height: AppSpacing.lg),
          AppSectionHeader(title: l10n.googleHealthOtherData),
          const SizedBox(height: 10),
          GoogleHealthOtherMetrics(definitions: others, status: status),
        ],
        const SizedBox(height: AppSpacing.lg),
        GoogleHealthAccountCard(
          status: status,
          disconnecting: state.disconnecting,
          onDisconnect: state.busy
              ? null
              : () => unawaited(_confirmDisconnect(context, controller)),
        ),
        const SizedBox(height: AppSpacing.md),
        Text(
          l10n.googleHealthProvenanceNote,
          textAlign: TextAlign.center,
          style: AppTextStyles.caption,
        ),
        const SizedBox(height: 12),
        AppInfoNote(
          icon: Icons.health_and_safety_outlined,
          text: l10n.devicesInformationalNotice,
        ),
      ],
    );
  }
}

// Disconnect needs explicit confirmation; stored data is kept.
Future<void> _confirmDisconnect(
  BuildContext context,
  GoogleHealthController controller,
) async {
  final l10n = AppLocalizations.of(context);
  final confirmed = await showAppConfirmDialog(
    context,
    title: l10n.googleHealthDisconnectTitle,
    message: l10n.googleHealthDisconnectMessage,
    confirmLabel: l10n.googleHealthDisconnect,
    icon: Icons.link_off_rounded,
    destructive: true,
    dialogKey: const ValueKey('google-health-disconnect-dialog'),
    cancelKey: const ValueKey('google-health-disconnect-cancel'),
    confirmKey: const ValueKey('google-health-disconnect-confirm'),
  );
  if (confirmed) {
    await controller.disconnect();
  }
}
