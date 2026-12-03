import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../l10n/app_localizations.dart';
import '../controllers/medtronic_controller.dart';

// Asks only for the CareLink USERNAME (required by CareLink in every data
// request). A password is never asked for: the user signs in on Medtronic's
// own page. Returns the trimmed username, or null when cancelled.
Future<String?> showMedtronicConnectDialog(BuildContext context) {
  return showDialog<String>(
    context: context,
    builder: (_) => const _MedtronicConnectDialog(),
  );
}

class _MedtronicConnectDialog extends StatefulWidget {
  const _MedtronicConnectDialog();

  @override
  State<_MedtronicConnectDialog> createState() =>
      _MedtronicConnectDialogState();
}

class _MedtronicConnectDialogState extends State<_MedtronicConnectDialog> {
  final _controller = TextEditingController();
  bool _showError = false;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  void _submit() {
    final username = _controller.text.trim();
    if (!isValidCareLinkUsername(username)) {
      setState(() => _showError = true);
      return;
    }
    Navigator.of(context).pop(username);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      key: const ValueKey('medtronic-connect-dialog'),
      title: Text(l10n.medtronicUsernameTitle),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.medtronicUsernameHint),
          const SizedBox(height: 12),
          TextField(
            key: const ValueKey('medtronic-username-field'),
            controller: _controller,
            autofocus: true,
            autocorrect: false,
            enableSuggestions: false,
            textInputAction: TextInputAction.done,
            keyboardType: TextInputType.emailAddress,
            autofillHints: const [AutofillHints.username],
            maxLength: 254,
            onSubmitted: (_) => _submit(),
            onChanged: (_) {
              if (_showError) {
                setState(() => _showError = false);
              }
            },
            decoration: InputDecoration(
              labelText: l10n.medtronicUsernameLabel,
              errorText: _showError ? l10n.medtronicUsernameInvalid : null,
              counterText: '',
            ),
          ),
          const SizedBox(height: 8),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Icon(
                Icons.lock_outline_rounded,
                size: 18,
                color: AppColors.textSecondary,
              ),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  l10n.medtronicPasswordNote,
                  key: const ValueKey('medtronic-password-note'),
                  style: Theme.of(context).textTheme.bodySmall?.copyWith(
                    color: AppColors.textSecondary,
                  ),
                ),
              ),
            ],
          ),
        ],
      ),
      actions: [
        TextButton(
          key: const ValueKey('medtronic-connect-cancel'),
          onPressed: () => Navigator.of(context).pop(),
          child: Text(l10n.cancel),
        ),
        TextButton(
          key: const ValueKey('medtronic-connect-continue'),
          onPressed: _submit,
          child: Text(l10n.medtronicContinue),
        ),
      ],
    );
  }
}
