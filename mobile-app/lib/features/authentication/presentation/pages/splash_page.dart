import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../l10n/app_localizations.dart';
import '../controllers/auth_route_controller.dart';
import '../providers/auth_providers.dart';
import '../widgets/splash/splash_brand_row.dart';
import '../widgets/splash/splash_entrance.dart';
import '../widgets/splash/splash_headline.dart';
import '../widgets/splash/splash_illustration.dart';
import '../widgets/splash/splash_startup_actions.dart';

// First screen that introduces RepoCare and routes users into auth flows.
class SplashPage extends ConsumerStatefulWidget {
  const SplashPage({super.key});

  @override
  ConsumerState<SplashPage> createState() => _SplashPageState();
}

class _SplashPageState extends ConsumerState<SplashPage> {
  bool _isCheckingAccount = true;
  String? _startupError;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _checkStartupRoute());
  }

  Future<void> _checkStartupRoute() async {
    setState(() {
      _isCheckingAccount = true;
      _startupError = null;
    });

    try {
      final destination = await ref
          .read(authRouteControllerProvider)
          .resolveStartupDestination();

      if (!mounted) {
        return;
      }

      if (destination == AuthRouteDestination.splash) {
        setState(() => _isCheckingAccount = false);
        return;
      }

      _goToDestination(destination);
    } on Object {
      if (!mounted) {
        return;
      }

      setState(() {
        _isCheckingAccount = false;
        _startupError = AppLocalizations.of(context).authStartupFailed;
      });
    }
  }

  void _goToDestination(AuthRouteDestination destination) {
    switch (destination) {
      case AuthRouteDestination.splash:
        setState(() => _isCheckingAccount = false);
      case AuthRouteDestination.login:
        context.go(AppRoutes.login);
      case AuthRouteDestination.dashboard:
        context.go(AppRoutes.dashboard);
      case AuthRouteDestination.onboarding:
        context.go(AppRoutes.registerPersonal);
    }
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
            final topPadding = isCompact ? AppSpacing.md : AppSpacing.xl;

            return SingleChildScrollView(
              key: const ValueKey('splash-scroll'),
              padding: EdgeInsets.fromLTRB(
                AppSpacing.lg,
                topPadding,
                AppSpacing.lg,
                AppSpacing.lg,
              ),
              child: ConstrainedBox(
                constraints: BoxConstraints(
                  minHeight: constraints.maxHeight - topPadding - AppSpacing.lg,
                ),
                child: SplashEntrance(
                  key: const ValueKey('splash-entrance'),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      // Top brand area with a small AI health badge.
                      const SplashBrandRow(),
                      SizedBox(height: isCompact ? AppSpacing.lg : 30),
                      const SplashIllustration(),
                      SizedBox(height: isCompact ? AppSpacing.lg : 28),
                      // Main introduction text and primary navigation actions.
                      const SplashHeadline(),
                      const SizedBox(height: AppSpacing.sm),
                      Text(
                        l10n.splashDescription,
                        textAlign: TextAlign.center,
                        style: AppTextStyles.bodySecondary,
                      ),
                      SizedBox(height: isCompact ? AppSpacing.lg : 26),
                      // Startup routing checks Firebase Auth first, then the
                      // backend profile.
                      SplashStartupActions(
                        isCheckingAccount: _isCheckingAccount,
                        startupError: _startupError,
                        onRetry: _checkStartupRoute,
                      ),
                      SizedBox(
                        height: isCompact ? AppSpacing.lg : AppSpacing.xl,
                      ),
                      Text(
                        l10n.splashDisclaimer,
                        key: const ValueKey('splash-disclaimer'),
                        textAlign: TextAlign.center,
                        style: AppTextStyles.micro.copyWith(
                          color: AppColors.textTertiary,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}
