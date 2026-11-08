import 'package:flutter/material.dart';

import '../../../../l10n/app_localizations.dart';
import '../../domain/device_source.dart';
import '../widgets/device_source_details_scaffold.dart';

// Google Health / Fitbit source details. The connect action is enabled when
// the backend OAuth integration is available.
class GoogleHealthPage extends StatelessWidget {
  const GoogleHealthPage({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return DeviceSourceDetailsScaffold(
      source: DeviceSource.googleHealth,
      dataNote: l10n.googleHealthAvailabilityNote,
      steps: [
        l10n.googleHealthStep1,
        l10n.googleHealthStep2,
        l10n.googleHealthStep3,
      ],
      actionLabel: l10n.googleHealthConnect,
      actionIcon: Icons.link_rounded,
    );
  }
}
