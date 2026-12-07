import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../l10n/app_localizations.dart';
import '../../domain/device_source.dart';
import '../controllers/repocare_band_controller.dart';
import '../providers/repocare_band_providers.dart';
import '../widgets/device_source_details_scaffold.dart';
import '../widgets/repocare_band_formatting.dart';
import '../widgets/repocare_band_live_view.dart';

// RepoCare Band source. Disconnected: the source description and Connect
// Band. Once a real BLE link exists (or is being re-established): the live
// view. "Connected" is only ever shown for a discovered and validated band.
class RepoCareBandPage extends ConsumerWidget {
  const RepoCareBandPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final band = ref.watch(repoCareBandControllerProvider);
    final controller = ref.read(repoCareBandControllerProvider.notifier);

    if (band.phase == BandPhase.connected ||
        band.phase == BandPhase.reconnecting) {
      return RepoCareBandLiveView(band: band);
    }

    final busy =
        band.phase == BandPhase.scanning || band.phase == BandPhase.connecting;
    final issue = band.issue;
    final reconnectAttempts = ref
        .watch(repoCareBandTimingsProvider)
        .reconnectDelays
        .length;

    return DeviceSourceDetailsScaffold(
      source: DeviceSource.repoCareBand,
      steps: [
        l10n.repoCareBandStep1,
        l10n.repoCareBandStep2,
        l10n.repoCareBandStep3,
      ],
      actionLabel: l10n.repoCareBandPair,
      actionIcon: Icons.bluetooth_rounded,
      onAction: busy ? null : () => unawaited(controller.connect()),
      actionLoading: busy,
      actionHint: busy
          ? bandStatusLabel(band, l10n, reconnectAttempts: reconnectAttempts)
          : band.isDemo
          ? l10n.bandDemoNotice
          : '',
      message: issue == null ? null : bandIssueMessage(issue, l10n),
    );
  }
}
