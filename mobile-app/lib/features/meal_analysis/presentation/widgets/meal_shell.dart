import 'package:flutter/material.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';

/// Page frame of the meal screens: a header with back and a small title,
/// a scrolling column of [children] that clears the floating navigation,
/// and the navigation itself.
class MealShell extends StatelessWidget {
  const MealShell({required this.title, required this.children, super.key});

  /// Small header title (a meal name keeps its own direction).
  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      extendBody: true,
      backgroundColor: AppColors.background,
      body: Stack(
        children: [
          Positioned.fill(
            child: SafeArea(
              bottom: false,
              child: Column(
                children: [
                  Padding(
                    padding: const EdgeInsets.fromLTRB(
                      AppSpacing.screenPadding,
                      AppSpacing.md,
                      AppSpacing.screenPadding,
                      AppSpacing.sm,
                    ),
                    child: AppPageHeader(
                      key: const ValueKey('meal-header'),
                      title: title,
                      titleKey: const ValueKey('meal-header-title'),
                      titleTextDirection: bidiNameDirection(title),
                      fallbackRoute: AppRoutes.dashboard,
                    ),
                  ),
                  Expanded(
                    child: ListView(
                      key: const ValueKey('meal-list'),
                      padding: EdgeInsets.fromLTRB(
                        AppSpacing.screenPadding,
                        AppSpacing.sm,
                        AppSpacing.screenPadding,
                        DashboardBottomNavigation.scrollClearance(context),
                      ),
                      children: children,
                    ),
                  ),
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
            child: const DashboardBottomNavigation(activeTab: null),
          ),
        ],
      ),
    );
  }
}
