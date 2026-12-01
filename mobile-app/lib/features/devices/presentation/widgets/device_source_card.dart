import 'package:flutter/material.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/get_devices_response.dart';
import '../../domain/device_source.dart';
import 'device_status_chip.dart';

// One health data source on the Devices screen. Sync and battery details are
// shown only when the backend returned them for a linked device. Without
// onTap the card is a static summary (used at the top of detail screens).
class DeviceSourceCard extends StatelessWidget {
  const DeviceSourceCard({
    required this.source,
    required this.status,
    this.onTap,
    this.device,
    this.lastSyncedAt,
    super.key,
  });

  final DeviceSource source;
  final DeviceSourceStatus status;
  final DeviceModel? device;
  final VoidCallback? onTap;
  // Last sync of a provider without a device record (Google Health,
  // Glucose Insights).
  final DateTime? lastSyncedAt;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;
    final colors = deviceSourceColors(source);
    final details = _details(l10n);

    return Container(
      key: ValueKey('device-source-${source.name}'),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: Material(
        color: Colors.transparent,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        child: InkWell(
          onTap: onTap,
          borderRadius: BorderRadius.circular(AppRadius.lg),
          child: Padding(
            padding: const EdgeInsets.all(AppSpacing.md),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Container(
                  width: 56,
                  height: 56,
                  decoration: BoxDecoration(
                    color: colors.background,
                    borderRadius: BorderRadius.circular(AppRadius.md),
                  ),
                  child: Icon(
                    deviceSourceIcon(source),
                    color: colors.accent,
                    size: 28,
                  ),
                ),
                const SizedBox(width: AppSpacing.md),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        deviceSourceTitle(source, l10n),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: textTheme.titleMedium?.copyWith(
                          color: AppColors.textPrimary,
                          fontWeight: FontWeight.w900,
                          height: 1.05,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        deviceSourceSubtitle(source, l10n),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: textTheme.bodySmall?.copyWith(
                          color: colors.accent,
                          fontWeight: FontWeight.w800,
                          height: 1.1,
                        ),
                      ),
                      const SizedBox(height: AppSpacing.sm),
                      Text(
                        deviceSourceDescription(source, l10n),
                        style: textTheme.bodyMedium?.copyWith(
                          color: AppColors.textSecondary,
                          fontWeight: FontWeight.w600,
                          height: 1.3,
                        ),
                      ),
                      const SizedBox(height: AppSpacing.sm),
                      Wrap(
                        spacing: AppSpacing.sm,
                        runSpacing: AppSpacing.xs,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          DeviceStatusChip(status: status),
                          for (final detail in details)
                            Text(
                              detail,
                              style: textTheme.bodySmall?.copyWith(
                                color: AppColors.textSecondary,
                                fontWeight: FontWeight.w700,
                                height: 1.1,
                              ),
                            ),
                        ],
                      ),
                    ],
                  ),
                ),
                if (onTap != null) ...[
                  const SizedBox(width: AppSpacing.xs),
                  const Padding(
                    padding: EdgeInsets.only(top: AppSpacing.md),
                    child: Icon(
                      Icons.chevron_right_rounded,
                      color: AppColors.textSecondary,
                    ),
                  ),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }

  List<String> _details(AppLocalizations l10n) {
    final linkedDevice = device;
    if (linkedDevice == null) {
      final syncedAt = lastSyncedAt;
      return [
        if (syncedAt != null)
          l10n.deviceLastSynced(
            intl.DateFormat.yMMMd(
              l10n.localeName,
            ).add_jm().format(syncedAt.toLocal()),
          ),
      ];
    }

    final lastSync = DateTime.tryParse(linkedDevice.lastSyncAt ?? '');
    final battery = linkedDevice.batteryLevel;

    return [
      if (lastSync != null)
        l10n.deviceLastSynced(
          intl.DateFormat.yMMMd(
            l10n.localeName,
          ).add_jm().format(lastSync.toLocal()),
        ),
      if (battery != null) l10n.deviceBatteryLevel(battery),
    ];
  }
}

// Source colors reuse the accents of the existing reading cards.
({Color background, Color accent}) deviceSourceColors(DeviceSource source) {
  return switch (source) {
    DeviceSource.googleHealth => (
      background: AppColors.sky.withValues(alpha: 0.12),
      accent: AppColors.blue,
    ),
    DeviceSource.repoCareBand => (
      background: AppColors.teal.withValues(alpha: 0.12),
      accent: AppColors.teal,
    ),
    DeviceSource.glucoseInsights => (
      background: AppColors.blue.withValues(alpha: 0.10),
      accent: AppColors.primary,
    ),
  };
}

IconData deviceSourceIcon(DeviceSource source) {
  return switch (source) {
    DeviceSource.googleHealth => Icons.monitor_heart_outlined,
    DeviceSource.repoCareBand => Icons.watch_outlined,
    DeviceSource.glucoseInsights => Icons.water_drop_outlined,
  };
}

String deviceSourceTitle(DeviceSource source, AppLocalizations l10n) {
  return switch (source) {
    DeviceSource.googleHealth => l10n.googleHealthTitle,
    DeviceSource.repoCareBand => l10n.repoCareBandTitle,
    DeviceSource.glucoseInsights => l10n.glucoseInsightsTitle,
  };
}

String deviceSourceSubtitle(DeviceSource source, AppLocalizations l10n) {
  return switch (source) {
    DeviceSource.googleHealth => l10n.googleHealthSubtitle,
    DeviceSource.repoCareBand => l10n.repoCareBandSubtitle,
    DeviceSource.glucoseInsights => l10n.glucoseInsightsSubtitle,
  };
}

String deviceSourceDescription(DeviceSource source, AppLocalizations l10n) {
  return switch (source) {
    DeviceSource.googleHealth => l10n.googleHealthDescription,
    DeviceSource.repoCareBand => l10n.repoCareBandDescription,
    DeviceSource.glucoseInsights => l10n.glucoseInsightsDescription,
  };
}
