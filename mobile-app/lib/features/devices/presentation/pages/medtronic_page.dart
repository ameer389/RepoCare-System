import 'package:flutter/material.dart';

import '../../../../l10n/app_localizations.dart';
import '../../domain/device_source.dart';
import '../widgets/device_source_details_scaffold.dart';

// Medtronic glucose source details. Account linking arrives with the backend
// integration; until then the link action stays disabled.
class MedtronicPage extends StatelessWidget {
  const MedtronicPage({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return DeviceSourceDetailsScaffold(
      source: DeviceSource.medtronic,
      safetyNotice: l10n.medtronicGlucoseNotice,
      steps: [l10n.medtronicStep1, l10n.medtronicStep2, l10n.medtronicStep3],
      actionLabel: l10n.medtronicLink,
      actionIcon: Icons.link_rounded,
    );
  }
}
