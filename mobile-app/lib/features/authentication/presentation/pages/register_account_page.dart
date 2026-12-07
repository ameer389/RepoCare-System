import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_text_field.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../../core/validation/profile_contract_validation.dart';
import '../providers/auth_providers.dart';
import '../utils/auth_error_messages.dart';
import '../utils/auth_form_validators.dart';
import '../widgets/auth_feature_card.dart';
import '../widgets/auth_header.dart';
import '../widgets/auth_inline_error.dart';
import '../widgets/auth_password_toggle.dart';
import '../widgets/auth_scaffold.dart';
import '../widgets/auth_step_indicator.dart';
import '../widgets/auth_title_block.dart';

// Register Step 1 collects account details for a new user.
class RegisterAccountPage extends ConsumerStatefulWidget {
  const RegisterAccountPage({super.key});

  @override
  ConsumerState<RegisterAccountPage> createState() =>
      _RegisterAccountPageState();
}

class _RegisterAccountPageState extends ConsumerState<RegisterAccountPage> {
  final TextEditingController _fullNameController = TextEditingController();
  final TextEditingController _emailController = TextEditingController();
  final TextEditingController _passwordController = TextEditingController();
  final TextEditingController _confirmPasswordController =
      TextEditingController();
  bool _isCreatingAccount = false;
  bool _obscurePassword = true;
  bool _obscureConfirmPassword = true;
  String? _fullNameError;
  String? _emailError;
  String? _passwordError;
  String? _confirmPasswordError;
  String? _authError;

  @override
  void dispose() {
    _fullNameController.dispose();
    _emailController.dispose();
    _passwordController.dispose();
    _confirmPasswordController.dispose();
    super.dispose();
  }

  bool _validateAccountForm(AppLocalizations l10n) {
    final fullName = _fullNameController.text.trim();
    final email = _emailController.text.trim();
    final password = _passwordController.text;
    final confirmPassword = _confirmPasswordController.text;
    String? fullNameError;
    String? emailError;
    String? passwordError;
    String? confirmPasswordError;

    if (fullName.isEmpty) {
      fullNameError = l10n.validationFullNameRequired;
    } else if (!ProfileContractValidation.name(fullName)) {
      fullNameError = l10n.validationNameTooLong;
    }
    if (email.isEmpty) {
      emailError = l10n.validationEmailRequired;
    } else if (!isValidEmail(email)) {
      emailError = l10n.validationInvalidEmail;
    }
    if (password.isEmpty) {
      passwordError = l10n.validationPasswordRequired;
    }
    if (confirmPassword.isEmpty) {
      confirmPasswordError = l10n.validationConfirmPasswordRequired;
    } else if (password != confirmPassword) {
      confirmPasswordError = l10n.validationPasswordsDoNotMatch;
    }

    setState(() {
      _fullNameError = fullNameError;
      _emailError = emailError;
      _passwordError = passwordError;
      _confirmPasswordError = confirmPasswordError;
      _authError = null;
    });

    return fullNameError == null &&
        emailError == null &&
        passwordError == null &&
        confirmPasswordError == null;
  }

  Future<void> _createAccount() async {
    final l10n = AppLocalizations.of(context);
    if (!_validateAccountForm(l10n)) {
      return;
    }

    final fullName = _fullNameController.text.trim();
    final email = _emailController.text.trim();

    setState(() {
      _isCreatingAccount = true;
      _authError = null;
    });

    try {
      await ref
          .read(authRepositoryProvider)
          .createUserWithEmailAndPassword(
            email: email,
            password: _passwordController.text,
            displayName: fullName,
          );

      ref
          .read(authOnboardingDraftProvider.notifier)
          .saveAccount(fullName: fullName, email: email);

      if (!mounted) {
        return;
      }

      context.go('/register/personal');
    } on Object catch (error) {
      if (!mounted) {
        return;
      }

      setState(() => _authError = authErrorMessage(error, l10n));
    } finally {
      if (mounted) {
        setState(() => _isCreatingAccount = false);
      }
    }
  }

  void _clearFullNameError() {
    if (_fullNameError == null && _authError == null) {
      return;
    }

    setState(() {
      _fullNameError = null;
      _authError = null;
    });
  }

  void _clearEmailError() {
    if (_emailError == null && _authError == null) {
      return;
    }

    setState(() {
      _emailError = null;
      _authError = null;
    });
  }

  void _clearPasswordError() {
    if (_passwordError == null &&
        _confirmPasswordError == null &&
        _authError == null) {
      return;
    }

    setState(() {
      _passwordError = null;
      _confirmPasswordError = null;
      _authError = null;
    });
  }

  void _clearConfirmPasswordError() {
    if (_confirmPasswordError == null && _authError == null) {
      return;
    }

    setState(() {
      _confirmPasswordError = null;
      _authError = null;
    });
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return AuthScaffold(
      // Header and progress show where the user is in registration.
      header: AuthHeader(
        title: l10n.registerStepLabel(1, 3),
        onBack: () => context.go('/splash'),
      ),
      bottom: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          if (_authError != null) ...[
            AuthInlineError(
              _authError!,
              key: const ValueKey('register-auth-error'),
            ),
            const SizedBox(height: 12),
          ],
          AppButton(
            key: const ValueKey('register-next-button'),
            label: l10n.continueButton,
            icon: Icons.arrow_forward_rounded,
            iconPosition: AppButtonIconPosition.trailing,
            useGradient: true,
            isLoading: _isCreatingAccount,
            onPressed: _createAccount,
          ),
        ],
      ),
      children: [
        const AuthStepIndicator(currentStep: 1),
        const SizedBox(height: AppSpacing.lg),
        AuthFeatureCard(
          icon: Icons.lock_outline_rounded,
          title: l10n.secureAccountTitle,
          description: l10n.secureAccountDescription,
        ),
        const SizedBox(height: AppSpacing.lg),
        // Intro copy explains the account setup step.
        AuthTitleBlock(
          title: l10n.registerAccountTitle,
          subtitle: l10n.registerAccountSubtitle,
        ),
        const SizedBox(height: 20),
        // Form controllers hold account values sent to Firebase Auth.
        AppTextField(
          key: const ValueKey('register-full-name-field'),
          controller: _fullNameController,
          label: l10n.fullName,
          labelPlacement: AppTextFieldLabel.above,
          hint: l10n.fullNameHint,
          prefixIcon: Icons.person_outline_rounded,
          textInputAction: TextInputAction.next,
          errorText: _fullNameError,
          onChanged: (_) => _clearFullNameError(),
        ),
        const SizedBox(height: 14),
        AppTextField(
          key: const ValueKey('register-email-field'),
          controller: _emailController,
          label: l10n.email,
          labelPlacement: AppTextFieldLabel.above,
          hint: l10n.emailHint,
          prefixIcon: Icons.mail_outline_rounded,
          keyboardType: TextInputType.emailAddress,
          textInputAction: TextInputAction.next,
          textDirection: TextDirection.ltr,
          errorText: _emailError,
          onChanged: (_) => _clearEmailError(),
        ),
        const SizedBox(height: 14),
        AppTextField(
          key: const ValueKey('register-password-field'),
          controller: _passwordController,
          label: l10n.password,
          labelPlacement: AppTextFieldLabel.above,
          hint: l10n.passwordMinHint,
          prefixIcon: Icons.lock_outline_rounded,
          obscureText: _obscurePassword,
          textInputAction: TextInputAction.next,
          errorText: _passwordError,
          onChanged: (_) => _clearPasswordError(),
          suffixIcon: AuthPasswordToggle(
            key: const ValueKey('register-password-toggle'),
            obscured: _obscurePassword,
            onPressed: () {
              setState(() => _obscurePassword = !_obscurePassword);
            },
          ),
        ),
        const SizedBox(height: 14),
        AppTextField(
          key: const ValueKey('register-confirm-password-field'),
          controller: _confirmPasswordController,
          label: l10n.confirmPassword,
          labelPlacement: AppTextFieldLabel.above,
          hint: l10n.confirmPasswordHint,
          prefixIcon: Icons.lock_outline_rounded,
          obscureText: _obscureConfirmPassword,
          textInputAction: TextInputAction.done,
          errorText: _confirmPasswordError,
          onChanged: (_) => _clearConfirmPasswordError(),
          suffixIcon: AuthPasswordToggle(
            key: const ValueKey('register-confirm-password-toggle'),
            obscured: _obscureConfirmPassword,
            onPressed: () {
              setState(
                () => _obscureConfirmPassword = !_obscureConfirmPassword,
              );
            },
          ),
        ),
      ],
    );
  }
}
