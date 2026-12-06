import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../l10n/app_localizations.dart';
import 'auth_logo.dart';

/// Header of the auth screens, built on [AppPageHeader]: a back button, an
/// optional small centred [title] (e.g. "STEP 1 OF 3") and the RepoCare logo
/// at the end edge.
///
/// The back button shows when the screen has a back destination ([onBack],
/// the existing auth routing) or when the route can pop; otherwise only the
/// logo is shown. The back icon mirrors itself in RTL (never swapped by
/// hand, which flipped it twice).
class AuthHeader extends StatelessWidget {
  const AuthHeader({this.title, this.onBack, super.key});

  final String? title;
  final VoidCallback? onBack;

  static const logoKey = ValueKey('auth-header-logo');

  @override
  Widget build(BuildContext context) {
    final router = GoRouter.maybeOf(context);
    final canPop = router?.canPop() ?? Navigator.of(context).canPop();
    return AppPageHeader(
      key: const ValueKey('auth-header'),
      title: title,
      showBack: onBack != null || canPop,
      onBack: onBack,
      trailing: const AuthLogo(key: logoKey),
    );
  }
}

/// Compact RepoCare brand mark (logo + name) used on the Splash.
class RepoCareBrand extends StatelessWidget {
  const RepoCareBrand({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        const AuthLogo(size: 34),
        const SizedBox(width: AppSpacing.sm),
        Text(l10n.repoCareBrand, style: AppTextStyles.titleLarge),
      ],
    );
  }
}
