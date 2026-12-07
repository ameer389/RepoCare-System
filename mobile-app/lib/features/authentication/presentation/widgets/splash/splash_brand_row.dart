import 'package:flutter/material.dart';

import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../l10n/app_localizations.dart';
import '../auth_header.dart';

/// Top of the splash: the logo and name, with an "AI health" pill at the
/// end edge.
class SplashBrandRow extends StatelessWidget {
  const SplashBrandRow({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      children: [
        const RepoCareBrand(),
        const Spacer(),
        AppStatusChip.info(
          key: const ValueKey('splash-ai-badge'),
          label: l10n.splashAiHealthBadge,
          icon: Icons.auto_awesome_rounded,
          dense: true,
        ),
      ],
    );
  }
}
