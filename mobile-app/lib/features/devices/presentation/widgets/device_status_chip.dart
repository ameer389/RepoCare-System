import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../l10n/app_localizations.dart';
import '../../domain/device_source.dart';

// Status pill using the same palette as the existing report status pills.
class DeviceStatusChip extends StatelessWidget {
  const DeviceStatusChip({required this.status, super.key});

  final DeviceSourceStatus status;

  @override
  Widget build(BuildContext context) {
    final colors = _statusColors(status);

    return Container(
      key: ValueKey('device-status-${status.name}'),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
      decoration: BoxDecoration(
        color: colors.background,
        borderRadius: BorderRadius.circular(16),
      ),
      child: Text(
        _statusLabel(status, AppLocalizations.of(context)),
        maxLines: 1,
        overflow: TextOverflow.ellipsis,
        style: Theme.of(context).textTheme.labelMedium?.copyWith(
          color: colors.foreground,
          fontWeight: FontWeight.w900,
          height: 1.1,
        ),
      ),
    );
  }
}

({Color background, Color foreground}) _statusColors(
  DeviceSourceStatus status,
) {
  return switch (status) {
    DeviceSourceStatus.connected || DeviceSourceStatus.synced => (
      background: const Color(0xFFD8F8E5),
      foreground: const Color(0xFF00833E),
    ),
    DeviceSourceStatus.lowBattery || DeviceSourceStatus.reconnectRequired => (
      background: const Color(0xFFFFF0C2),
      foreground: const Color(0xFFB46A00),
    ),
    DeviceSourceStatus.disconnected => (
      background: const Color(0xFFFFE1EA),
      foreground: const Color(0xFFE91E63),
    ),
    DeviceSourceStatus.notConnected ||
    DeviceSourceStatus.unknown ||
    DeviceSourceStatus.unavailable ||
    DeviceSourceStatus.checking => (
      background: const Color(0xFFE8EEF6),
      foreground: AppColors.textSecondary,
    ),
  };
}

String _statusLabel(DeviceSourceStatus status, AppLocalizations l10n) {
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
