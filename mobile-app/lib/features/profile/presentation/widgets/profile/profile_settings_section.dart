import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_icon_tile.dart';
import '../../../../../core/widgets/app_list_group.dart';
import '../../../../../l10n/app_localizations.dart';
import 'profile_display_format.dart';
import 'profile_section.dart';

/// Settings rows: Privacy & consent, Privacy policy, Notifications & alerts
/// and, in debug builds only, the Design System preview.
class ProfileSettingsSection extends StatelessWidget {
  const ProfileSettingsSection({super.key});

  static const privacyKey = ValueKey('profile-settings-privacy');
  static const privacyPolicyKey = ValueKey('profile-settings-privacy-policy');
  static const notificationsKey = ValueKey('profile-settings-notifications');
  static const designSystemKey = ValueKey('profile-design-system-dev');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ProfileSection(
      title: l10n.settings,
      card: false,
      child: AppListGroup(
        children: [
          _SettingsRow(
            key: privacyKey,
            icon: Icons.shield_outlined,
            color: AppColors.brand,
            tint: AppColors.brandTint,
            label: l10n.privacyAndConsent,
            onTap: () => showProfileComingSoon(context),
          ),
          _SettingsRow(
            key: privacyPolicyKey,
            icon: Icons.description_outlined,
            color: AppColors.textSecondary,
            tint: AppColors.neutralTint,
            label: l10n.privacyPolicy,
            onTap: () => context.push(AppRoutes.privacyPolicy),
          ),
          _SettingsRow(
            key: notificationsKey,
            icon: Icons.notifications_none_rounded,
            color: AppColors.lowText,
            tint: AppColors.lowTint,
            label: l10n.notificationsAndAlerts,
            onTap: () => showProfileComingSoon(context),
          ),
          // Debug builds only; kDebugMode is const-false in release, so this
          // row is compiled out there.
          if (kDebugMode)
            _SettingsRow(
              key: designSystemKey,
              icon: Icons.palette_outlined,
              color: AppColors.textSecondary,
              tint: AppColors.neutralTint,
              label: l10n.designSystemDev,
              onTap: () => context.push(AppRoutes.devDesignSystem),
            ),
        ],
      ),
    );
  }
}

class _SettingsRow extends StatelessWidget {
  const _SettingsRow({
    required this.icon,
    required this.color,
    required this.tint,
    required this.label,
    required this.onTap,
    super.key,
  });

  final IconData icon;
  final Color color;
  final Color tint;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      child: AppListRow(
        onTap: onTap,
        leading: AppIconTile(icon: icon, color: color, tint: tint, size: 36),
        title: Text(label, style: AppTextStyles.itemTitle),
        // chevron_right mirrors itself in RTL (matchTextDirection).
        trailing: const Icon(
          Icons.chevron_right_rounded,
          color: AppColors.textTertiary,
        ),
      ),
    );
  }
}
