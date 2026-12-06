import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_text_field.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../utils/auth_error_messages.dart';
import '../utils/auth_form_validators.dart';
import 'auth_inline_error.dart';

/// Sends a password reset link for [email] (already trimmed and valid).
typedef PasswordResetSender = Future<void> Function(String email);

/// Opens the "Reset your password" sheet. [initialEmail] prefills the field
/// when it is a valid address; [send] is called once per accepted submit.
Future<void> showForgotPasswordSheet(
  BuildContext context, {
  required PasswordResetSender send,
  String initialEmail = '',
}) {
  return showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => ForgotPasswordSheet(initialEmail: initialEmail, send: send),
  );
}

/// Content of [showForgotPasswordSheet] (themed like `AppTextEntrySheet`;
/// lifts itself above the keyboard).
///
/// Form: title, one line, an email field (LTR, email keyboard) and "Send
/// link" with a spinner. Validation uses the login rules and messages; a
/// failure shows the auth error inside the sheet. Once sent, the sheet
/// switches to a success state that names the address and offers "Done".
class ForgotPasswordSheet extends StatefulWidget {
  const ForgotPasswordSheet({
    required this.send,
    this.initialEmail = '',
    super.key,
  });

  final PasswordResetSender send;
  final String initialEmail;

  static const emailFieldKey = ValueKey('forgot-password-email-field');
  static const sendKey = ValueKey('forgot-password-send');
  static const successKey = ValueKey('forgot-password-success');
  static const doneKey = ValueKey('forgot-password-done');
  static const errorKey = ValueKey('forgot-password-error');

  @override
  State<ForgotPasswordSheet> createState() => _ForgotPasswordSheetState();
}

class _ForgotPasswordSheetState extends State<ForgotPasswordSheet> {
  late final TextEditingController _controller;
  bool _sending = false;
  String? _emailError;
  String? _sendError;

  /// The address the link went to; non-null once sent.
  String? _sentTo;

  @override
  void initState() {
    super.initState();
    final initial = widget.initialEmail.trim();
    _controller = TextEditingController(
      text: isValidEmail(initial) ? initial : '',
    );
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (_sending) return;
    final l10n = AppLocalizations.of(context);
    final email = _controller.text.trim();
    final emailError = email.isEmpty
        ? l10n.validationEmailRequired
        : !isValidEmail(email)
        ? l10n.validationInvalidEmail
        : null;
    if (emailError != null) {
      setState(() {
        _emailError = emailError;
        _sendError = null;
      });
      return;
    }

    setState(() {
      _emailError = null;
      _sendError = null;
      _sending = true;
    });
    try {
      await widget.send(email);
      if (!mounted) return;
      setState(() => _sentTo = email);
    } on Object catch (error) {
      if (!mounted) return;
      setState(() => _sendError = authErrorMessage(error, l10n));
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final sentTo = _sentTo;
    return Padding(
      padding: EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        0,
        AppSpacing.screenPadding,
        AppSpacing.md + MediaQuery.viewInsetsOf(context).bottom,
      ),
      child: AnimatedSize(
        duration: const Duration(milliseconds: 180),
        curve: Curves.easeOut,
        alignment: Alignment.topCenter,
        child: sentTo == null ? _form(context) : _success(context, sentTo),
      ),
    );
  }

  Widget _form(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Semantics(
          header: true,
          child: Text(l10n.forgotPasswordTitle, style: AppTextStyles.title),
        ),
        const SizedBox(height: AppSpacing.xs),
        Text(l10n.forgotPasswordSubtitle, style: AppTextStyles.bodySecondary),
        const SizedBox(height: AppSpacing.md),
        AppTextField(
          key: ForgotPasswordSheet.emailFieldKey,
          controller: _controller,
          label: l10n.email,
          labelPlacement: AppTextFieldLabel.above,
          hint: l10n.emailHint,
          prefixIcon: Icons.mail_outline_rounded,
          keyboardType: TextInputType.emailAddress,
          textInputAction: TextInputAction.send,
          textDirection: TextDirection.ltr,
          autocorrect: false,
          enableSuggestions: false,
          autofillHints: const [AutofillHints.email],
          autofocus: _controller.text.isEmpty,
          enabled: !_sending,
          errorText: _emailError,
          onChanged: (_) {
            if (_emailError != null || _sendError != null) {
              setState(() {
                _emailError = null;
                _sendError = null;
              });
            }
          },
          onSubmitted: (_) => _submit(),
        ),
        if (_sendError != null) ...[
          const SizedBox(height: 12),
          AuthInlineError(_sendError!, key: ForgotPasswordSheet.errorKey),
        ],
        const SizedBox(height: AppSpacing.md),
        AppButton(
          key: ForgotPasswordSheet.sendKey,
          label: l10n.forgotPasswordSend,
          useGradient: true,
          isLoading: _sending,
          onPressed: _submit,
        ),
      ],
    );
  }

  Widget _success(BuildContext context, String email) {
    final l10n = AppLocalizations.of(context);
    return Column(
      key: ForgotPasswordSheet.successKey,
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const SizedBox(height: AppSpacing.sm),
        const Center(
          child: AppIconTile(
            icon: Icons.check_rounded,
            color: AppColors.normalText,
            tint: AppColors.normalTint,
            size: 56,
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        Semantics(
          header: true,
          liveRegion: true,
          child: Text(
            l10n.forgotPasswordSuccessTitle,
            textAlign: TextAlign.center,
            style: AppTextStyles.title,
          ),
        ),
        const SizedBox(height: AppSpacing.xs),
        Text(
          l10n.forgotPasswordSuccessBody(bidiLtrIsolate(email)),
          textAlign: TextAlign.center,
          style: AppTextStyles.bodySecondary,
        ),
        const SizedBox(height: AppSpacing.lg),
        AppButton(
          key: ForgotPasswordSheet.doneKey,
          label: l10n.done,
          onPressed: () => Navigator.of(context).pop(),
        ),
      ],
    );
  }
}
