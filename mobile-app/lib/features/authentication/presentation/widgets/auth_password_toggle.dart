import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../l10n/app_localizations.dart';

/// Show / hide button at the end of a password field (the only icon there;
/// the lock sits at the start).
class AuthPasswordToggle extends StatelessWidget {
  const AuthPasswordToggle({
    required this.obscured,
    required this.onPressed,
    super.key,
  });

  final bool obscured;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return IconButton(
      tooltip: obscured ? l10n.showPasswordTooltip : l10n.hidePasswordTooltip,
      onPressed: onPressed,
      icon: Icon(
        obscured ? Icons.visibility_outlined : Icons.visibility_off_outlined,
        size: 20,
        color: AppColors.textSecondary,
      ),
    );
  }
}
