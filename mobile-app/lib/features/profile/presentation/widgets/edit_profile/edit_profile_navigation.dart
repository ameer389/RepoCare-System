import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/widgets/app_confirm_dialog.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../controllers/profile_edit_controller.dart';

/// Key of the discard dialog's confirm action.
const editDiscardConfirmKey = ValueKey('edit-discard-confirm');

/// Key of the discard dialog's "Stay" action.
const editDiscardStayKey = ValueKey('edit-discard-stay');

/// Leaves Edit profile for Profile. With unsaved changes the user first
/// confirms discarding them ("Stay" keeps the form).
Future<void> leaveEditProfile(
  BuildContext context,
  ProfileEditState state,
) async {
  if (!state.hasUnsavedChanges) {
    context.go(AppRoutes.profile);
    return;
  }

  final l10n = AppLocalizations.of(context);
  final shouldDiscard = await showAppConfirmDialog(
    context,
    title: l10n.discardChanges,
    message: l10n.youHaveUnsavedChanges,
    confirmLabel: l10n.discard,
    cancelLabel: l10n.stay,
    icon: Icons.edit_off_outlined,
    destructive: true,
    confirmKey: editDiscardConfirmKey,
    cancelKey: editDiscardStayKey,
  );
  if (shouldDiscard && context.mounted) {
    context.go(AppRoutes.profile);
  }
}
