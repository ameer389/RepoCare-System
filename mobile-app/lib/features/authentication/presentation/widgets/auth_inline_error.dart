import 'package:flutter/material.dart';

import '../../../../core/widgets/app_info_note.dart';

/// An authentication error (sign-in failed, registration not completed…) as
/// a red [AppInfoNote]; announced to screen readers when it appears.
class AuthInlineError extends StatelessWidget {
  const AuthInlineError(this.message, {super.key});

  final String message;

  @override
  Widget build(BuildContext context) {
    return AppInfoNote(
      text: message,
      tone: AppInfoNoteTone.error,
      icon: Icons.error_outline_rounded,
      liveRegion: true,
    );
  }
}
