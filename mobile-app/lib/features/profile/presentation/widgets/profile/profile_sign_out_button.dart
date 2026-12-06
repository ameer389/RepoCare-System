import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../providers/profile_providers.dart';

/// Signs out right away (no confirmation, as before) and returns to Splash;
/// shows a spinner while signing out and a message if it fails.
class ProfileSignOutButton extends ConsumerStatefulWidget {
  const ProfileSignOutButton({super.key});

  static const buttonKey = ValueKey('profile-sign-out-button');

  @override
  ConsumerState<ProfileSignOutButton> createState() =>
      _ProfileSignOutButtonState();
}

class _ProfileSignOutButtonState extends ConsumerState<ProfileSignOutButton> {
  bool _isSigningOut = false;

  @override
  Widget build(BuildContext context) {
    return AppButton(
      key: ProfileSignOutButton.buttonKey,
      label: AppLocalizations.of(context).signOut,
      icon: Icons.logout_rounded,
      variant: AppButtonVariant.destructiveSoft,
      isLoading: _isSigningOut,
      onPressed: _signOut,
    );
  }

  Future<void> _signOut() async {
    setState(() => _isSigningOut = true);

    try {
      await ref.read(profileControllerProvider.notifier).signOut();
      if (!mounted) {
        return;
      }
      context.go(AppRoutes.splash);
    } on Object {
      if (!mounted) {
        return;
      }
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(AppLocalizations.of(context).authErrorDefault)),
      );
    } finally {
      if (mounted) {
        setState(() => _isSigningOut = false);
      }
    }
  }
}
