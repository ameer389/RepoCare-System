import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_spacing.dart';
import 'app_detail_frame.dart';

/// White bar pinned under a screen's scrolling content, holding its primary
/// action(s) (one button, or a secondary + primary pair in a [Row]).
///
/// With [clearNavigation] its bottom padding keeps the actions above the
/// floating navigation; while the keyboard is open inside an
/// [AppDetailFrame] (navigation hidden) it shrinks to a small gap so the
/// actions sit right above the keyboard. Without [clearNavigation] (screens
/// with no navigation) it only keeps the bottom safe area.
class AppActionBar extends StatelessWidget {
  const AppActionBar({
    required this.children,
    this.clearNavigation = true,
    super.key,
  });

  final List<Widget> children;

  /// Reserve the floating navigation's space under the actions.
  final bool clearNavigation;

  /// Vertical gap between the bar's top edge and its first child.
  static const double topPadding = 12;

  @override
  Widget build(BuildContext context) {
    final keyboardOpen = AppDetailFrame.keyboardOpenOf(context);
    final bottom = keyboardOpen
        ? topPadding
        : clearNavigation
        ? AppDetailFrame.navigationClearance(context)
        : topPadding + MediaQuery.paddingOf(context).bottom;

    return DecoratedBox(
      decoration: const BoxDecoration(
        color: AppColors.surface,
        border: Border(top: BorderSide(color: AppColors.divider)),
      ),
      child: Padding(
        padding: EdgeInsets.fromLTRB(
          AppSpacing.screenPadding,
          topPadding,
          AppSpacing.screenPadding,
          bottom,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: children,
        ),
      ),
    );
  }
}
