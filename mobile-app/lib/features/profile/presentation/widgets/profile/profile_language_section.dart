import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../../core/locale/app_locale_controller.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_segmented_tabs.dart';
import '../../../../../l10n/app_localizations.dart';
import 'profile_section.dart';

/// Language switch: "Auto" (follows the device), العربية, English, with a
/// line explaining that it changes the whole app. Picking one applies it
/// right away and is remembered across restarts.
class ProfileLanguageSection extends ConsumerWidget {
  const ProfileLanguageSection({super.key});

  static const systemKey = ValueKey('profile-language-system');
  static const arabicKey = ValueKey('profile-language-ar');
  static const englishKey = ValueKey('profile-language-en');

  static const _options = [
    AppLocalePreference.system,
    AppLocalePreference.ar,
    AppLocalePreference.en,
  ];

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final preference = ref.watch(appLocaleControllerProvider);

    return ProfileSection(
      title: l10n.language,
      card: false,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          AppSegmentedTabs(
            key: const ValueKey('profile-language-tabs'),
            labels: [
              l10n.languageSystem,
              l10n.languageArabic,
              l10n.languageEnglish,
            ],
            sublabels: [l10n.languageSystemHint, null, null],
            segmentKeys: const [systemKey, arabicKey, englishKey],
            selectedIndex: _options.indexOf(preference),
            onChanged: (index) => unawaited(
              ref
                  .read(appLocaleControllerProvider.notifier)
                  .select(_options[index]),
            ),
          ),
          const SizedBox(height: AppSpacing.sm),
          Text(l10n.profileLanguageHint, style: AppTextStyles.caption),
        ],
      ),
    );
  }
}
