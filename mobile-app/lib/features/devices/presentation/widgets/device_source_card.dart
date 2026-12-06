import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_gradients.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_formatting.dart';
import '../../data/models/get_devices_response.dart';
import '../../domain/device_source.dart';
import 'device_status_chip.dart';

/// One health data source on the Devices list: who it is, whether it is
/// connected and when it last synced, in one glance. Connected sources get a
/// soft green wash along their start edge.
///
/// Sync and battery details are shown only when the backend returned them.
class DeviceSourceCard extends StatelessWidget {
  const DeviceSourceCard({
    required this.source,
    required this.status,
    required this.now,
    this.onTap,
    this.device,
    this.lastSyncedAt,
    super.key,
  });

  final DeviceSource source;
  final DeviceSourceStatus status;
  final DeviceModel? device;
  final VoidCallback? onTap;

  /// Last sync of a provider without a device record (Google Health,
  /// Medtronic).
  final DateTime? lastSyncedAt;

  /// Reference time of the relative "last synced" text.
  final DateTime now;

  /// Widest the status pill may grow before its label is cut.
  static const double chipMaxWidth = 120;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final identity = deviceSourceIdentity(source);
    final connected = deviceStatusIsConnected(status);
    final comingSoon =
        source == DeviceSource.repoCareBand && repoCareBandComingSoon(status);
    final battery = device?.batteryLevel;

    return AppCard(
      key: ValueKey('device-source-${source.name}'),
      onTap: onTap,
      gradient: connected
          ? AppGradients.startEdgeTint(AppColors.normalTint)
          : null,
      borderColor: connected ? AppColors.normalTintBorder : null,
      padding: const EdgeInsetsDirectional.fromSTEB(14, 14, 10, 14),
      child: Row(
        children: [
          AppIconTile(
            icon: identity.icon,
            color: identity.color,
            tint: identity.tint,
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                BidiNameText(
                  deviceSourceTitle(source, l10n),
                  style: AppTextStyles.cardTitle.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                Text(
                  deviceSourceSubtitle(source, l10n),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.caption.copyWith(
                    color: AppColors.textTertiary,
                  ),
                ),
                const SizedBox(height: AppSpacing.xs),
                Text(
                  deviceStatusSentence(
                    source: source,
                    status: status,
                    lastSync: deviceLastSync(device, lastSyncedAt),
                    now: now,
                    l10n: l10n,
                  ),
                  key: ValueKey('device-status-line-${source.name}'),
                  style: AppTextStyles.bodySmall.copyWith(
                    color: connected
                        ? AppColors.normalText
                        : AppColors.textSecondary,
                  ),
                ),
                if (battery != null) ...[
                  const SizedBox(height: 2),
                  DeviceBatteryLevel(level: battery),
                ],
              ],
            ),
          ),
          const SizedBox(width: AppSpacing.sm),
          ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: chipMaxWidth),
            child: DeviceStatusChip(status: status, comingSoon: comingSoon),
          ),
          if (onTap != null) ...[
            const SizedBox(width: 2),
            const Icon(
              Icons.chevron_right_rounded,
              size: 22,
              color: AppColors.textTertiary,
            ),
          ],
        ],
      ),
    );
  }
}

/// Battery level as an icon and an LTR-isolated percentage ("76%"), read as
/// the full sentence ("Battery 76%") by screen readers.
class DeviceBatteryLevel extends StatelessWidget {
  const DeviceBatteryLevel({required this.level, super.key});

  final int level;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      label: l10n.deviceBatteryLevel(level),
      excludeSemantics: true,
      child: Row(
        key: const ValueKey('device-battery'),
        mainAxisSize: MainAxisSize.min,
        children: [
          const Icon(
            Icons.battery_std_rounded,
            size: 14,
            color: AppColors.textSecondary,
          ),
          const SizedBox(width: 4),
          BidiValueUnit(
            value: '$level',
            unit: '%',
            valueStyle: AppTextStyles.caption,
          ),
        ],
      ),
    );
  }
}

/// The source's last sync: the device record's when there is one, otherwise
/// the provider's.
DateTime? deviceLastSync(DeviceModel? device, DateTime? providerLastSync) {
  final recorded = DateTime.tryParse(device?.lastSyncAt ?? '');
  return recorded ?? providerLastSync;
}

/// One plain sentence under a source's name: when it last synced, what to do
/// next, or what it provides.
String deviceStatusSentence({
  required DeviceSource source,
  required DeviceSourceStatus status,
  required DateTime? lastSync,
  required DateTime now,
  required AppLocalizations l10n,
}) {
  if (source == DeviceSource.repoCareBand && repoCareBandComingSoon(status)) {
    return l10n.deviceBandComingSoonLine;
  }
  return switch (status) {
    DeviceSourceStatus.connected ||
    DeviceSourceStatus.synced ||
    DeviceSourceStatus.lowBattery =>
      lastSync == null
          ? l10n.deviceStatusLineNotSynced
          : l10n.deviceStatusLineConnected(
              bidiIsolate(dashboardRelativeTime(lastSync.toLocal(), now, l10n)),
            ),
    DeviceSourceStatus.reconnectRequired => l10n.deviceStatusLineReconnect,
    DeviceSourceStatus.disconnected => l10n.deviceStatusLineDisconnected,
    _ => deviceSourceProvides(source, l10n),
  };
}

/// Visual identity of a source: icon and colours of its tile.
({IconData icon, Color color, Color tint}) deviceSourceIdentity(
  DeviceSource source,
) {
  return switch (source) {
    DeviceSource.googleHealth => (
      icon: Icons.monitor_heart_outlined,
      color: AppColors.brand,
      tint: AppColors.brandTint,
    ),
    DeviceSource.repoCareBand => (
      icon: Icons.watch_outlined,
      color: AppColors.normal,
      tint: AppColors.normalTint,
    ),
    DeviceSource.medtronic => (
      icon: Icons.water_drop_outlined,
      color: AppColors.fluctuating,
      tint: AppColors.fluctuatingTint,
    ),
  };
}

String deviceSourceTitle(DeviceSource source, AppLocalizations l10n) {
  return switch (source) {
    DeviceSource.googleHealth => l10n.googleHealthTitle,
    DeviceSource.repoCareBand => l10n.repoCareBandTitle,
    DeviceSource.medtronic => l10n.medtronicTitle,
  };
}

String deviceSourceSubtitle(DeviceSource source, AppLocalizations l10n) {
  return switch (source) {
    DeviceSource.googleHealth => l10n.googleHealthSubtitle,
    DeviceSource.repoCareBand => l10n.repoCareBandSubtitle,
    DeviceSource.medtronic => l10n.medtronicSubtitle,
  };
}

String deviceSourceDescription(DeviceSource source, AppLocalizations l10n) {
  return switch (source) {
    DeviceSource.googleHealth => l10n.googleHealthDescription,
    DeviceSource.repoCareBand => l10n.repoCareBandDescription,
    DeviceSource.medtronic => l10n.medtronicDescription,
  };
}

/// What a source provides, in a few words.
String deviceSourceProvides(DeviceSource source, AppLocalizations l10n) {
  return switch (source) {
    DeviceSource.googleHealth => l10n.deviceProvidesGoogleHealth,
    DeviceSource.repoCareBand => l10n.deviceProvidesRepoCareBand,
    DeviceSource.medtronic => l10n.deviceProvidesMedtronic,
  };
}
