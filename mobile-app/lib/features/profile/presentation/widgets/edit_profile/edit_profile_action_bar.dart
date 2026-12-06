import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/widgets/app_action_bar.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../core/widgets/app_info_note.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../controllers/profile_edit_controller.dart';
import '../../providers/profile_providers.dart';
import 'edit_profile_navigation.dart';

/// Sticky bar of Edit profile, at the bottom of the page (Edit profile has
/// no navigation): the save error (if any) above "Cancel" and
/// "Save changes". Save validates and submits through the controller; on
/// success it shows the confirmation and returns to Profile.
class EditProfileActionBar extends ConsumerWidget {
  const EditProfileActionBar({required this.state, super.key});

  final ProfileEditState state;

  static const barKey = ValueKey('edit-action-bar');
  static const saveKey = ValueKey('edit-save-button');
  static const cancelKey = ValueKey('edit-cancel-button');
  static const errorKey = ValueKey('edit-submit-error');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final submitError = state.submitError;

    return AppActionBar(
      key: barKey,
      clearNavigation: false,
      children: [
        if (submitError != null) ...[
          AppInfoNote(
            key: errorKey,
            tone: AppInfoNoteTone.error,
            icon: Icons.error_outline_rounded,
            text: submitError,
            liveRegion: true,
          ),
          const SizedBox(height: 10),
        ],
        Row(
          children: [
            Expanded(
              child: AppButton(
                key: cancelKey,
                label: l10n.cancel,
                variant: AppButtonVariant.secondary,
                onPressed: state.isSubmitting
                    ? null
                    : () => leaveEditProfile(
                        context,
                        ref.read(profileEditControllerProvider),
                      ),
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              flex: 2,
              child: AppButton(
                key: saveKey,
                label: l10n.saveChanges,
                useGradient: true,
                isLoading: state.isSubmitting,
                onPressed: () => _save(context, ref, l10n),
              ),
            ),
          ],
        ),
      ],
    );
  }

  Future<void> _save(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
  ) async {
    final success = await ref
        .read(profileEditControllerProvider.notifier)
        .submit(l10n);
    if (!success || !context.mounted) {
      return;
    }

    ScaffoldMessenger.of(
      context,
    ).showSnackBar(SnackBar(content: Text(l10n.profileUpdatedSuccessfully)));
    context.go(AppRoutes.profile);
  }
}
