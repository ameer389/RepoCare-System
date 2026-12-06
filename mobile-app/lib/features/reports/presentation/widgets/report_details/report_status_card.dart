import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_empty_state.dart';
import '../../../../../core/widgets/app_icon_tile.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../controllers/report_details_controller.dart';
import '../../providers/reports_providers.dart';

/// Card shown instead of the results while a report is not completed:
/// processing (soft animated indicator), failed (retry) or unsupported.
/// Returns an empty box for any other status.
class ReportStatusCard extends ConsumerWidget {
  const ReportStatusCard({required this.state, super.key});

  final ReportDetailsState state;

  /// Whether [status] is shown with this card instead of the results.
  static bool handles(String status) => const {
    'PROCESSING',
    'FAILED',
    'UNSUPPORTED',
  }.contains(status.toUpperCase());

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final report = state.report;

    return switch (report.status.toUpperCase()) {
      'PROCESSING' => const _ProcessingCard(),
      'FAILED' => AppCard(
        key: const ValueKey('report-failed-card'),
        radius: AppRadius.xl,
        child: AppEmptyState(
          title: l10n.reportProcessingFailed,
          icon: Icons.error_outline_rounded,
          iconColor: AppColors.highText,
          iconTint: AppColors.highTint,
          dense: true,
          actionKey: const ValueKey('retry-report-button'),
          actionLabel: state.isRetrying ? l10n.retrying : l10n.retryProcessing,
          actionIcon: Icons.refresh_rounded,
          actionLoading: state.isRetrying,
          onAction: () => _retryReport(context, ref, report.reportId),
        ),
      ),
      'UNSUPPORTED' => AppCard(
        key: const ValueKey('report-unsupported-card'),
        radius: AppRadius.xl,
        child: AppEmptyState(
          title: l10n.unsupported,
          message: l10n.unsupportedReportDescription,
          icon: Icons.info_outline_rounded,
          iconColor: AppColors.lowText,
          iconTint: AppColors.lowTint,
          dense: true,
        ),
      ),
      _ => const SizedBox.shrink(),
    };
  }
}

class _ProcessingCard extends StatelessWidget {
  const _ProcessingCard();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AppCard(
      key: const ValueKey('report-processing-card'),
      radius: AppRadius.xl,
      padding: const EdgeInsets.all(20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              const AppIconTile(icon: Icons.hourglass_top_rounded, size: 44),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      l10n.processingYourReport,
                      style: AppTextStyles.cardTitle,
                    ),
                    const SizedBox(height: 2),
                    Text(
                      l10n.yourReportIsStillBeingProcessed,
                      style: AppTextStyles.caption,
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 16),
          const ClipRRect(
            borderRadius: BorderRadius.all(Radius.circular(AppRadius.pill)),
            child: LinearProgressIndicator(
              key: ValueKey('report-processing-indicator'),
              minHeight: 6,
              color: AppColors.brand,
              backgroundColor: AppColors.brandTint,
            ),
          ),
        ],
      ),
    );
  }
}

Future<void> _retryReport(
  BuildContext context,
  WidgetRef ref,
  String reportId,
) async {
  final result = await ref
      .read(reportDetailsControllerProvider(reportId).notifier)
      .retryProcessing();
  if (!context.mounted) {
    return;
  }

  if (result == ReportActionResult.failure) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(AppLocalizations.of(context).unableToRetryReport)),
    );
  }
}
