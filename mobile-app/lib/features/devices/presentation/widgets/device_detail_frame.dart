import 'dart:async';

import 'package:flutter/material.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_action_bar.dart';
import '../../../../core/widgets/app_detail_frame.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';

/// Page frame of a device source screen, built on [AppDetailFrame]: a header
/// with back, the source name as a small title and an optional status chip;
/// a pull-to-refresh list of [children]; an optional sticky [actionBar] that
/// stays above the floating navigation; and the navigation itself (Devices
/// tab active).
///
/// [onRefresh] runs on pull-to-refresh, when the screen becomes visible again
/// and when the app resumes ([onVisibleAgain] can replace it for the latter).
class DeviceDetailFrame extends StatelessWidget {
  const DeviceDetailFrame({
    required this.title,
    this.onRefresh,
    required this.children,
    this.headerTrailing,
    this.listKey,
    this.actionBar,
    this.hideNavigationWhileTyping = false,
    this.onVisibleAgain,
    this.fallbackRoute = AppRoutes.devices,
    super.key,
  });

  final String title;
  final Widget? headerTrailing;

  /// Null for a static screen (a guide): no pull-to-refresh and no reload
  /// when it reappears.
  final Future<void> Function()? onRefresh;
  final List<Widget> children;
  final Key? listKey;
  final Widget? actionBar;

  /// For a screen that hosts a text field (a connection form): the
  /// navigation steps aside while the keyboard is open.
  final bool hideNavigationWhileTyping;

  /// Runs instead of [onRefresh] when the screen becomes visible again or
  /// the app resumes (a lighter refresh than pull-to-refresh).
  final Future<void> Function()? onVisibleAgain;

  /// Where back goes when there is nothing to pop (a deep link).
  final String fallbackRoute;

  /// Widest the header's status chip may grow, so the title keeps room.
  static const double headerTrailingMaxWidth = 130;

  @override
  Widget build(BuildContext context) {
    final bar = actionBar;
    final refresh = onRefresh;
    final reappear = onVisibleAgain ?? refresh;
    final list = ListView(
      key: listKey,
      physics: const AlwaysScrollableScrollPhysics(),
      padding: EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        AppSpacing.sm,
        AppSpacing.screenPadding,
        AppDetailFrame.bodyBottomPadding(context, hasActionBar: bar != null),
      ),
      children: children,
    );
    return RouteLifecycleListener(
      onVisibleAgain: reappear == null ? null : () => unawaited(reappear()),
      onResumed: reappear == null ? null : () => unawaited(reappear()),
      child: AppDetailFrame(
        // Most device screens have no text fields: the navigation stays.
        hideNavigationWhileTyping: hideNavigationWhileTyping,
        header: AppPageHeader(
          key: const ValueKey('device-header'),
          title: title,
          titleKey: const ValueKey('device-header-title'),
          titleTextDirection: bidiNameDirection(title),
          trailing: headerTrailing == null
              ? null
              : ConstrainedBox(
                  constraints: const BoxConstraints(
                    maxWidth: headerTrailingMaxWidth,
                  ),
                  child: headerTrailing,
                ),
          fallbackRoute: fallbackRoute,
        ),
        body: refresh == null
            ? list
            : RefreshIndicator(onRefresh: refresh, child: list),
        actionBar: bar,
        navigation: const DashboardBottomNavigation(
          activeTab: DashboardBottomNavTab.devices,
        ),
      ),
    );
  }
}

/// [AppActionBar] of a device screen, holding its one primary action; its
/// bottom padding keeps the action above the floating navigation.
class DeviceActionBar extends StatelessWidget {
  const DeviceActionBar({required this.children, super.key});

  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return AppActionBar(
      key: const ValueKey('device-action-bar'),
      children: children,
    );
  }
}
