import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../l10n/app_localizations.dart';
import '../auth_inline_error.dart';

/// Startup progress, a retry after a failed check, or the two entry
/// actions (Get started / I already have an account).
class SplashStartupActions extends StatelessWidget {
  const SplashStartupActions({
    required this.isCheckingAccount,
    required this.startupError,
    required this.onRetry,
    super.key,
  });

  final bool isCheckingAccount;
  final String? startupError;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    if (isCheckingAccount) {
      return Column(
        key: const ValueKey('splash-checking'),
        children: [
          const SizedBox.square(
            dimension: 24,
            child: CircularProgressIndicator(
              strokeWidth: 2.4,
              color: AppColors.brand,
            ),
          ),
          const SizedBox(height: AppSpacing.sm),
          Text(
            l10n.checkingAccountStatus,
            textAlign: TextAlign.center,
            style: AppTextStyles.bodySecondary.copyWith(
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      );
    }

    final error = startupError;
    if (error != null) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          AuthInlineError(error, key: const ValueKey('splash-startup-error')),
          const SizedBox(height: 12),
          AppButton(
            key: const ValueKey('splash-retry'),
            label: l10n.retryButton,
            icon: Icons.refresh_rounded,
            onPressed: onRetry,
          ),
        ],
      );
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppButton(
          key: const ValueKey('splash-get-started'),
          label: l10n.getStarted,
          icon: Icons.arrow_forward_rounded,
          iconPosition: AppButtonIconPosition.trailing,
          useGradient: true,
          onPressed: () => context.go(AppRoutes.registerAccount),
        ),
        const SizedBox(height: 12),
        AppButton(
          key: const ValueKey('splash-login'),
          label: l10n.alreadyHaveAccount,
          variant: AppButtonVariant.secondary,
          onPressed: () => context.go(AppRoutes.login),
        ),
      ],
    );
  }
}
