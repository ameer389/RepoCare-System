import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/health_summary_model.dart';
import 'dashboard_section_header.dart';

// Displays backend-provided alerts or summary text without generating insights.
class TopInsightsSection extends StatelessWidget {
  const TopInsightsSection({required this.summary, super.key});

  final HealthSummaryModel summary;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        DashboardSectionHeader(
          title: l10n.topInsights,
          actionLabel: l10n.viewAll,
          onActionTap: () => _comingSoon(context),
        ),
        const SizedBox(height: AppSpacing.sm),
        _InsightCard(
          title: _title(l10n),
          body: _body(l10n),
          icon: summary.activeAlerts.isNotEmpty
              ? Icons.priority_high_rounded
              : Icons.auto_awesome_rounded,
          chips: summary.activeAlerts.isNotEmpty
              ? [summary.activeAlerts.first.severity]
              : const [],
        ),
      ],
    );
  }

  // Alert content takes priority when the backend returns one.
  String _title(AppLocalizations l10n) {
    if (summary.activeAlerts.isNotEmpty) {
      return summary.activeAlerts.first.title;
    }
    if (summary.latestSummary.trim().isNotEmpty) {
      return l10n.latestSummary;
    }
    return l10n.noInsightsYet;
  }

  // Keep title/body source priority aligned.
  String _body(AppLocalizations l10n) {
    if (summary.activeAlerts.isNotEmpty) {
      return summary.activeAlerts.first.message;
    }
    if (summary.latestSummary.trim().isNotEmpty) {
      return summary.latestSummary;
    }
    return l10n.uploadReportOrConnectDevice;
  }

  static void _comingSoon(BuildContext context) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(AppLocalizations.of(context).comingSoon)),
    );
  }
}

class _InsightCard extends StatelessWidget {
  const _InsightCard({
    required this.title,
    required this.body,
    required this.icon,
    required this.chips,
  });

  final String title;
  final String body;
  final IconData icon;
  final List<String> chips;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 46,
            height: 46,
            decoration: BoxDecoration(
              gradient: const LinearGradient(
                colors: [AppColors.sky, AppColors.blue],
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
              ),
              borderRadius: BorderRadius.circular(AppRadius.md),
            ),
            child: Icon(icon, color: Colors.white),
          ),
          const SizedBox(width: AppSpacing.md),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: Theme.of(context).textTheme.titleSmall?.copyWith(
                    color: AppColors.textPrimary,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: AppSpacing.xs),
                Text(
                  body,
                  style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                    color: AppColors.textSecondary,
                    height: 1.35,
                    fontWeight: FontWeight.w600,
                  ),
                ),
                if (chips.any((chip) => chip.trim().isNotEmpty)) ...[
                  const SizedBox(height: AppSpacing.sm),
                  Wrap(
                    spacing: AppSpacing.sm,
                    runSpacing: AppSpacing.sm,
                    children: [
                      for (final chip in chips)
                        if (chip.trim().isNotEmpty)
                          DecoratedBox(
                            decoration: BoxDecoration(
                              color: AppColors.blue.withValues(alpha: 0.08),
                              borderRadius: BorderRadius.circular(AppRadius.lg),
                              border: Border.all(
                                color: AppColors.blue.withValues(alpha: 0.22),
                              ),
                            ),
                            child: Padding(
                              padding: const EdgeInsets.symmetric(
                                horizontal: AppSpacing.sm,
                                vertical: AppSpacing.xs,
                              ),
                              child: Text(
                                chip,
                                style: Theme.of(context).textTheme.labelSmall
                                    ?.copyWith(
                                      color: AppColors.blue,
                                      fontWeight: FontWeight.w700,
                                    ),
                              ),
                            ),
                          ),
                    ],
                  ),
                ],
              ],
            ),
          ),
          Icon(
            Directionality.of(context) == TextDirection.rtl
                ? Icons.chevron_left_rounded
                : Icons.chevron_right_rounded,
            color: AppColors.textSecondary,
          ),
        ],
      ),
    );
  }
}
