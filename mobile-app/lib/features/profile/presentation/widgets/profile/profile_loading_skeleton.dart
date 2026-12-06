import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/widgets/app_skeleton.dart';
import '../../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';

/// Loading placeholder shaped like the Profile screen: the title, the
/// identity card, the four health tiles and the two list cards.
class ProfileLoadingSkeleton extends StatelessWidget {
  const ProfileLoadingSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    const tileGap = SizedBox(width: 10);
    const tile = Expanded(
      child: AppSkeleton.box(width: double.infinity, height: 104),
    );

    return ListView(
      key: const ValueKey('profile-loading'),
      physics: const NeverScrollableScrollPhysics(),
      padding: EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        AppSpacing.md,
        AppSpacing.screenPadding,
        DashboardBottomNavigation.scrollClearance(context),
      ),
      children: const [
        AppSkeleton.line(width: 150, height: 28),
        SizedBox(height: AppSpacing.lg),
        AppSkeleton.box(
          width: double.infinity,
          height: 100,
          radius: AppRadius.xl,
          color: AppColors.navy,
        ),
        SizedBox(height: AppSpacing.lg),
        Row(children: [tile, tileGap, tile]),
        SizedBox(height: 10),
        Row(children: [tile, tileGap, tile]),
        SizedBox(height: AppSpacing.lg),
        AppSkeleton.box(
          width: double.infinity,
          height: 150,
          radius: AppRadius.lg,
        ),
        SizedBox(height: AppSpacing.lg),
        AppSkeleton.box(
          width: double.infinity,
          height: 150,
          radius: AppRadius.lg,
        ),
      ],
    );
  }
}
