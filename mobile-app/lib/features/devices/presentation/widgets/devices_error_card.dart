import 'package:flutter/material.dart';

import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../l10n/app_localizations.dart';

/// Shown when the connection status cannot be loaded. The sources stay
/// visible (with "Status unavailable"); this card offers the retry.
class DevicesErrorCard extends StatelessWidget {
  const DevicesErrorCard({required this.onRetry, super.key});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    return AppCard(
      key: const ValueKey('devices-error-card'),
      padding: EdgeInsets.zero,
      child: AppErrorState(
        title: AppLocalizations.of(context).unableToLoadDevices,
        icon: Icons.cloud_off_rounded,
        onRetry: onRetry,
        retryKey: const ValueKey('devices-error-retry'),
        dense: true,
      ),
    );
  }
}
