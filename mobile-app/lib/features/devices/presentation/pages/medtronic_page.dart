import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../l10n/app_localizations.dart';
import '../../data/medtronic_exception.dart';
import '../../domain/device_source.dart';
import '../providers/medtronic_providers.dart';
import '../widgets/device_source_details_scaffold.dart';
import '../widgets/medtronic_connect_dialog.dart';
import '../widgets/medtronic_connected_view.dart';
import '../widgets/medtronic_formatting.dart';

// Medtronic glucose source. An account with a Medtronic link (connected,
// needing reauthentication, or disconnected with stored history) shows its
// readings; otherwise the source description and the Connect action.
//
// The sign-in itself happens on Medtronic's page in the system browser; this
// screen never claims success until the backend reports CONNECTED.
class MedtronicPage extends ConsumerWidget {
  const MedtronicPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    // State is per signed-in account; another account never sees it.
    final provider = medtronicControllerProvider(
      ref.watch(medtronicAccountProvider),
    );
    final state = ref.watch(provider);
    final controller = ref.read(provider.notifier);
    final loaded = state.asData?.value;
    final l10n = AppLocalizations.of(context);

    if (loaded != null && loaded.status.status.hasHistory) {
      return MedtronicConnectedView(state: loaded);
    }

    final error = state.asError?.error;
    // 404: the integration is not enabled on this backend.
    final featureOff =
        error is MedtronicException &&
        error.kind == MedtronicErrorKind.notAvailable;
    final status = loaded != null
        ? medtronicSourceStatus(loaded.status)
        : featureOff
        ? DeviceSourceStatus.notConnected
        : state.hasError
        ? DeviceSourceStatus.unavailable
        : DeviceSourceStatus.checking;
    // Connect only once the backend confirmed the account is not connected.
    final canConnect = loaded != null && !loaded.busy;
    final notice = loaded?.notice;

    Future<void> connect() async {
      final username = await showMedtronicConnectDialog(context);
      if (username != null) {
        await controller.connect(username);
      }
    }

    return DeviceSourceDetailsScaffold(
      source: DeviceSource.medtronic,
      status: status,
      onRefresh: controller.refresh,
      onRetry: state.hasError && !featureOff ? controller.retry : null,
      safetyNotice: l10n.medtronicGlucoseNotice,
      steps: [l10n.medtronicStep1, l10n.medtronicStep2, l10n.medtronicStep3],
      actionLabel: l10n.medtronicLink,
      actionIcon: Icons.link_rounded,
      onAction: canConnect ? () => unawaited(connect()) : null,
      actionLoading: loaded?.connecting ?? false,
      actionHint: featureOff
          ? l10n.medtronicNotAvailable
          : loaded?.connecting == true
          ? l10n.medtronicConnectingHint
          : '',
      message: notice == null ? null : medtronicNoticeMessage(notice, l10n),
      messageIsWarning: notice == null || !medtronicNoticeIsPositive(notice),
    );
  }
}
