import 'package:flutter/material.dart';

import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_empty_state.dart';
import '../../../../../core/widgets/app_skeleton.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import 'biomarker_details_header.dart';

/// Biomarker screen without a biomarker to show: loading (skeleton), the
/// report could not be loaded, or the code is not in the report.
class BiomarkerDetailsMessage extends StatelessWidget {
  const BiomarkerDetailsMessage({
    required this.reportId,
    required this.isLoading,
    this.message,
    this.notFound = false,
    super.key,
  });

  final String reportId;
  final bool isLoading;

  /// Defaults to `l10n.unableToLoadReport`.
  final String? message;

  /// Picks the "not found" icon instead of the "could not load" one.
  final bool notFound;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return ListView(
      key: const ValueKey('biomarker-details-list'),
      padding: EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        AppSpacing.md,
        AppSpacing.screenPadding,
        DashboardBottomNavigation.scrollClearance(context),
      ),
      children: [
        BiomarkerDetailsHeader(
          title: l10n.biomarkerDetails,
          reportId: reportId,
        ),
        const SizedBox(height: AppSpacing.sectionGap),
        if (isLoading)
          const AppCard(
            key: ValueKey('biomarker-details-skeleton'),
            radius: AppRadius.xl,
            padding: EdgeInsets.all(20),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                AppSkeleton.line(width: 120, height: 12),
                SizedBox(height: 16),
                AppSkeleton.line(width: 150, height: 36),
                SizedBox(height: 24),
                AppSkeleton.line(height: 12),
                SizedBox(height: 18),
                Row(
                  children: [
                    Expanded(
                      child: AppSkeleton.box(
                        width: double.infinity,
                        height: 56,
                      ),
                    ),
                    SizedBox(width: 10),
                    Expanded(
                      child: AppSkeleton.box(
                        width: double.infinity,
                        height: 56,
                      ),
                    ),
                  ],
                ),
              ],
            ),
          )
        else
          AppCard(
            radius: AppRadius.xl,
            child: AppEmptyState(
              key: const ValueKey('biomarker-details-message'),
              title: message ?? l10n.unableToLoadReport,
              icon: notFound
                  ? Icons.search_off_rounded
                  : Icons.cloud_off_rounded,
            ),
          ),
      ],
    );
  }
}
