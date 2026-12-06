import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_confirm_dialog.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/medtronic_models.dart';
import '../controllers/medtronic_controller.dart';
import '../providers/medtronic_providers.dart';
import 'device_detail_frame.dart';
import 'device_status_chip.dart';
import 'medtronic/medtronic_account_card.dart';
import 'medtronic/medtronic_first_sync_card.dart';
import 'medtronic/medtronic_history_card.dart';
import 'medtronic/medtronic_latest_hero.dart';
import 'medtronic/medtronic_statistics_card.dart';
import 'medtronic/medtronic_sync_card.dart';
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

    return DeviceDetailFrame(
      title: l10n.medtronicTitle,
      headerTrailing: DeviceStatusChip(
        status: medtronicSourceStatus(state.status),
      ),
      onRefresh: controller.refresh,
      listKey: const ValueKey('medtronic-connected'),
      children: [
        if (state.notice case final notice?) ...[
          AppInfoNote(
            key: const ValueKey('medtronic-notice'),
            text: medtronicNoticeMessage(notice, l10n),
            icon: medtronicNoticeIsPositive(notice)
                ? Icons.check_circle_outline_rounded
                : Icons.info_outline_rounded,
            tone: medtronicNoticeIsPositive(notice)
                ? AppInfoNoteTone.success
                : AppInfoNoteTone.warning,
            liveRegion: true,
          ),
          const SizedBox(height: 12),
        ],
        if (needsReauth || disconnected) ...[
          AppInfoNote(
            key: ValueKey(
              needsReauth
                  ? 'medtronic-reauth-banner'
                  : 'medtronic-disconnected-banner',
            ),
            text: needsReauth
                ? l10n.medtronicReconnectNotice
                : l10n.medtronicDisconnectedBanner,
            icon: Icons.link_off_rounded,
            tone: AppInfoNoteTone.warning,
            action: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                AppButton(
                  key: const ValueKey('medtronic-reconnect-action'),
                  label: l10n.medtronicReconnect,
                  icon: Icons.link_rounded,
                  dense: true,
                  expand: false,
                  isLoading: state.connecting,
                  onPressed: state.busy ? null : () => unawaited(reconnect()),
                ),
                if (state.connecting) ...[
                  const SizedBox(height: 6),
                  Text(
                    l10n.medtronicConnectingHint,
                    style: AppTextStyles.micro,
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(height: 12),
        ],
        if (medtronicFirstSyncCard(state, l10n) case final card?) ...[
          card,
          const SizedBox(height: 12),
        ],
        MedtronicLatestHero(state: state, now: now),
        const SizedBox(height: 12),
        AppInfoNote(
          key: const ValueKey('medtronic-safety-notice'),
          text: l10n.medtronicGlucoseNotice,
          icon: Icons.warning_amber_rounded,
          tone: AppInfoNoteTone.warning,
        ),
        const SizedBox(height: AppSpacing.md),
        MedtronicHistoryCard(
          state: state,
          now: now,
          onSelect: (period) => unawaited(controller.selectPeriod(period)),
          onRetry: () => unawaited(controller.selectPeriod(state.period)),
        ),
        const SizedBox(height: AppSpacing.md),
        MedtronicStatisticsCard(statistics: state.history?.statistics),
        const SizedBox(height: AppSpacing.md),
        MedtronicSyncCard(
          state: state,
          now: now,
          onSync: connected && !state.busy ? controller.sync : null,
        ),
        if (connected || needsReauth) ...[
          const SizedBox(height: AppSpacing.md),
          MedtronicAccountCard(
            status: state.status,
            now: now,
            disconnecting: state.disconnecting,
            onDisconnect: state.busy
                ? null
                : () => unawaited(_confirmDisconnect(context, controller)),
          ),
        ],
        const SizedBox(height: AppSpacing.md),
        Text(
          l10n.medtronicDataNote,
          textAlign: TextAlign.center,
          style: AppTextStyles.caption,
        ),
      ],
    );
  }
}

// Disconnect needs explicit confirmation; stored readings are kept.
Future<void> _confirmDisconnect(
  BuildContext context,
  MedtronicController controller,
) async {
  final l10n = AppLocalizations.of(context);
  final confirmed = await showAppConfirmDialog(
    context,
    title: l10n.medtronicDisconnectTitle,
    message: l10n.medtronicDisconnectMessage,
    confirmLabel: l10n.medtronicDisconnect,
    icon: Icons.link_off_rounded,
    destructive: true,
    dialogKey: const ValueKey('medtronic-disconnect-dialog'),
    cancelKey: const ValueKey('medtronic-disconnect-cancel'),
    confirmKey: const ValueKey('medtronic-disconnect-confirm'),
  );
  if (confirmed) {
    await controller.disconnect();
  }
}
