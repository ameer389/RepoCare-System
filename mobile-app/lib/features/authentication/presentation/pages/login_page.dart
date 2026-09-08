import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../controllers/auth_route_controller.dart';
import '../providers/auth_providers.dart';
import '../utils/auth_error_messages.dart';
import '../utils/auth_form_validators.dart';
import '../widgets/auth_inline_error.dart';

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

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: LayoutBuilder(
          builder: (context, constraints) {
            return SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(24, 12, 24, 24),
              child: ConstrainedBox(
                constraints: BoxConstraints(
                  minHeight: constraints.maxHeight - 36,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // Back navigation returns the user to the splash screen.
                    Align(
                      alignment: AlignmentDirectional.centerStart,
                      child: IconButton(
                        tooltip: l10n.backTooltip,
                        onPressed: () => context.go(AppRoutes.splash),
                        icon: Icon(
                          Directionality.of(context) == TextDirection.rtl
                              ? Icons.arrow_forward_ios_rounded
                              : Icons.arrow_back_ios_new_rounded,
                        ),
                        color: AppColors.ink,
                        iconSize: 20,
                        padding: EdgeInsets.zero,
                        constraints: const BoxConstraints.tightFor(
                          width: 40,
                          height: 40,
                        ),
                      ),
                    ),
                    const SizedBox(height: 26),
                    const _LoginBrandHeader(),
                    const SizedBox(height: 18),
                    const _HealthSignalStrip(),
                    const SizedBox(height: 28),
                    // Main welcome copy for the login form.
                    Text(
                      l10n.loginWelcomeBack,
                      style: Theme.of(context).textTheme.headlineMedium
                          ?.copyWith(
                            color: AppColors.ink,
                            fontSize: 29,
                            height: 1.08,
                            fontWeight: FontWeight.w800,
                          ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      l10n.loginSubtitle,
                      style: Theme.of(context).textTheme.bodyLarge?.copyWith(
                        color: AppColors.textSecondary,
                        height: 1.35,
                        fontWeight: FontWeight.w500,
                      ),
                    ),
                    const SizedBox(height: 24),
                    // Form controllers hold the email and password sent to Firebase Auth.
                    _LoginField(
                      controller: _emailController,
                      label: l10n.email,
                      hint: l10n.emailHint,
                      icon: Icons.mail_outline_rounded,
                      keyboardType: TextInputType.emailAddress,
                      textInputAction: TextInputAction.next,
                      errorText: _emailError,
                      onChanged: (_) => _clearEmailError(),
                    ),
                    const SizedBox(height: 18),
                    _LoginField(
                      controller: _passwordController,
                      label: l10n.password,
                      hint: l10n.passwordHint,
                      icon: Icons.lock_outline_rounded,
                      obscureText: _obscurePassword,
                      textInputAction: TextInputAction.done,
                      errorText: _passwordError,
                      onChanged: (_) => _clearPasswordError(),
                      suffixIcon: IconButton(
                        tooltip: _obscurePassword
                            ? l10n.showPasswordTooltip
                            : l10n.hidePasswordTooltip,
                        onPressed: () {
                          setState(() => _obscurePassword = !_obscurePassword);
                        },
                        icon: Icon(
                          _obscurePassword
                              ? Icons.visibility_outlined
                              : Icons.visibility_off_outlined,
                          color: AppColors.textSecondary,
                          size: 21,
                        ),
                      ),
                    ),
                    const SizedBox(height: 12),
                    Align(
                      alignment: AlignmentDirectional.centerEnd,
                      child: TextButton(
                        onPressed: _isSigningIn || _isSendingPasswordReset
                            ? null
                            : _sendPasswordResetEmail,
                        style: TextButton.styleFrom(
                          foregroundColor: AppColors.blue,
                          textStyle: const TextStyle(
                            fontSize: 15,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                        child: Text(l10n.forgotPassword),
                      ),
                    ),
                    const SizedBox(height: 118),
                    if (_authError != null) ...[
                      AuthInlineError(_authError!),
                      const SizedBox(height: 12),
                    ],
                    // Primary login action signs in with Firebase Auth.
                    AppButton(
                      label: l10n.loginButton,
                      isLoading: _isSigningIn,
                      onPressed: _isSendingPasswordReset ? null : _signIn,
                    ),
                    const SizedBox(height: 12),
                    Center(
                      child: Wrap(
                        crossAxisAlignment: WrapCrossAlignment.center,
                        alignment: WrapAlignment.center,
                        spacing: 4,
                        children: [
                          Text(
                            l10n.newHere,
                            style: Theme.of(context).textTheme.bodyMedium
                                ?.copyWith(
                                  color: AppColors.textSecondary,
                                  fontWeight: FontWeight.w500,
                                ),
                          ),
                          TextButton(
                            onPressed: () =>
                                context.go(AppRoutes.registerAccount),
                            style: TextButton.styleFrom(
                              foregroundColor: AppColors.blue,
                              padding: EdgeInsets.zero,
                              minimumSize: const Size(0, 36),
                              tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                              textStyle: const TextStyle(
                                fontSize: 15,
                                fontWeight: FontWeight.w800,
                              ),
                            ),
                            child: Text(l10n.createAccount),
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}

// Brand mark and subtitle shown at the top of the login page.
class _LoginBrandHeader extends StatelessWidget {
  const _LoginBrandHeader();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      children: [
        Image.asset(
          'assets/images/repocare_app_icon.png',
          width: 54,
          height: 54,
          fit: BoxFit.contain,
        ),
        const SizedBox(width: 12),
        Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              l10n.repoCareBrand,
              style: Theme.of(context).textTheme.titleLarge?.copyWith(
                color: AppColors.ink,
                fontSize: 21,
                height: 1.05,
                fontWeight: FontWeight.w800,
              ),
            ),
            const SizedBox(height: 2),
            Text(
              l10n.smartHealthcare,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: AppColors.sky,
                height: 1.1,
                fontWeight: FontWeight.w600,
              ),
            ),
          ],
        ),
      ],
    );
  }
}

// Visual strip that reinforces the health data theme of the screen.
class _HealthSignalStrip extends StatelessWidget {
  const _HealthSignalStrip();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      height: 62,
      padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 12),
      decoration: BoxDecoration(
        color: AppColors.sky.withValues(alpha: 0.1),
        borderRadius: BorderRadius.circular(AppRadius.lg),
      ),
      child: Row(
        children: [
          const _StripIcon(icon: Icons.description_outlined),
          const SizedBox(width: 18),
          Expanded(child: CustomPaint(painter: _SignalLinePainter())),
          const SizedBox(width: 18),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
            decoration: BoxDecoration(
              color: Colors.white,
              borderRadius: BorderRadius.circular(999),
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                Icon(
                  Icons.auto_awesome_rounded,
                  size: 14,
                  color: AppColors.blue,
                ),
                const SizedBox(width: 4),
                Text(
                  l10n.aiShortLabel,
                  style: Theme.of(context).textTheme.labelMedium?.copyWith(
                    color: AppColors.blue,
                    fontWeight: FontWeight.w800,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 12),
          const _StripIcon(icon: Icons.health_and_safety_outlined),
        ],
      ),
    );
  }
}

class _StripIcon extends StatelessWidget {
  const _StripIcon({required this.icon});

  final IconData icon;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 34,
      height: 34,
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(AppRadius.md),
      ),
      child: Icon(icon, color: AppColors.blue, size: 18),
    );
  }
}

// Styled input used by the login form.
class _LoginField extends StatelessWidget {
  const _LoginField({
    required this.controller,
    required this.label,
    required this.hint,
    required this.icon,
    this.obscureText = false,
    this.keyboardType,
    this.textInputAction,
    this.errorText,
    this.onChanged,
    this.suffixIcon,
  });

  final TextEditingController controller;
  final String label;
  final String hint;
  final IconData icon;
  final bool obscureText;
  final TextInputType? keyboardType;
  final TextInputAction? textInputAction;
  final String? errorText;
  final ValueChanged<String>? onChanged;
  final Widget? suffixIcon;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          label,
          style: Theme.of(context).textTheme.labelLarge?.copyWith(
            color: AppColors.ink,
            fontWeight: FontWeight.w700,
          ),
        ),
        const SizedBox(height: 8),
        SizedBox(
          height: 54,
          child: TextField(
            controller: controller,
            obscureText: obscureText,
            keyboardType: keyboardType,
            textInputAction: textInputAction,
            onChanged: onChanged,
            style: const TextStyle(
              color: AppColors.ink,
              fontSize: 16,
              fontWeight: FontWeight.w500,
            ),
            decoration: InputDecoration(
              hintText: hint,
              hintStyle: TextStyle(
                color: AppColors.ink.withValues(alpha: 0.46),
                fontWeight: FontWeight.w500,
              ),
              prefixIcon: Icon(icon, color: AppColors.textSecondary, size: 22),
              suffixIcon:
                  suffixIcon ??
                  const Icon(
                    Icons.file_copy_outlined,
                    color: AppColors.textSecondary,
                    size: 18,
                  ),
              filled: true,
              fillColor: AppColors.surface.withValues(alpha: 0.74),
              contentPadding: const EdgeInsets.symmetric(
                horizontal: 16,
                vertical: 15,
              ),
              enabledBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(AppRadius.md),
                borderSide: BorderSide(
                  color: AppColors.textSecondary.withValues(alpha: 0.22),
                ),
              ),
              focusedBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(AppRadius.md),
                borderSide: const BorderSide(color: AppColors.blue, width: 1.4),
              ),
            ),
          ),
        ),
        if (errorText != null) ...[
          const SizedBox(height: 6),
          AuthInlineError(errorText!),
        ],
      ],
    );
  }
}

// Draws the pulse line inside the health signal strip.
class _SignalLinePainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = AppColors.blue
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.4
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    final centerY = size.height * 0.52;
    final path = Path()
      ..moveTo(0, centerY)
      ..lineTo(size.width * 0.18, centerY)
      ..lineTo(size.width * 0.22, centerY - 9)
      ..lineTo(size.width * 0.26, centerY + 8)
      ..lineTo(size.width * 0.30, centerY)
      ..lineTo(size.width * 0.56, centerY)
      ..lineTo(size.width * 0.60, centerY - 5)
      ..lineTo(size.width * 0.64, centerY + 6)
      ..lineTo(size.width * 0.70, centerY)
      ..lineTo(size.width * 0.82, centerY)
      ..lineTo(size.width * 0.86, centerY - 12)
      ..lineTo(size.width * 0.90, centerY + 10)
      ..lineTo(size.width * 0.94, centerY)
      ..lineTo(size.width, centerY);

    canvas.drawPath(path, paint);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
