import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../l10n/app_localizations.dart';

/// The splash headline in three runs: ink, brand, then the health accent.
class SplashHeadline extends StatelessWidget {
  const SplashHeadline({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Text.rich(
      key: const ValueKey('splash-headline'),
      textAlign: TextAlign.center,
      style: AppTextStyles.display.copyWith(fontWeight: FontWeight.w700),
      TextSpan(
        children: [
          TextSpan(text: l10n.splashTitleYourHealth),
          TextSpan(
            text: l10n.splashTitleIntelligently,
            style: const TextStyle(color: AppColors.brand),
          ),
          TextSpan(
            text: l10n.splashTitleUnderstood,
            style: const TextStyle(color: AppColors.normal),
          ),
        ],
      ),
    );
  }
}
