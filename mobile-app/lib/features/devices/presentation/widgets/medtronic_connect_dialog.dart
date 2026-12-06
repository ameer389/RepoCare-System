import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_text_field.dart';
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
    return Dialog(
      key: const ValueKey('medtronic-connect-dialog'),
      backgroundColor: AppColors.surface,
      surfaceTintColor: Colors.transparent,
      insetPadding: const EdgeInsets.symmetric(
        horizontal: AppSpacing.screenPadding,
        vertical: AppSpacing.lg,
      ),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppRadius.xl),
      ),
      child: SingleChildScrollView(
        padding: const EdgeInsets.all(20),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const Center(
              child: AppIconTile(
                icon: Icons.water_drop_outlined,
                color: AppColors.fluctuating,
                tint: AppColors.fluctuatingTint,
              ),
            ),
            const SizedBox(height: 14),
            Text(
              l10n.medtronicUsernameTitle,
              textAlign: TextAlign.center,
              style: AppTextStyles.title,
            ),
            const SizedBox(height: 6),
            Text(
              l10n.medtronicUsernameHint,
              textAlign: TextAlign.center,
              style: AppTextStyles.bodySecondary,
            ),
            const SizedBox(height: AppSpacing.md),
            // A username or email reads left to right, also in Arabic.
            AppTextField(
              key: const ValueKey('medtronic-username-field'),
              controller: _controller,
              label: l10n.medtronicUsernameLabel,
              prefixIcon: Icons.person_outline_rounded,
              errorText: _showError ? l10n.medtronicUsernameInvalid : null,
              autofocus: true,
              autocorrect: false,
              enableSuggestions: false,
              textInputAction: TextInputAction.done,
              keyboardType: TextInputType.emailAddress,
              autofillHints: const [AutofillHints.username],
              textDirection: TextDirection.ltr,
              maxLength: 254,
              showCounter: false,
              onSubmitted: (_) => _submit(),
              onChanged: (_) {
                if (_showError) {
                  setState(() => _showError = false);
                }
              },
            ),
            const SizedBox(height: 12),
            AppInfoNote(
              key: const ValueKey('medtronic-password-note'),
              text: l10n.medtronicPasswordNote,
              icon: Icons.lock_outline_rounded,
            ),
            const SizedBox(height: 20),
            Row(
              children: [
                Expanded(
                  child: AppButton(
                    key: const ValueKey('medtronic-connect-cancel'),
                    label: l10n.cancel,
                    variant: AppButtonVariant.secondary,
                    onPressed: () => Navigator.of(context).pop(),
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: AppButton(
                    key: const ValueKey('medtronic-connect-continue'),
                    label: l10n.medtronicContinue,
                    onPressed: _submit,
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}
