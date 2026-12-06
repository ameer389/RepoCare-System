import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_formatting.dart';
import '../../data/models/get_devices_response.dart';
import '../../domain/device_source.dart';
import 'device_source_card.dart';
import 'device_status_chip.dart';

/// Top card of a source that is not connected: identity, status pill, the
/// last sync and battery when the backend reported a device, and one plain
/// sentence of what connecting does.
class DeviceSourceHero extends StatelessWidget {
  const DeviceSourceHero({
    required this.source,
    required this.status,
    required this.now,
    this.device,
    super.key,
  });

  final DeviceSource source;
  final DeviceSourceStatus status;
  final DeviceModel? device;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final identity = deviceSourceIdentity(source);
    final lastSync = deviceLastSync(device, null);
    final battery = device?.batteryLevel;

    return AppCard(
      key: ValueKey('device-hero-${source.name}'),
      radius: AppRadius.xl,
      padding: const EdgeInsets.all(18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              AppIconTile(
                icon: identity.icon,
                color: identity.color,
                tint: identity.tint,
                size: 56,
                radius: 18,
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    BidiNameText(
                      deviceSourceTitle(source, l10n),
                      style: AppTextStyles.headlineSmall,
                    ),
                    Text(
                      deviceSourceSubtitle(source, l10n),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: AppTextStyles.caption.copyWith(
                        color: AppColors.textTertiary,
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.xs,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              DeviceStatusChip(
                status: status,
                comingSoon:
                    source == DeviceSource.repoCareBand &&
                    repoCareBandComingSoon(status),
              ),
              if (lastSync != null)
                Text(
                  l10n.deviceLastSynced(
                    bidiIsolate(
                      dashboardRelativeTime(lastSync.toLocal(), now, l10n),
                    ),
                  ),
                  key: const ValueKey('device-hero-last-sync'),
                  style: AppTextStyles.caption,
                ),
              if (battery != null) DeviceBatteryLevel(level: battery),
            ],
          ),
          const SizedBox(height: 12),
          Text(
            deviceSourceDescription(source, l10n),
            style: AppTextStyles.bodyLong,
          ),
        ],
      ),
    );
  }
}
