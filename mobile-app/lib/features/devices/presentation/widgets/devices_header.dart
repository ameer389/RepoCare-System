import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../l10n/app_localizations.dart';

/// Title block of the Devices tab: the large "Devices" title, one muted line
/// explaining the screen and, when at least one source is connected, a green
/// "{n} connected" summary. No back button: Devices is a tab.
class DevicesHeader extends StatelessWidget {
  const DevicesHeader({this.connectedCount = 0, super.key});

  final int connectedCount;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        AppPageHeader(
          key: const ValueKey('devices-header'),
          showBack: false,
          largeTitle: l10n.devices,
          subtitle: l10n.devicesSubtitle,
        ),
        if (connectedCount > 0) ...[
          const SizedBox(height: 10),
          Row(
            key: const ValueKey('devices-connected-summary'),
            children: [
              Container(
                width: 8,
                height: 8,
                decoration: const BoxDecoration(
                  color: AppColors.normal,
                  shape: BoxShape.circle,
                ),
              ),
              const SizedBox(width: 8),
              Flexible(
                child: Text(
                  l10n.devicesConnectedCount(connectedCount),
                  style: AppTextStyles.label.copyWith(
                    color: AppColors.normalText,
                  ),
                ),
              ),
            ],
          ),
        ],
      ],
    );
  }
}
