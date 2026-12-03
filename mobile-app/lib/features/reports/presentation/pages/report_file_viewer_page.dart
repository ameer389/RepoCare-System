import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/report_file_response.dart';
import '../controllers/report_file_controller.dart';
import '../providers/reports_providers.dart';

class ReportFileViewerPage extends ConsumerWidget {
  const ReportFileViewerPage({required this.reportId, super.key});

  final String reportId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final fileState = ref.watch(reportFileControllerProvider(reportId));

    return Scaffold(
      backgroundColor: AppColors.background,
      appBar: AppBar(
        backgroundColor: AppColors.background,
        foregroundColor: AppColors.textPrimary,
        elevation: 0,
        leading: IconButton(
          tooltip: AppLocalizations.of(context).backTooltip,
          icon: const BackButtonIcon(),
          onPressed: () => context.canPop()
              ? context.pop()
              : context.go(AppRoutes.reportDetails(reportId)),
        ),
        title: Text(AppLocalizations.of(context).originalReport),
      ),
      body: SafeArea(
        child: fileState.when(
          loading: () => const Center(child: CircularProgressIndicator()),
          error: (_, _) => _FileFailure(
            message: AppLocalizations.of(context).unableToLoadOriginalReport,
            onRetry: () => ref
                .read(reportFileControllerProvider(reportId).notifier)
                .retry(),
          ),
          data: (state) => _FileBody(reportId: reportId, state: state),
        ),
      ),
    );
  }
}

class _FileBody extends ConsumerWidget {
  const _FileBody({required this.reportId, required this.state});

  final String reportId;
  final ReportFileState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final file = state.file;

    return switch (state.status) {
      ReportFileLoadStatus.loaded when file != null => switch (file.kind) {
        ReportFileKind.jpeg || ReportFileKind.png => _ImageViewer(file: file),
        ReportFileKind.pdf => ref.watch(reportPdfViewerBuilderProvider)(
          context,
          file,
        ),
        ReportFileKind.unsupported => _FileFailure(
          message: l10n.unsupportedFileType,
          onRetry: () =>
              ref.read(reportFileControllerProvider(reportId).notifier).retry(),
        ),
      },
      ReportFileLoadStatus.unsupported => _FileFailure(
        message: l10n.unsupportedFileType,
        onRetry: () =>
            ref.read(reportFileControllerProvider(reportId).notifier).retry(),
      ),
      ReportFileLoadStatus.notFound => _FileFailure(
        message: l10n.fileNotFound,
        onRetry: () =>
            ref.read(reportFileControllerProvider(reportId).notifier).retry(),
      ),
      ReportFileLoadStatus.failure ||
      ReportFileLoadStatus.loaded => _FileFailure(
        message: l10n.unableToLoadOriginalReport,
        onRetry: () =>
            ref.read(reportFileControllerProvider(reportId).notifier).retry(),
      ),
    };
  }
}

class _ImageViewer extends StatelessWidget {
  const _ImageViewer({required this.file});

  final ReportFileResponse file;

  @override
  Widget build(BuildContext context) {
    return InteractiveViewer(
      minScale: 0.6,
      maxScale: 4,
      child: Center(
        child: Image.memory(
          file.bytes,
          key: const ValueKey('original-report-image-viewer'),
          fit: BoxFit.contain,
        ),
      ),
    );
  }
}

class _FileFailure extends StatelessWidget {
  const _FileFailure({required this.message, required this.onRetry});

  final String message;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Center(
      child: Padding(
        padding: const EdgeInsets.all(AppSpacing.lg),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(
              Icons.insert_drive_file_outlined,
              color: AppColors.textSecondary,
              size: 48,
            ),
            const SizedBox(height: AppSpacing.md),
            Text(
              message,
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w700,
              ),
            ),
            const SizedBox(height: AppSpacing.md),
            FilledButton.icon(
              onPressed: onRetry,
              icon: const Icon(Icons.refresh_rounded),
              label: Text(l10n.tryAgain),
            ),
          ],
        ),
      ),
    );
  }
}
