import 'dart:async';

import 'package:flutter/material.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';

/// Page frame of a device source screen: a header with back, the source name
/// as a small title and an optional status chip; a pull-to-refresh list of
/// [children]; an optional sticky [actionBar] that stays above the floating
/// navigation; and the navigation itself (Devices tab active).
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
                      child: AppPageHeader(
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
                    ),
                    Expanded(
                      child: RefreshIndicator(
                        onRefresh: onRefresh,
                        child: ListView(
                          key: listKey,
                          physics: const AlwaysScrollableScrollPhysics(),
                          padding: EdgeInsets.fromLTRB(
                            AppSpacing.screenPadding,
                            AppSpacing.sm,
                            AppSpacing.screenPadding,
                            bar == null
                                ? DashboardBottomNavigation.scrollClearance(
                                    context,
                                  )
                                : AppSpacing.lg,
                          ),
                          children: children,
                        ),
                      ),
                    ),
                    ?bar,
                  ],
                ),
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.navHorizontalInset,
              end: AppSpacing.navHorizontalInset,
              bottom:
                  MediaQuery.paddingOf(context).bottom +
                  AppSpacing.navBottomInset,
              child: const DashboardBottomNavigation(
                activeTab: DashboardBottomNavTab.devices,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// White bar pinned under a device screen's list, holding its one primary
/// action; its bottom padding keeps the action above the floating
/// navigation.
class DeviceActionBar extends StatelessWidget {
  const DeviceActionBar({required this.children, super.key});

  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      key: const ValueKey('device-action-bar'),
      decoration: const BoxDecoration(
        color: AppColors.surface,
        border: Border(top: BorderSide(color: AppColors.divider)),
      ),
      child: Padding(
        padding: EdgeInsets.fromLTRB(
          AppSpacing.screenPadding,
          12,
          AppSpacing.screenPadding,
          DashboardBottomNavigation.scrollClearance(context),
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
