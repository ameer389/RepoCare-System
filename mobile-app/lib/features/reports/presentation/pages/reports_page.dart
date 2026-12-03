import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/get_medical_reports_response.dart';
import '../controllers/reports_controller.dart';
import '../providers/reports_providers.dart';

class ReportsPage extends ConsumerWidget {
  const ReportsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final reportsState = ref.watch(reportsControllerProvider);

    return RouteLifecycleListener(
      onInitialVisible: reportsState.hasValue
          ? () => unawaited(
              ref.read(reportsControllerProvider.notifier).refresh(),
            )
          : null,
      onVisibleAgain: () =>
          unawaited(ref.read(reportsControllerProvider.notifier).refresh()),
      onResumed: () =>
          unawaited(ref.read(reportsControllerProvider.notifier).refresh()),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                child: reportsState.hasValue
                    ? _ReportsContent(state: reportsState.requireValue)
                    : reportsState.hasError
                    ? _ReportsError(
                        onRetry: () => ref
                            .read(reportsControllerProvider.notifier)
                            .retry(),
                      )
                    : const _ReportsLoading(),
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.navHorizontalInset,
              end: AppSpacing.navHorizontalInset,
              bottom:
                  MediaQuery.paddingOf(context).bottom +
                  AppSpacing.navBottomInset,
              child: const DashboardBottomNavigation(
                activeTab: DashboardBottomNavTab.reports,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _ReportsContent extends ConsumerWidget {
  const _ReportsContent({required this.state});

  final ReportsState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return RefreshIndicator(
      onRefresh: () => ref.read(reportsControllerProvider.notifier).refetch(),
      child: ListView(
        padding: const EdgeInsets.fromLTRB(
          AppSpacing.md,
          AppSpacing.md,
          AppSpacing.md,
          128,
        ),
        children: [
          const _ReportsHeader(),
          const SizedBox(height: AppSpacing.lg),
          const _UploadReportButton(),
          const SizedBox(height: AppSpacing.md),
          if (state.isEmpty)
            const _ReportsEmptyState()
          else
            for (final report in state.reports) ...[
              _ReportCard(report: report),
              const SizedBox(height: AppSpacing.md),
            ],
        ],
      ),
    );
  }
}

class _ReportsLoading extends StatelessWidget {
  const _ReportsLoading();

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.md,
        AppSpacing.md,
        AppSpacing.md,
        128,
      ),
      children: const [
        _ReportsHeader(),
        SizedBox(height: AppSpacing.lg),
        _UploadReportButton(),
        SizedBox(height: 160),
        Center(child: CircularProgressIndicator()),
      ],
    );
  }
}

class _ReportsError extends StatelessWidget {
  const _ReportsError({required this.onRetry});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.md,
        AppSpacing.md,
        AppSpacing.md,
        128,
      ),
      children: [
        const _ReportsHeader(),
        const SizedBox(height: AppSpacing.lg),
        const _UploadReportButton(),
        const SizedBox(height: 112),
        Center(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(
                Icons.cloud_off_rounded,
                color: AppColors.textSecondary,
                size: 48,
              ),
              const SizedBox(height: AppSpacing.md),
              Text(
                l10n.unableToLoadReports,
                textAlign: TextAlign.center,
                style: Theme.of(context).textTheme.titleMedium?.copyWith(
                  color: AppColors.textPrimary,
                  fontWeight: FontWeight.w700,
                ),
              ),
              const SizedBox(height: AppSpacing.xs),
              Text(
                l10n.tryAgain,
                textAlign: TextAlign.center,
                style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                  color: AppColors.textSecondary,
                  fontWeight: FontWeight.w600,
                ),
              ),
              const SizedBox(height: AppSpacing.md),
              FilledButton.icon(
                onPressed: onRetry,
                icon: const Icon(Icons.refresh_rounded),
                label: Text(l10n.retry),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _ReportsHeader extends StatelessWidget {
  const _ReportsHeader();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      height: 58,
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          colors: [AppColors.sky, AppColors.blue],
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
        ),
        borderRadius: BorderRadius.circular(28),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        children: [
          Container(
            width: 48,
            height: 48,
            decoration: BoxDecoration(
              color: Colors.white.withValues(alpha: 0.14),
              shape: BoxShape.circle,
            ),
            child: IconButton(
              tooltip: l10n.backTooltip,
              onPressed: () => context.go(AppRoutes.dashboard),
              icon: const BackButtonIcon(),
              color: Colors.white,
            ),
          ),
          const SizedBox(width: AppSpacing.xs),
          Expanded(
            child: Text(
              l10n.reports,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _UploadReportButton extends StatelessWidget {
  const _UploadReportButton();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return SizedBox(
      height: 56,
      width: double.infinity,
      child: FilledButton.icon(
        key: const ValueKey('reports-upload-button'),
        onPressed: () => context.push(AppRoutes.reportsUpload),
        style: FilledButton.styleFrom(
          backgroundColor: AppColors.blue,
          foregroundColor: Colors.white,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(AppRadius.md),
          ),
        ),
        icon: const Icon(Icons.add_rounded, size: 24),
        label: Text(
          l10n.uploadReport,
          style: const TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
    );
  }
}

class _ReportsEmptyState extends StatelessWidget {
  const _ReportsEmptyState();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Padding(
      padding: const EdgeInsets.only(top: 112),
      child: Column(
        children: [
          Container(
            width: 64,
            height: 64,
            decoration: BoxDecoration(
              color: AppColors.sky.withValues(alpha: 0.12),
              borderRadius: BorderRadius.circular(AppRadius.lg),
            ),
            child: const Icon(
              Icons.description_outlined,
              color: AppColors.blue,
              size: 32,
            ),
          ),
          const SizedBox(height: AppSpacing.md),
          Text(
            l10n.noReportsYet,
            textAlign: TextAlign.center,
            style: Theme.of(context).textTheme.titleMedium?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w700,
            ),
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(
            l10n.uploadMedicalReportToSeeHere,
            textAlign: TextAlign.center,
            style: Theme.of(context).textTheme.bodyMedium?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ),
    );
  }
}

class _ReportCard extends StatelessWidget {
  const _ReportCard({required this.report});

  final MedicalReportSummary report;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = report.status.toUpperCase();
    final typeLabel = status == 'UNSUPPORTED'
        ? null
        : _displayType(report, l10n);

    return Container(
      key: ValueKey('report-card-${report.reportId}'),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: Material(
        color: Colors.transparent,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        child: InkWell(
          onTap: () => context.push(AppRoutes.reportDetails(report.reportId)),
          borderRadius: BorderRadius.circular(AppRadius.lg),
          child: Padding(
            padding: const EdgeInsets.all(AppSpacing.md),
            child: Row(
              children: [
                Container(
                  width: 56,
                  height: 56,
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: const Color(0xFFEAF4FF),
                    borderRadius: BorderRadius.circular(AppRadius.sm),
                  ),
                  child: Text(
                    _initialForReport(report, typeLabel),
                    style: Theme.of(context).textTheme.titleLarge?.copyWith(
                      color: AppColors.blue,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ),
                const SizedBox(width: AppSpacing.md),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        report.reportName.trim().isEmpty
                            ? _displayType(report, l10n)
                            : report.reportName.trim(),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: Theme.of(context).textTheme.titleMedium
                            ?.copyWith(
                              color: AppColors.textPrimary,
                              fontWeight: FontWeight.w700,
                              height: 1.05,
                            ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        _formatDate(report.reportDate, l10n.localeName),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: Theme.of(context).textTheme.bodySmall?.copyWith(
                          color: AppColors.textSecondary,
                          fontWeight: FontWeight.w600,
                          height: 1.1,
                        ),
                      ),
                      const SizedBox(height: AppSpacing.xs),
                      Wrap(
                        spacing: AppSpacing.sm,
                        runSpacing: AppSpacing.xs,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          if (typeLabel != null)
                            Text(
                              typeLabel,
                              style: Theme.of(context).textTheme.bodyMedium
                                  ?.copyWith(
                                    color: AppColors.textSecondary,
                                    fontWeight: FontWeight.w700,
                                    height: 1.1,
                                  ),
                            ),
                          _StatusPill(status: status),
                        ],
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _StatusPill extends StatelessWidget {
  const _StatusPill({required this.status});

  final String status;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final colors = _statusColors(status);

    return Container(
      key: ValueKey('report-status-$status'),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
      decoration: BoxDecoration(
        color: colors.background,
        borderRadius: BorderRadius.circular(16),
      ),
      child: Text(
        _statusLabel(status, l10n),
        style: Theme.of(context).textTheme.labelMedium?.copyWith(
          color: colors.foreground,
          fontWeight: FontWeight.w700,
          height: 1.1,
        ),
      ),
    );
  }
}

({Color background, Color foreground}) _statusColors(String status) {
  return switch (status) {
    'COMPLETED' => (
      background: const Color(0xFFD8F8E5),
      foreground: const Color(0xFF00833E),
    ),
    'PROCESSING' => (
      background: const Color(0xFFE2F0FF),
      foreground: AppColors.blue,
    ),
    'FAILED' => (
      background: const Color(0xFFFFE1EA),
      foreground: const Color(0xFFE91E63),
    ),
    'UNSUPPORTED' => (
      background: const Color(0xFFFFF0C2),
      foreground: const Color(0xFFB46A00),
    ),
    _ => (
      background: const Color(0xFFE8EEF6),
      foreground: AppColors.textSecondary,
    ),
  };
}

String _statusLabel(String status, AppLocalizations l10n) {
  return switch (status) {
    'COMPLETED' => l10n.completed,
    'PROCESSING' => l10n.processing,
    'FAILED' => l10n.failed,
    'UNSUPPORTED' => l10n.unsupported,
    _ => status,
  };
}

String _displayType(MedicalReportSummary report, AppLocalizations l10n) {
  final detected = report.detectedReportTypes
      .map((type) => type.trim().toUpperCase())
      .where((type) => type.isNotEmpty && type != 'MIXED')
      .toList(growable: false);

  if (detected.isNotEmpty) {
    final useCompact = detected.length > 1;
    return detected
        .map((type) => _reportTypeLabel(type, l10n, compact: useCompact))
        .join(' • ');
  }

  return _reportTypeLabel(report.reportType, l10n);
}

String _reportTypeLabel(
  String reportType,
  AppLocalizations l10n, {
  bool compact = false,
}) {
  final normalized = reportType.trim().toUpperCase();
  final useCompactCodes =
      compact && !l10n.localeName.toLowerCase().startsWith('ar');

  if (useCompactCodes) {
    return switch (normalized) {
      'CBC' => 'CBC',
      'LFT' => 'LFT',
      'KFT' => 'KFT',
      'LIPID_PROFILE' => l10n.lipidProfile,
      'BLOOD_GLUCOSE' => l10n.bloodGlucose,
      _ => normalized,
    };
  }

  return switch (normalized) {
    'CBC' => l10n.completeBloodCount,
    'LFT' => l10n.liverFunction,
    'KFT' => l10n.kidneyFunction,
    'LIPID_PROFILE' => l10n.lipidProfile,
    'BLOOD_GLUCOSE' => l10n.bloodGlucose,
    'MIXED' => l10n.mixedReport,
    _ => normalized,
  };
}

String _formatDate(String value, String localeName) {
  final parsed = DateTime.tryParse(value);
  if (parsed == null) {
    return value;
  }

  return intl.DateFormat.yMMMd(localeName).format(parsed);
}

String _initialForReport(MedicalReportSummary report, String? typeLabel) {
  final source = report.reportName.trim().isNotEmpty
      ? report.reportName.trim()
      : typeLabel ?? report.reportType.trim();

  if (source.isEmpty) {
    return '?';
  }

  return String.fromCharCode(source.runes.first).toUpperCase();
}
