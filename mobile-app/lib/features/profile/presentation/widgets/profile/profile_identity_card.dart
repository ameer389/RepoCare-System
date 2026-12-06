import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_hero_card.dart';
import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/profile_model.dart';
import 'profile_avatar.dart';

/// The Profile screen's brand moment: a compact navy card with the avatar,
/// the full name, the email (always left to right) and, when known, the age
/// in a small glass pill.
class ProfileIdentityCard extends StatelessWidget {
  const ProfileIdentityCard({required this.profile, super.key});

  final ProfileModel profile;

  static const nameKey = ValueKey('profile-identity-name');
  static const emailKey = ValueKey('profile-identity-email');
  static const ageKey = ValueKey('profile-identity-age');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final name = profile.fullName.trim();
    final email = profile.email.trim();
    final age = profile.age;
    final rtl = Directionality.of(context) == TextDirection.rtl;

    return AppHeroCard(
      key: const ValueKey('profile-identity-card'),
      radius: AppRadius.xl,
      padding: const EdgeInsets.all(AppSpacing.screenPadding),
      child: Row(
        children: [
          ProfileAvatar(fullName: profile.fullName, onDark: true),
          const SizedBox(width: 14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                if (name.isEmpty)
                  Text(
                    l10n.notProvided,
                    key: nameKey,
                    style: AppTextStyles.headlineSmall.copyWith(
                      color: AppColors.onDark,
                    ),
                  )
                else
                  BidiNameText(
                    name,
                    key: nameKey,
                    style: AppTextStyles.headlineSmall.copyWith(
                      color: AppColors.onDark,
                    ),
                  ),
                const SizedBox(height: 2),
                // An address is always read left to right, also in Arabic.
                Text(
                  email.isEmpty ? l10n.notProvided : email,
                  key: emailKey,
                  textDirection: email.isEmpty ? null : TextDirection.ltr,
                  textAlign: rtl ? TextAlign.right : TextAlign.left,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.bodySmall.copyWith(
                    color: AppColors.onDarkSecondary,
                  ),
                ),
                if (age != null) ...[
                  const SizedBox(height: AppSpacing.sm),
                  AppStatusChip(
                    key: ageKey,
                    tone: AppStatusTone.neutral,
                    onDark: true,
                    label: bidiValueUnit('$age', l10n.yearsUnit),
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}
