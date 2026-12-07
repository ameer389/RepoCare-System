import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../controllers/report_details_controller.dart';
import '../../providers/reports_providers.dart';

/// Footer: "Original report" and the delete button (with confirmation).
class ReportActionsRow extends ConsumerWidget {
  const ReportActionsRow({required this.state, super.key});

  final ReportDetailsState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final reportId = state.report.reportId;

    return Row(
      children: [
        Expanded(
          child: AppButton(
            key: const ValueKey('view-original-report-button'),
            label: l10n.originalReport,
            icon: Icons.description_outlined,
            variant: AppButtonVariant.secondary,
            onPressed: () => context.push(AppRoutes.reportFile(reportId)),
          ),
        ),
        const SizedBox(width: 10),
        AppButton(
          key: const ValueKey('delete-report-button'),
          label: l10n.deleteReport,
          semanticLabel: l10n.deleteReport,
          icon: Icons.delete_outline_rounded,
          variant: AppButtonVariant.destructiveIcon,
          isLoading: state.isDeleting,
          onPressed: state.isDeleting
              ? null
              : () => _deleteReport(context, ref, reportId),
        ),
      ],
    );
  }
}

Future<void> _deleteReport(
  BuildContext context,
  WidgetRef ref,
  String reportId,
) async {
  final confirmed = await confirmDeleteReport(context);
  if (!confirmed || !context.mounted) {
    return;
  }

  final messenger = ScaffoldMessenger.of(context);
  final l10n = AppLocalizations.of(context);
  final result = await ref
      .read(reportDetailsControllerProvider(reportId).notifier)
      .deleteReport();
  if (!context.mounted) {
    return;
  }

  if (result == ReportActionResult.success) {
    ref.invalidate(reportDetailsControllerProvider(reportId));
    context.go(AppRoutes.reports);
    messenger.showSnackBar(
      SnackBar(content: Text(l10n.reportDeletedSuccessfully)),
    );
  } else {
    messenger.showSnackBar(SnackBar(content: Text(l10n.unableToDeleteReport)));
  }
}

/// Asks before deleting; true only when the user confirms.
Future<bool> confirmDeleteReport(BuildContext context) async {
  final l10n = AppLocalizations.of(context);
  final confirmed = await showDialog<bool>(
    context: context,
    builder: (context) => AlertDialog(
      key: const ValueKey('delete-report-dialog'),
      backgroundColor: AppColors.surface,
      surfaceTintColor: Colors.transparent,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppRadius.xl),
      ),
      title: Text(l10n.deleteReportQuestion, style: AppTextStyles.title),
      content: Text(
        l10n.deleteReportConfirmation,
        style: AppTextStyles.bodySecondary,
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(context).pop(false),
          style: TextButton.styleFrom(
            foregroundColor: AppColors.textSecondary,
            textStyle: AppTextStyles.button.copyWith(
              fontWeight: FontWeight.w500,
            ),
          ),
          child: Text(l10n.cancel),
        ),
        TextButton(
          key: const ValueKey('confirm-delete-report-button'),
          onPressed: () => Navigator.of(context).pop(true),
          style: TextButton.styleFrom(
            foregroundColor: AppColors.highText,
            textStyle: AppTextStyles.button,
          ),
          child: Text(l10n.delete),
        ),
      ],
    ),
  );

  return confirmed ?? false;
}
