import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_action_bar.dart';

/// Shared layout of the sign-in and registration screens: a fixed [header],
/// the scrolling [children] and an optional sticky [bottom] (the primary
/// action) in an [AppActionBar].
///
/// There is no bottom navigation on auth screens. The Scaffold lifts the
/// body above the keyboard, so the bottom bar stays right above it and the
/// focused field is scrolled into view above the bar.
class AuthScaffold extends StatelessWidget {
  const AuthScaffold({
    required this.header,
    required this.children,
    this.bottom,
    this.scrollKey,
    super.key,
  });

  final Widget header;
  final List<Widget> children;

  /// Usually the primary [AppButton], plus a link or an error note.
  final Widget? bottom;
  final Key? scrollKey;

  static const bottomBarKey = ValueKey('auth-bottom-bar');

  @override
  Widget build(BuildContext context) {
    final bar = bottom;
    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(
                AppSpacing.screenPadding,
                AppSpacing.md,
                AppSpacing.screenPadding,
                0,
              ),
              child: header,
            ),
            Expanded(
              child: SingleChildScrollView(
                key: scrollKey,
                padding: const EdgeInsets.fromLTRB(
                  AppSpacing.screenPadding,
                  AppSpacing.lg,
                  AppSpacing.screenPadding,
                  AppSpacing.lg,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: children,
                ),
              ),
            ),
            if (bar != null)
              AppActionBar(
                key: bottomBarKey,
                clearNavigation: false,
                children: [bar],
              ),
          ],
        ),
      ),
    );
  }
}
