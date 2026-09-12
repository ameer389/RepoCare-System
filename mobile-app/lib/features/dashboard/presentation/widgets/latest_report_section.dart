import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/health_summary_model.dart';
import 'dashboard_section_header.dart';

// Uses latest report metadata already included in health summary.
class LatestReportSection extends StatelessWidget {
  const LatestReportSection({required this.summary, super.key});

  final HealthSummaryModel summary;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final hasLatestReport =
        summary.latestReportId != null && summary.latestReportDate != null;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        DashboardSectionHeader(
          title: l10n.latestReport,
          actionLabel: l10n.allReports,
          onActionTap: () => context.go(AppRoutes.reports),
        ),
        const SizedBox(height: AppSpacing.sm),
        Container(
          padding: const EdgeInsets.all(AppSpacing.md),
          decoration: BoxDecoration(
            color: AppColors.surface,
            borderRadius: BorderRadius.circular(AppRadius.lg),
            boxShadow: AppShadows.card,
          ),
          child: Row(
            children: [
              Container(
                width: 58,
                height: 58,
                decoration: BoxDecoration(
                  color: const Color(0xFFF5FAFF),
                  borderRadius: BorderRadius.circular(AppRadius.md),
                  border: Border.all(
                    color: AppColors.blue.withValues(alpha: 0.14),
                  ),
                ),
                child: const Icon(
                  Icons.description_outlined,
                  color: AppColors.blue,
                ),
              ),
              const SizedBox(width: AppSpacing.md),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      hasLatestReport ? l10n.latestReport : l10n.noReportsYet,
                      style: Theme.of(context).textTheme.titleSmall?.copyWith(
                        color: AppColors.textPrimary,
                        fontWeight: FontWeight.w900,
                      ),
                    ),
                    const SizedBox(height: AppSpacing.xs),
                    Text(
                      hasLatestReport
                          ? _formatDate(
                              summary.latestReportDate!,
                              l10n.localeName,
                            )
                          : l10n.uploadMedicalReportToSeeInsights,
                      style: Theme.of(context).textTheme.bodySmall?.copyWith(
                        color: AppColors.textSecondary,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                ),
              ),
              IconButton(
                onPressed: () => _comingSoon(context),
                icon: Icon(
                  Directionality.of(context) == TextDirection.rtl
                      ? Icons.chevron_left_rounded
                      : Icons.chevron_right_rounded,
                ),
                color: AppColors.textSecondary,
              ),
            ],
          ),
        ),
      ],
    );
  }

  // Optional dates should never crash dashboard rendering.
  static String _formatDate(String value, String localeName) {
    final parsed = DateTime.tryParse(value);
    if (parsed == null) {
      return value;
    }

    return intl.DateFormat.yMMMd(localeName).format(parsed);
  }

  // Detail navigation waits for a report details route.
  static void _comingSoon(BuildContext context) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(AppLocalizations.of(context).comingSoon)),
    );
  }
}
