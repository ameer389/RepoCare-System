import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';

// Small inline error text used by authentication forms.
class AuthInlineError extends StatelessWidget {
  const AuthInlineError(this.message, {super.key});

  final String message;

  @override
  Widget build(BuildContext context) {
    return Text(
      message,
      style: Theme.of(context).textTheme.bodySmall?.copyWith(
        color: AppColors.error,
        fontWeight: FontWeight.w700,
        height: 1.25,
      ),
    );
  }
}
