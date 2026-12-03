import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_skeleton.dart';
import 'dashboard_bottom_navigation.dart';

/// First-load placeholder that mirrors the dashboard layout: header, navy
/// hero, readings card, two attention cards and the two quick actions.
class DashboardLoadingSkeleton extends StatelessWidget {
  const DashboardLoadingSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    return ListView(
      key: const ValueKey('dashboard-loading-skeleton'),
      physics: const NeverScrollableScrollPhysics(),
      padding: EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        AppSpacing.md,
        AppSpacing.screenPadding,
        DashboardBottomNavigation.scrollClearance(context),
      ),
      children: [
        const Row(
          children: [
            AppSkeleton.box(width: 42, height: 42, radius: AppRadius.sm),
            SizedBox(width: 10),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  AppSkeleton.line(width: 72, height: 10),
                  SizedBox(height: 8),
                  AppSkeleton.line(width: 120, height: 16),
                ],
              ),
            ),
            AppSkeleton.box(width: 44, height: 44, radius: AppRadius.sm),
            SizedBox(width: 8),
            AppSkeleton.box(width: 44, height: 44, radius: AppRadius.sm),
          ],
        ),
        const SizedBox(height: AppSpacing.sectionGap),
        const AppSkeleton.box(
          key: ValueKey('dashboard-skeleton-hero'),
          width: double.infinity,
          height: 292,
          radius: AppRadius.hero,
          color: AppColors.navy,
        ),
        const SizedBox(height: AppSpacing.sectionGap),
        const AppCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              AppSkeleton.line(width: 110, height: 14),
              SizedBox(height: 16),
              AppSkeleton.line(height: 32),
              SizedBox(height: 16),
              Row(
                children: [
                  Expanded(child: AppSkeleton.line(height: 28)),
                  SizedBox(width: 12),
                  Expanded(child: AppSkeleton.line(height: 28)),
                  SizedBox(width: 12),
                  Expanded(child: AppSkeleton.line(height: 28)),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.sectionGap),
        const AppSkeleton.line(width: 180, height: 14),
        const SizedBox(height: 10),
        for (var i = 0; i < 2; i++) ...[
          if (i > 0) const SizedBox(height: 10),
          const AppCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                AppSkeleton.line(width: 140, height: 14),
                SizedBox(height: 8),
                AppSkeleton.line(width: 90, height: 10),
                SizedBox(height: 16),
                AppSkeleton.line(height: 8),
              ],
            ),
          ),
        ],
        const SizedBox(height: AppSpacing.sectionGap),
        const Row(
          children: [
            Expanded(
              child: AppSkeleton.box(
                width: double.infinity,
                height: 112,
                radius: AppRadius.lg,
              ),
            ),
            SizedBox(width: 10),
            Expanded(
              child: AppSkeleton.box(
                width: double.infinity,
                height: 112,
                radius: AppRadius.lg,
              ),
            ),
          ],
        ),
      ],
    );
  }
}
