import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_text_field.dart';
import '../../../../l10n/app_localizations.dart';
import '../controllers/auth_route_controller.dart';
import '../providers/auth_providers.dart';
import '../utils/auth_error_messages.dart';
import '../utils/auth_form_validators.dart';
import '../widgets/auth_header.dart';
import '../widgets/auth_inline_error.dart';
import '../widgets/auth_password_toggle.dart';
import '../widgets/auth_scaffold.dart';
import '../widgets/auth_title_block.dart';
import '../widgets/login_brand_row.dart';

// Login screen for returning RepoCare users.
class LoginPage extends ConsumerStatefulWidget {
  const LoginPage({super.key});

  @override
  ConsumerState<LoginPage> createState() => _LoginPageState();
}

class _LoginPageState extends ConsumerState<LoginPage> {
  final TextEditingController _emailController = TextEditingController();
  final TextEditingController _passwordController = TextEditingController();
  bool _isSigningIn = false;
  bool _isSendingPasswordReset = false;
  bool _obscurePassword = true;
  String? _emailError;
  String? _passwordError;
  String? _authError;

  @override
  void dispose() {
    _emailController.dispose();
    _passwordController.dispose();
    super.dispose();
  }

  bool _validateLogin(AppLocalizations l10n) {
    final email = _emailController.text.trim();
    final password = _passwordController.text;
    String? emailError;
    String? passwordError;

    if (email.isEmpty) {
      emailError = l10n.validationEmailRequired;
    } else if (!isValidEmail(email)) {
      emailError = l10n.validationInvalidEmail;
    }
    if (password.isEmpty) {
      passwordError = l10n.validationPasswordRequired;
    }

    setState(() {
      _emailError = emailError;
      _passwordError = passwordError;
      _authError = null;
    });

    return emailError == null && passwordError == null;
  }

  Future<void> _signIn() async {
    final l10n = AppLocalizations.of(context);
    if (!_validateLogin(l10n)) {
      return;
    }

    setState(() {
      _isSigningIn = true;
      _authError = null;
    });

    try {
      try {
        await ref
            .read(authRepositoryProvider)
            .signInWithEmailAndPassword(
              email: _emailController.text.trim(),
              password: _passwordController.text,
            );
      } on Object catch (error) {
        if (!mounted) {
          return;
        }

        setState(() => _authError = authErrorMessage(error, l10n));
        return;
      }

      if (!mounted) {
        return;
      }

      late final AuthRouteDestination destination;
      try {
        destination = await ref
            .read(authRouteControllerProvider)
            .resolveSignedInDestination();
      } on Object {
        if (!mounted) {
          return;
        }

        setState(() => _authError = l10n.authStartupFailed);
        return;
      }

      if (!mounted) {
        return;
      }

      _goToDestination(destination);
    } finally {
      if (mounted) {
        setState(() => _isSigningIn = false);
      }
    }
  }

  void _goToDestination(AuthRouteDestination destination) {
    switch (destination) {
      case AuthRouteDestination.splash:
        context.go(AppRoutes.splash);
      case AuthRouteDestination.login:
        context.go(AppRoutes.login);
      case AuthRouteDestination.dashboard:
        context.go(AppRoutes.dashboard);
      case AuthRouteDestination.onboarding:
        context.go(AppRoutes.registerPersonal);
    }
  }

  Future<void> _sendPasswordResetEmail() async {
    final l10n = AppLocalizations.of(context);
    final email = _emailController.text.trim();
    String? emailError;

    if (email.isEmpty) {
      emailError = l10n.validationEmailRequired;
    } else if (!isValidEmail(email)) {
      emailError = l10n.validationInvalidEmail;
    }

    if (emailError != null) {
      setState(() {
        _emailError = emailError;
        _authError = null;
      });
      return;
    }

    setState(() {
      _emailError = null;
      _authError = null;
      _isSendingPasswordReset = true;
    });

    try {
      await ref
          .read(authRepositoryProvider)
          .sendPasswordResetEmail(email: email);

      if (!mounted) {
        return;
      }

      _showSnackBar(l10n.passwordResetEmailSent);
    } on Object catch (error) {
      if (!mounted) {
        return;
      }

      setState(() => _authError = authErrorMessage(error, l10n));
    } finally {
      if (mounted) {
        setState(() => _isSendingPasswordReset = false);
      }
    }
  }

  void _showSnackBar(String message) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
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
    if (_passwordError == null && _authError == null) {
      return;
    }

    setState(() {
      _passwordError = null;
      _authError = null;
    });
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final busy = _isSigningIn || _isSendingPasswordReset;

    return AuthScaffold(
      // Back navigation returns the user to the splash screen.
      header: AuthHeader(onBack: () => context.go(AppRoutes.splash)),
      bottom: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          if (_authError != null) ...[
            AuthInlineError(
              _authError!,
              key: const ValueKey('login-auth-error'),
            ),
            const SizedBox(height: 12),
          ],
          // Primary login action signs in with Firebase Auth.
          AppButton(
            key: const ValueKey('login-submit-button'),
            label: l10n.loginButton,
            isLoading: _isSigningIn,
            useGradient: true,
            onPressed: _isSendingPasswordReset ? null : _signIn,
          ),
          const SizedBox(height: 4),
          Wrap(
            crossAxisAlignment: WrapCrossAlignment.center,
            alignment: WrapAlignment.center,
            spacing: 4,
            children: [
              Text(l10n.newHere, style: AppTextStyles.bodySecondary),
              TextButton(
                key: const ValueKey('login-create-account'),
                onPressed: () => context.go(AppRoutes.registerAccount),
                style: TextButton.styleFrom(
                  padding: const EdgeInsets.symmetric(horizontal: 4),
                  minimumSize: const Size(0, 40),
                  tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                  textStyle: AppTextStyles.body.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                child: Text(l10n.createAccount),
              ),
            ],
          ),
        ],
      ),
      children: [
        const LoginBrandRow(),
        const SizedBox(height: 28),
        // Main welcome copy for the login form.
        AuthTitleBlock(
          title: l10n.loginWelcomeBack,
          subtitle: l10n.loginSubtitle,
        ),
        const SizedBox(height: AppSpacing.lg),
        // Form controllers hold the email and password sent to Firebase Auth.
        AppTextField(
          key: const ValueKey('login-email-field'),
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
        const SizedBox(height: AppSpacing.md),
        AppTextField(
          key: const ValueKey('login-password-field'),
          controller: _passwordController,
          label: l10n.password,
          labelPlacement: AppTextFieldLabel.above,
          hint: l10n.passwordHint,
          prefixIcon: Icons.lock_outline_rounded,
          obscureText: _obscurePassword,
          textInputAction: TextInputAction.done,
          errorText: _passwordError,
          onChanged: (_) => _clearPasswordError(),
          suffixIcon: AuthPasswordToggle(
            key: const ValueKey('login-password-toggle'),
            obscured: _obscurePassword,
            onPressed: () {
              setState(() => _obscurePassword = !_obscurePassword);
            },
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        Align(
          alignment: AlignmentDirectional.centerEnd,
          child: TextButton(
            key: const ValueKey('login-forgot-password'),
            onPressed: busy ? null : _sendPasswordResetEmail,
            style: TextButton.styleFrom(
              textStyle: AppTextStyles.label.copyWith(
                fontWeight: FontWeight.w600,
              ),
            ),
            child: Text(l10n.forgotPassword),
          ),
        ),
      ],
    );
  }
}
