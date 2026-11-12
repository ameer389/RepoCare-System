import 'package:flutter/material.dart';

import '../../../../l10n/app_localizations.dart';

// Tells the user why onboarding returned to Personal Info: some required
// registration details are still missing.
void showIncompleteRegistrationNotice(BuildContext context) {
  ScaffoldMessenger.maybeOf(context)?.showSnackBar(
    SnackBar(
      content: Text(AppLocalizations.of(context).registrationDraftIncomplete),
    ),
  );
}
