import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_skeleton.dart';

/// First-load placeholder mirroring the report layout: summary card, navy
/// insight block, results tabs and two result cards. The page header is
/// drawn by the caller.
class ReportDetailsSkeleton extends StatelessWidget {
  const ReportDetailsSkeleton({super.key});

  @override
  Widget build(BuildContext context) {
    return const Column(
      key: ValueKey('report-details-skeleton'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppCard(
          radius: AppRadius.xl,
          padding: EdgeInsets.all(20),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              AppSkeleton.line(width: 140, height: 12),
              SizedBox(height: 12),
              AppSkeleton.line(width: 200, height: 22),
              SizedBox(height: 10),
              AppSkeleton.line(width: 160, height: 12),
              SizedBox(height: 18),
              Row(
                children: [
                  AppSkeleton.circle(size: 92),
                  SizedBox(width: 16),
                  Expanded(
                    child: Column(
                      children: [
                        AppSkeleton.line(height: 12),
                        SizedBox(height: 12),
                        AppSkeleton.line(height: 12),
                        SizedBox(height: 12),
                        AppSkeleton.line(height: 12),
                      ],
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
        SizedBox(height: AppSpacing.sectionGap),
        AppSkeleton.box(
          key: ValueKey('report-skeleton-hero'),
          width: double.infinity,
          height: 170,
          radius: AppRadius.xl,
          color: AppColors.navy,
        ),
        SizedBox(height: AppSpacing.sectionGap),
        AppSkeleton.box(
          width: double.infinity,
          height: 46,
          radius: AppRadius.md,
        ),
        SizedBox(height: AppSpacing.sectionGap),
        _ResultCardSkeleton(),
        SizedBox(height: 10),
        _ResultCardSkeleton(),
      ],
    );
  }
}

class _ResultCardSkeleton extends StatelessWidget {
  const _ResultCardSkeleton();

  @override
  Widget build(BuildContext context) {
    return const AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(child: AppSkeleton.line(height: 14)),
              SizedBox(width: 40),
              AppSkeleton.line(width: 56, height: 22),
            ],
          ),
          SizedBox(height: 10),
          AppSkeleton.line(width: 60, height: 14),
          SizedBox(height: 16),
          AppSkeleton.line(height: 8),
          SizedBox(height: 12),
          AppSkeleton.line(width: 150, height: 10),
        ],
      ),
    );
  }
}
