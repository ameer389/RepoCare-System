import 'package:flutter/material.dart';

import '../../../../l10n/app_localizations.dart';
import '../../domain/device_source.dart';
import '../widgets/device_source_details_scaffold.dart';

// RepoCare Band source details. Bluetooth pairing arrives with the hardware
// integration; until then the pair action stays disabled.
class RepoCareBandPage extends StatelessWidget {
  const RepoCareBandPage({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return DeviceSourceDetailsScaffold(
      source: DeviceSource.repoCareBand,
      steps: [
        l10n.repoCareBandStep1,
        l10n.repoCareBandStep2,
        l10n.repoCareBandStep3,
      ],
      actionLabel: l10n.repoCareBandPair,
      actionIcon: Icons.bluetooth_rounded,
    );
  }
}
