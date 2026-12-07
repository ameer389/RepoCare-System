import 'package:flutter/material.dart';

import '../../l10n/app_localizations.dart';
import '../theme/app_colors.dart';
import '../theme/app_radius.dart';
import '../theme/app_text_styles.dart';
import 'app_button.dart';
import 'app_icon_tile.dart';

/// Themed yes/no confirmation: icon tile, centred title and message, then
/// "Cancel" and the confirm action side by side.
///
/// [destructive] tints the icon red and makes the confirm action
/// [AppButtonVariant.destructive]; otherwise the icon is brand and the action
/// [AppButtonVariant.primary]. Pops `true` on confirm and `false` on cancel.
class AppConfirmDialog extends StatelessWidget {
  const AppConfirmDialog({
    required this.title,
    required this.confirmLabel,
    this.message,
    this.cancelLabel,
    this.icon = Icons.help_outline_rounded,
    this.destructive = false,
    this.confirmKey,
    this.cancelKey,
    super.key,
  });

  final String title;
  final String? message;
  final String confirmLabel;

  /// Defaults to `l10n.cancel`.
  final String? cancelLabel;
  final IconData icon;
  final bool destructive;

  /// Optional keys on the two actions (flows and tests find them by key).
  final Key? confirmKey;
  final Key? cancelKey;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      backgroundColor: AppColors.surface,
      surfaceTintColor: Colors.transparent,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppRadius.xl),
      ),
      icon: AppIconTile(
        icon: icon,
        color: destructive ? AppColors.highText : AppColors.brand,
        tint: destructive ? AppColors.highTint : AppColors.brandTint,
      ),
      title: Text(
        title,
        textAlign: TextAlign.center,
        style: AppTextStyles.title,
      ),
      content: message == null
          ? null
          : Text(
              message!,
              textAlign: TextAlign.center,
              style: AppTextStyles.bodySecondary,
            ),
      actionsPadding: const EdgeInsets.fromLTRB(20, 0, 20, 20),
      actions: [
        Row(
          children: [
            Expanded(
              child: AppButton(
                key: cancelKey,
                label: cancelLabel ?? l10n.cancel,
                variant: AppButtonVariant.secondary,
                onPressed: () => Navigator.of(context).pop(false),
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: AppButton(
                key: confirmKey,
                label: confirmLabel,
                variant: destructive
                    ? AppButtonVariant.destructive
                    : AppButtonVariant.primary,
                onPressed: () => Navigator.of(context).pop(true),
              ),
            ),
          ],
        ),
      ],
    );
  }
}

/// Shows an [AppConfirmDialog]; true only when the user confirms (a tap
/// outside or the back gesture counts as cancel).
Future<bool> showAppConfirmDialog(
  BuildContext context, {
  required String title,
  required String confirmLabel,
  String? message,
  String? cancelLabel,
  IconData icon = Icons.help_outline_rounded,
  bool destructive = false,
  Key? dialogKey,
  Key? confirmKey,
  Key? cancelKey,
}) async {
  final confirmed = await showDialog<bool>(
    context: context,
    builder: (_) => AppConfirmDialog(
      key: dialogKey,
      title: title,
      message: message,
      confirmLabel: confirmLabel,
      cancelLabel: cancelLabel,
      icon: icon,
      destructive: destructive,
      confirmKey: confirmKey,
      cancelKey: cancelKey,
    ),
  );
  return confirmed ?? false;
}
