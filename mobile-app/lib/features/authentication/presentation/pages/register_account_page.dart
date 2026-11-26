import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../../core/validation/profile_contract_validation.dart';
import '../providers/auth_providers.dart';
import '../utils/auth_error_messages.dart';
import '../utils/auth_form_validators.dart';
import '../widgets/auth_inline_error.dart';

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

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: LayoutBuilder(
          builder: (context, constraints) {
            final isCompact = constraints.maxHeight < 720;

            return SingleChildScrollView(
              padding: EdgeInsets.fromLTRB(24, isCompact ? 12 : 22, 24, 24),
              child: ConstrainedBox(
                constraints: BoxConstraints(
                  minHeight: constraints.maxHeight - (isCompact ? 12 : 22) - 24,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // Header and progress show where the user is in registration.
                    _RegisterTopBar(onBack: () => context.go('/splash')),
                    SizedBox(height: isCompact ? 20 : 24),
                    const _StepProgress(),
                    SizedBox(height: isCompact ? 20 : 26),
                    const _SecureAccountCard(),
                    SizedBox(height: isCompact ? 22 : 26),
                    // Intro copy explains the account setup step.
                    Text(
                      l10n.registerAccountTitle,
                      style: Theme.of(context).textTheme.headlineSmall
                          ?.copyWith(
                            color: AppColors.ink,
                            fontSize: 28,
                            height: 1.1,
                            fontWeight: FontWeight.w800,
                          ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      l10n.registerAccountSubtitle,
                      style: Theme.of(context).textTheme.bodyLarge?.copyWith(
                        color: AppColors.textSecondary,
                        height: 1.3,
                        fontWeight: FontWeight.w500,
                      ),
                    ),
                    const SizedBox(height: 22),
                    // Form controllers hold account values sent to Firebase Auth.
                    _AccountTextField(
                      controller: _fullNameController,
                      label: l10n.fullName,
                      hint: l10n.fullNameHint,
                      icon: Icons.person_outline_rounded,
                      textInputAction: TextInputAction.next,
                      errorText: _fullNameError,
                      onChanged: (_) => _clearFullNameError(),
                    ),
                    const SizedBox(height: 14),
                    _AccountTextField(
                      controller: _emailController,
                      label: l10n.email,
                      hint: l10n.emailHint,
                      icon: Icons.file_copy_outlined,
                      keyboardType: TextInputType.emailAddress,
                      textInputAction: TextInputAction.next,
                      errorText: _emailError,
                      onChanged: (_) => _clearEmailError(),
                    ),
                    const SizedBox(height: 14),
                    _AccountTextField(
                      controller: _passwordController,
                      label: l10n.password,
                      hint: l10n.passwordMinHint,
                      icon: Icons.lock_outline_rounded,
                      obscureText: _obscurePassword,
                      textInputAction: TextInputAction.next,
                      errorText: _passwordError,
                      onChanged: (_) => _clearPasswordError(),
                      suffixIcon: _PasswordVisibilitySuffix(
                        fieldIcon: Icons.lock_outline_rounded,
                        isObscured: _obscurePassword,
                        tooltip: _obscurePassword
                            ? l10n.showPasswordTooltip
                            : l10n.hidePasswordTooltip,
                        onPressed: () {
                          setState(() => _obscurePassword = !_obscurePassword);
                        },
                      ),
                    ),
                    const SizedBox(height: 14),
                    _AccountTextField(
                      controller: _confirmPasswordController,
                      label: l10n.confirmPassword,
                      hint: l10n.confirmPasswordHint,
                      icon: Icons.lock_outline_rounded,
                      obscureText: _obscureConfirmPassword,
                      textInputAction: TextInputAction.done,
                      errorText: _confirmPasswordError,
                      onChanged: (_) => _clearConfirmPasswordError(),
                      suffixIcon: _PasswordVisibilitySuffix(
                        fieldIcon: Icons.lock_outline_rounded,
                        isObscured: _obscureConfirmPassword,
                        tooltip: _obscureConfirmPassword
                            ? l10n.showPasswordTooltip
                            : l10n.hidePasswordTooltip,
                        onPressed: () {
                          setState(
                            () => _obscureConfirmPassword =
                                !_obscureConfirmPassword,
                          );
                        },
                      ),
                    ),
                    SizedBox(height: isCompact ? 20 : 26),
                    if (_authError != null) ...[
                      AuthInlineError(_authError!),
                      const SizedBox(height: 12),
                    ],
                    AppButton(
                      label: l10n.continueButton,
                      icon: Icons.arrow_forward_rounded,
                      iconPosition: AppButtonIconPosition.trailing,
                      isLoading: _isCreatingAccount,
                      onPressed: _createAccount,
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

// Top navigation for the first registration step.
class _RegisterTopBar extends StatelessWidget {
  const _RegisterTopBar({required this.onBack});

  final VoidCallback onBack;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      children: [
        IconButton(
          tooltip: l10n.backTooltip,
          onPressed: onBack,
          icon: Icon(
            Directionality.of(context) == TextDirection.rtl
                ? Icons.arrow_forward_ios_rounded
                : Icons.arrow_back_ios_new_rounded,
          ),
          color: AppColors.ink,
          iconSize: 20,
          padding: EdgeInsets.zero,
          constraints: const BoxConstraints.tightFor(width: 40, height: 40),
        ),
        const SizedBox(width: 4),
        Text(
          l10n.registerStepLabel(1, 3),
          style: Theme.of(context).textTheme.labelLarge?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w800,
            letterSpacing: 0,
          ),
        ),
        const Spacer(),
        Image.asset(
          'assets/images/repocare_app_icon.png',
          width: 34,
          height: 34,
          fit: BoxFit.contain,
        ),
      ],
    );
  }
}

// Shows that the user is on the account step of registration.
class _StepProgress extends StatelessWidget {
  const _StepProgress();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      children: [
        Expanded(
          child: _StepNode(
            number: '1',
            label: l10n.stepAccount,
            isActive: true,
          ),
        ),
        const _StepLine(isActive: false),
        Expanded(
          child: _StepNode(number: '2', label: l10n.stepProfile),
        ),
        const _StepLine(isActive: false),
        Expanded(
          child: _StepNode(number: '3', label: l10n.stepHealth),
        ),
      ],
    );
  }
}

class _StepNode extends StatelessWidget {
  const _StepNode({
    required this.number,
    required this.label,
    this.isActive = false,
  });

  final String number;
  final String label;
  final bool isActive;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        Container(
          width: 40,
          height: 40,
          decoration: BoxDecoration(
            color: isActive ? AppColors.blue : AppColors.surface,
            shape: BoxShape.circle,
            border: Border.all(
              color: isActive
                  ? AppColors.blue.withValues(alpha: 0.22)
                  : AppColors.textSecondary.withValues(alpha: 0.16),
              width: isActive ? 5 : 2,
            ),
          ),
          alignment: Alignment.center,
          child: Text(
            number,
            style: TextStyle(
              color: isActive ? Colors.white : AppColors.textSecondary,
              fontSize: 15,
              fontWeight: FontWeight.w800,
            ),
          ),
        ),
        const SizedBox(height: 8),
        Text(
          label,
          style: Theme.of(context).textTheme.labelMedium?.copyWith(
            color: isActive ? AppColors.blue : AppColors.textSecondary,
            fontWeight: FontWeight.w800,
          ),
        ),
      ],
    );
  }
}

class _StepLine extends StatelessWidget {
  const _StepLine({required this.isActive});

  final bool isActive;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Padding(
        padding: const EdgeInsets.only(bottom: 24),
        child: Container(
          height: 3,
          decoration: BoxDecoration(
            color: isActive
                ? AppColors.blue
                : AppColors.textSecondary.withValues(alpha: 0.14),
            borderRadius: BorderRadius.circular(999),
          ),
        ),
      ),
    );
  }
}

// Intro card that sets context for secure account setup.
class _SecureAccountCard extends StatelessWidget {
  const _SecureAccountCard();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      padding: const EdgeInsets.all(18),
      decoration: BoxDecoration(
        color: AppColors.surface.withValues(alpha: 0.82),
        borderRadius: BorderRadius.circular(AppRadius.lg),
        border: Border.all(color: AppColors.sky.withValues(alpha: 0.12)),
        boxShadow: [
          BoxShadow(
            color: AppColors.deep.withValues(alpha: 0.05),
            blurRadius: 26,
            offset: const Offset(0, 14),
          ),
        ],
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.center,
        children: [
          Container(
            width: 54,
            height: 54,
            decoration: BoxDecoration(
              color: Colors.white,
              borderRadius: BorderRadius.circular(AppRadius.md),
            ),
            child: const Icon(
              Icons.lock_outline_rounded,
              color: AppColors.blue,
              size: 26,
            ),
          ),
          const SizedBox(width: 16),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.secureAccountTitle,
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    color: AppColors.ink,
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: 3),
                Text(
                  l10n.secureAccountDescription,
                  style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                    color: AppColors.textSecondary,
                    height: 1.25,
                    fontWeight: FontWeight.w500,
                  ),
                ),
              ],
            ),
          ),
          Icon(
            Icons.auto_awesome_rounded,
            color: AppColors.sky.withValues(alpha: 0.76),
            size: 18,
          ),
        ],
      ),
    );
  }
}

// Styled account input used on the registration form.
class _AccountTextField extends StatelessWidget {
  const _AccountTextField({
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
          height: 58,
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
                color: AppColors.ink.withValues(alpha: 0.54),
                fontWeight: FontWeight.w500,
              ),
              suffixIcon:
                  suffixIcon ??
                  Icon(icon, color: AppColors.textSecondary, size: 21),
              filled: true,
              fillColor: AppColors.surface.withValues(alpha: 0.76),
              contentPadding: const EdgeInsets.symmetric(
                horizontal: 20,
                vertical: 16,
              ),
              enabledBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(AppRadius.md),
                borderSide: BorderSide(
                  color: AppColors.textSecondary.withValues(alpha: 0.18),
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

// Keeps the original field icon while adding a password visibility control.
class _PasswordVisibilitySuffix extends StatelessWidget {
  const _PasswordVisibilitySuffix({
    required this.fieldIcon,
    required this.isObscured,
    required this.tooltip,
    required this.onPressed,
  });

  final IconData fieldIcon;
  final bool isObscured;
  final String tooltip;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: 86,
      child: Row(
        mainAxisAlignment: MainAxisAlignment.end,
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(fieldIcon, color: AppColors.textSecondary, size: 21),
          IconButton(
            tooltip: tooltip,
            onPressed: onPressed,
            icon: Icon(
              isObscured
                  ? Icons.visibility_outlined
                  : Icons.visibility_off_outlined,
              color: AppColors.textSecondary,
              size: 21,
            ),
          ),
        ],
      ),
    );
  }
}
