import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_spacing.dart';

/// Page frame of a detail or form screen that lives under the floating
/// bottom navigation: a fixed [header], a scrolling [body], an optional
/// sticky [actionBar] (usually an `AppActionBar`) pinned under the body, and
/// the [navigation] floating at the bottom.
///
/// With [hideNavigationWhileTyping] the navigation is removed while the
/// keyboard is open, so the focused field and the action bar stay visible
/// above the keyboard (the Scaffold already lifts the body). The action bar
/// reads the keyboard state with [AppDetailFrame.keyboardOpenOf] to drop the
/// space it keeps for the navigation.
class AppDetailFrame extends StatelessWidget {
  const AppDetailFrame({
    required this.header,
    required this.body,
    this.navigation,
    this.actionBar,
    this.hideNavigationWhileTyping = true,
    super.key,
  });

  /// Fixed above the body, padded like the screen (usually an
  /// `AppPageHeader`).
  final Widget header;

  /// Fills the space between the header and the action bar; usually a
  /// scroll view whose bottom padding is [AppDetailFrame.bodyBottomPadding].
  final Widget body;

  /// The floating bottom navigation of the screen's tab.
  final Widget? navigation;

  /// Pinned under the body, above the navigation.
  final Widget? actionBar;

  /// Removes [navigation] while the keyboard is open (forms).
  final bool hideNavigationWhileTyping;

  /// Whether the nearest frame is in typing mode: the keyboard is open and
  /// the frame hides its navigation for it ([hideNavigationWhileTyping]).
  /// False outside a frame. Read inside the body or the action bar, where
  /// the Scaffold has already removed the keyboard inset.
  static bool keyboardOpenOf(BuildContext context) {
    return context
            .dependOnInheritedWidgetOfExactType<_AppDetailFrameScope>()
            ?.keyboardOpen ??
        false;
  }

  /// Bottom space a scrolling body needs: clears the floating navigation
  /// when there is no action bar; a small gap otherwise (the action bar
  /// keeps the navigation's space itself).
  static double bodyBottomPadding(
    BuildContext context, {
    required bool hasActionBar,
  }) {
    if (hasActionBar || keyboardOpenOf(context)) return AppSpacing.lg;
    return navigationClearance(context);
  }

  /// Space under content that must stay clear of the floating navigation
  /// (bar + its inset + breathing room + the device's bottom safe area).
  static double navigationClearance(BuildContext context) {
    return AppSpacing.navClearance + MediaQuery.paddingOf(context).bottom;
  }

  @override
  Widget build(BuildContext context) {
    // Read above the Scaffold, which removes the keyboard inset for its body.
    final typing =
        hideNavigationWhileTyping &&
        MediaQuery.viewInsetsOf(context).bottom > 0;
    final showNavigation = navigation != null && !typing;

    return _AppDetailFrameScope(
      keyboardOpen: typing,
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                bottom: false,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Padding(
                      padding: const EdgeInsets.fromLTRB(
                        AppSpacing.screenPadding,
                        AppSpacing.md,
                        AppSpacing.screenPadding,
                        AppSpacing.sm,
                      ),
                      child: header,
                    ),
                    Expanded(child: body),
                    ?actionBar,
                  ],
                ),
              ),
            ),
            if (showNavigation)
              PositionedDirectional(
                start: AppSpacing.navHorizontalInset,
                end: AppSpacing.navHorizontalInset,
                bottom:
                    MediaQuery.paddingOf(context).bottom +
                    AppSpacing.navBottomInset,
                child: navigation!,
              ),
          ],
        ),
      ),
    );
  }
}

class _AppDetailFrameScope extends InheritedWidget {
  const _AppDetailFrameScope({
    required this.keyboardOpen,
    required super.child,
  });

  final bool keyboardOpen;

  @override
  bool updateShouldNotify(_AppDetailFrameScope oldWidget) {
    return keyboardOpen != oldWidget.keyboardOpen;
  }
}
