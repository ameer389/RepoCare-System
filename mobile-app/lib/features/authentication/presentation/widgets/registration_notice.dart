import 'package:flutter/material.dart';

import '../../../../core/widgets/app_info_note.dart';
import '../../../../l10n/app_localizations.dart';

/// Tells the user why onboarding returned to Personal Info: some required
/// registration details are still missing. Shown as an info [AppInfoNote].
class RegistrationNotice extends StatelessWidget {
  const RegistrationNotice({super.key});

  @override
  Widget build(BuildContext context) {
    return AppInfoNote(
      key: const ValueKey('registration-notice'),
      text: AppLocalizations.of(context).registrationDraftIncomplete,
      liveRegion: true,
    );
  }
}

// Shows the [RegistrationNotice] as a floating message, so it stays visible
// on the step the user is sent back to.
void showIncompleteRegistrationNotice(BuildContext context) {
  ScaffoldMessenger.maybeOf(context)?.showSnackBar(
    const SnackBar(
      content: RegistrationNotice(),
      backgroundColor: Colors.transparent,
      elevation: 0,
      padding: EdgeInsets.zero,
    ),
  );
}
