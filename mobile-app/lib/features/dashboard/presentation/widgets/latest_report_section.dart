import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../reports/data/models/get_medical_reports_response.dart';
import '../../../reports/presentation/providers/reports_providers.dart';
import 'dashboard_section_header.dart';

// Uses the Reports feature state so dashboard reflects report mutations.
class LatestReportSection extends ConsumerWidget {
  const LatestReportSection({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final reportsState = ref.watch(reportsControllerProvider);
    final reports = reportsState.hasValue
        ? reportsState.requireValue.reports
        : const <MedicalReportSummary>[];
    final latestReport = reports.isEmpty ? null : reports.first;
    final isLoading = reportsState.isLoading && !reportsState.hasValue;
    final hasError = reportsState.hasError && !reportsState.hasValue;

    final title = hasError
        ? l10n.unableToLoadReports
        : latestReport == null
        ? l10n.noReportsYet
        : _reportTitle(latestReport, l10n);
    final subtitle = hasError
        ? l10n.tryAgain
        : latestReport == null
        ? l10n.uploadMedicalReportToSeeInsights
        : _reportSummary(latestReport, l10n);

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
          key: latestReport == null
              ? null
              : ValueKey('latest-report-card-${latestReport.reportId}'),
          decoration: BoxDecoration(
            color: AppColors.surface,
            borderRadius: BorderRadius.circular(AppRadius.lg),
            boxShadow: AppShadows.card,
          ),
          child: Material(
            color: Colors.transparent,
            borderRadius: BorderRadius.circular(AppRadius.lg),
            child: InkWell(
              onTap: latestReport == null
                  ? null
                  : () => context.push(
                      AppRoutes.reportDetails(latestReport.reportId),
                    ),
              borderRadius: BorderRadius.circular(AppRadius.lg),
              child: Padding(
                padding: const EdgeInsets.all(AppSpacing.md),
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
                            title,
                            style: Theme.of(context).textTheme.titleSmall
                                ?.copyWith(
                                  color: AppColors.textPrimary,
                                  fontWeight: FontWeight.w900,
                                ),
                          ),
                          const SizedBox(height: AppSpacing.xs),
                          Text(
                            subtitle,
                            style: Theme.of(context).textTheme.bodySmall
                                ?.copyWith(
                                  color: AppColors.textSecondary,
                                  fontWeight: FontWeight.w600,
                                ),
                          ),
                        ],
                      ),
                    ),
                    if (isLoading)
                      const SizedBox.square(
                        dimension: 20,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    else if (latestReport != null)
                      Icon(
                        Directionality.of(context) == TextDirection.rtl
                            ? Icons.chevron_left_rounded
                            : Icons.chevron_right_rounded,
                        color: AppColors.textSecondary,
                      ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ],
    );
  }
}

String _reportTitle(MedicalReportSummary report, AppLocalizations l10n) {
  final name = report.reportName.trim();
  return name.isEmpty ? _reportTypeLabel(report.reportType, l10n) : name;
}

String _reportSummary(MedicalReportSummary report, AppLocalizations l10n) {
  return [
        _reportTypeLabel(report.reportType, l10n),
        _formatDate(report.reportDate, l10n.localeName),
        _statusLabel(report.status, l10n),
      ]
      .where((part) => part.trim().isNotEmpty)
      .join(' ${String.fromCharCode(0x2022)} ');
}

String _reportTypeLabel(String reportType, AppLocalizations l10n) {
  return switch (reportType.trim().toUpperCase()) {
    'CBC' => l10n.completeBloodCount,
    'LFT' => l10n.liverFunction,
    'KFT' => l10n.kidneyFunction,
    'LIPID_PROFILE' => l10n.lipidProfile,
    'BLOOD_GLUCOSE' => l10n.bloodGlucose,
    'MIXED' => l10n.mixedReport,
    final value => value,
  };
}

String _statusLabel(String status, AppLocalizations l10n) {
  return switch (status.trim().toUpperCase()) {
    'COMPLETED' => l10n.completed,
    'PROCESSING' => l10n.processing,
    'FAILED' => l10n.failed,
    'UNSUPPORTED' => l10n.unsupported,
    final value => value,
  };
}

String _formatDate(String value, String localeName) {
  final parsed = DateTime.tryParse(value);
  if (parsed == null) {
    return value;
  }

  return intl.DateFormat.yMMMd(localeName).format(parsed);
}
