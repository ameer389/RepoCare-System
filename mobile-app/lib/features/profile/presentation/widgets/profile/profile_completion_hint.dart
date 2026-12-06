import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../core/widgets/app_info_note.dart';
import '../../../../../l10n/app_localizations.dart';

/// Amber note shown while optional health details (allergies, medications)
/// are missing, with an action that opens Edit profile.
class ProfileCompletionHint extends StatelessWidget {
  const ProfileCompletionHint({super.key});

  static const actionKey = ValueKey('profile-complete-button');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AppInfoNote(
      key: const ValueKey('profile-completion-hint'),
      tone: AppInfoNoteTone.warning,
      icon: Icons.assignment_late_outlined,
      text: l10n.addAllergiesAndMedicationsWhenAvailable,
      action: AppButton(
        key: actionKey,
        label: l10n.completeYourHealthProfile,
        variant: AppButtonVariant.secondary,
        dense: true,
        expand: false,
        onPressed: () => context.go(AppRoutes.profileEdit),
      ),
    );
  }
}
