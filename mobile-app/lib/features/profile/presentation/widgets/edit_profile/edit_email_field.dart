import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_text_field.dart';
import '../../../../../l10n/app_localizations.dart';

/// The account email: shown read-only (left to right, on a neutral fill,
/// with a lock) and a muted line saying it cannot be changed here.
class EditEmailField extends StatelessWidget {
  const EditEmailField({required this.controller, super.key});

  final TextEditingController controller;

  static const fieldKey = ValueKey('edit-email-field');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        AppTextField(
          key: fieldKey,
          controller: controller,
          label: l10n.email,
          labelPlacement: AppTextFieldLabel.above,
          enabled: false,
          readOnly: true,
          textDirection: TextDirection.ltr,
          keyboardType: TextInputType.emailAddress,
          fillColor: AppColors.neutralTint,
          suffixIcon: const Icon(
            Icons.lock_outline_rounded,
            key: ValueKey('edit-email-lock'),
            size: 18,
            color: AppColors.textTertiary,
          ),
        ),
        const SizedBox(height: 6),
        Text(l10n.editProfileEmailLocked, style: AppTextStyles.caption),
      ],
    );
  }
}
