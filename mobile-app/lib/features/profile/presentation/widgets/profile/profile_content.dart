import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../../core/theme/app_spacing.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../controllers/profile_controller.dart';
import '../../health_profile_labels.dart';
import '../../providers/profile_providers.dart';
import 'profile_completion_hint.dart';
import 'profile_header.dart';
import 'profile_health_grid.dart';
import 'profile_identity_card.dart';
import 'profile_language_section.dart';
import 'profile_lists_card.dart';
import 'profile_section.dart';
import 'profile_settings_section.dart';
import 'profile_sign_out_button.dart';
import 'profile_value_group.dart';

/// The loaded Profile screen, top to bottom: header, identity card, health
/// tiles (+ completion hint), the two list cards, settings, language and
/// sign out. Pull to refresh reloads the profile.
class ProfileContent extends ConsumerWidget {
  const ProfileContent({required this.state, super.key});

  final ProfileState state;

  static const listKey = ValueKey('profile-list');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final profile = state.profile;
    const sectionGap = SizedBox(height: AppSpacing.lg);

    return RefreshIndicator(
      onRefresh: () => ref.read(profileControllerProvider.notifier).refresh(),
      child: ListView(
        key: listKey,
        physics: const AlwaysScrollableScrollPhysics(),
        padding: EdgeInsets.fromLTRB(
          AppSpacing.screenPadding,
          AppSpacing.md,
          AppSpacing.screenPadding,
          DashboardBottomNavigation.scrollClearance(context),
        ),
        children: [
          const ProfileHeader(),
          const SizedBox(height: AppSpacing.md),
          ProfileIdentityCard(profile: profile),
          sectionGap,
          ProfileSection(
            title: l10n.profileHealthProfile,
            card: false,
            child: ProfileHealthGrid(profile: profile),
          ),
          if (state.hasMissingOptionalHealthDetails) ...[
            const SizedBox(height: 12),
            const ProfileCompletionHint(),
          ],
          sectionGap,
          ProfileListsCard(
            key: const ValueKey('profile-conditions-goals-card'),
            title: l10n.conditionsAndGoals,
            first: ProfileValueGroup(
              list: HealthProfileList.conditions,
              title: l10n.chronicConditions,
              values: profile.chronicConditions,
            ),
            second: ProfileValueGroup(
              list: HealthProfileList.goals,
              title: l10n.healthGoals,
              values: profile.healthGoals,
            ),
          ),
          sectionGap,
          ProfileListsCard(
            key: const ValueKey('profile-allergies-medications-card'),
            title: l10n.allergiesAndMedications,
            first: ProfileValueGroup(
              list: HealthProfileList.allergies,
              title: l10n.allergies,
              values: profile.allergies,
              missingText: l10n.noAllergiesAdded,
              missingKey: const ValueKey('missing-allergies-warning'),
            ),
            second: ProfileValueGroup(
              list: HealthProfileList.medications,
              title: l10n.medications,
              values: profile.medications,
              missingText: l10n.noMedicationsAdded,
              missingKey: const ValueKey('missing-medications-warning'),
            ),
          ),
          sectionGap,
          const ProfileSettingsSection(),
          sectionGap,
          const ProfileLanguageSection(),
          sectionGap,
          const ProfileSignOutButton(),
        ],
      ),
    );
  }
}
