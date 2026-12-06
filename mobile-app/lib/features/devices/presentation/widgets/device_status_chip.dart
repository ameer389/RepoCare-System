import 'package:flutter/material.dart';

import '../../../../core/widgets/app_status_chip.dart';
import '../../../../l10n/app_localizations.dart';
import '../../domain/device_source.dart';

/// Connection status of a source as a status pill (key
/// `device-status-<status>`): connected → green, checking → busy blue,
/// needs attention → amber, could not be loaded → red, the rest neutral.
///
/// With [comingSoon] (the RepoCare Band before pairing exists) the pill
/// reads "Coming soon" in the neutral tone (key `device-status-comingSoon`).
class DeviceStatusChip extends StatelessWidget {
  const DeviceStatusChip({
    required this.status,
    this.comingSoon = false,
    this.dense = false,
    super.key,
  });

  final DeviceSourceStatus status;
  final bool comingSoon;
  final bool dense;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    if (comingSoon) {
      return AppStatusChip.neutral(
        key: const ValueKey('device-status-comingSoon'),
        label: l10n.comingSoon,
        icon: Icons.schedule_rounded,
        dense: dense,
      );
    }
    return AppStatusChip(
      key: ValueKey('device-status-${status.name}'),
      tone: deviceStatusTone(status),
      label: deviceStatusLabel(status, l10n),
      busy: status == DeviceSourceStatus.checking,
      dense: dense,
    );
  }
}

/// Whether the source is linked and delivering data.
bool deviceStatusIsConnected(DeviceSourceStatus status) {
  return status == DeviceSourceStatus.connected ||
      status == DeviceSourceStatus.synced ||
      status == DeviceSourceStatus.lowBattery;
}

/// The RepoCare Band reads "Coming soon" until the backend reports a band
/// record: pairing is not available yet.
bool repoCareBandComingSoon(DeviceSourceStatus status) {
  return status == DeviceSourceStatus.notConnected;
}

AppStatusTone deviceStatusTone(DeviceSourceStatus status) {
  return switch (status) {
    DeviceSourceStatus.connected ||
    DeviceSourceStatus.synced => AppStatusTone.normal,
    DeviceSourceStatus.lowBattery ||
    DeviceSourceStatus.reconnectRequired => AppStatusTone.low,
    DeviceSourceStatus.unavailable => AppStatusTone.high,
    DeviceSourceStatus.checking => AppStatusTone.info,
    DeviceSourceStatus.notConnected ||
    DeviceSourceStatus.disconnected ||
    DeviceSourceStatus.unknown => AppStatusTone.neutral,
  };
}

String deviceStatusLabel(DeviceSourceStatus status, AppLocalizations l10n) {
  return switch (status) {
    DeviceSourceStatus.notConnected => l10n.deviceStatusNotConnected,
    DeviceSourceStatus.connected => l10n.deviceStatusConnected,
    DeviceSourceStatus.synced => l10n.deviceStatusSynced,
    DeviceSourceStatus.disconnected => l10n.deviceStatusDisconnected,
    DeviceSourceStatus.lowBattery => l10n.deviceStatusLowBattery,
    DeviceSourceStatus.reconnectRequired => l10n.deviceStatusReconnectRequired,
    DeviceSourceStatus.unknown => l10n.deviceStatusUnknown,
    DeviceSourceStatus.unavailable => l10n.deviceStatusUnavailable,
    DeviceSourceStatus.checking => l10n.deviceStatusChecking,
  };
}
