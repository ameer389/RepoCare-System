import 'package:flutter/material.dart';

import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_segmented_tabs.dart';
import '../../../../../l10n/app_localizations.dart';
import 'profile_display_format.dart';
import 'profile_section.dart';

/// Language switch (العربية / English) with a line explaining that it
/// changes the whole app. In-app switching is not available yet, so picking
/// the other language shows "Coming soon", as before.
class ProfileLanguageSection extends StatelessWidget {
  const ProfileLanguageSection({super.key});

  static const arabicKey = ValueKey('profile-language-ar');
  static const englishKey = ValueKey('profile-language-en');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final isArabic = Directionality.of(context) == TextDirection.rtl;

    return ProfileSection(
      title: l10n.language,
      card: false,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          AppSegmentedTabs(
            key: const ValueKey('profile-language-tabs'),
            labels: [l10n.languageArabic, l10n.languageEnglish],
            segmentKeys: const [arabicKey, englishKey],
            selectedIndex: isArabic ? 0 : 1,
            onChanged: (_) => showProfileComingSoon(context),
          ),
          const SizedBox(height: AppSpacing.sm),
          Text(l10n.profileLanguageHint, style: AppTextStyles.caption),
        ],
      ),
    );
  }
}
