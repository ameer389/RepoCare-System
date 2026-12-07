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
/// and when the app resumes.
class DeviceDetailFrame extends StatelessWidget {
  const DeviceDetailFrame({
    required this.title,
    required this.onRefresh,
    required this.children,
    this.headerTrailing,
    this.listKey,
    this.actionBar,
    super.key,
  });

  final String title;
  final Widget? headerTrailing;
  final Future<void> Function() onRefresh;
  final List<Widget> children;
  final Key? listKey;
  final Widget? actionBar;

  /// Widest the header's status chip may grow, so the title keeps room.
  static const double headerTrailingMaxWidth = 130;

  @override
  Widget build(BuildContext context) {
    final bar = actionBar;
    return RouteLifecycleListener(
      onVisibleAgain: () => unawaited(onRefresh()),
      onResumed: () => unawaited(onRefresh()),
      child: AppDetailFrame(
        // Device screens have no text fields: the navigation always stays.
        hideNavigationWhileTyping: false,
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
          fallbackRoute: AppRoutes.devices,
        ),
        body: RefreshIndicator(
          onRefresh: onRefresh,
          child: ListView(
            key: listKey,
            physics: const AlwaysScrollableScrollPhysics(),
            padding: EdgeInsets.fromLTRB(
              AppSpacing.screenPadding,
              AppSpacing.sm,
              AppSpacing.screenPadding,
              AppDetailFrame.bodyBottomPadding(
                context,
                hasActionBar: bar != null,
              ),
            ),
            children: children,
          ),
        ),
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
