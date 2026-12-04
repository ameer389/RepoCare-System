import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/report_file_response.dart';
import '../controllers/report_file_controller.dart';
import '../providers/reports_providers.dart';

/// The uploaded file of a report (image or PDF).
class ReportFileViewerPage extends ConsumerWidget {
  const ReportFileViewerPage({required this.reportId, super.key});

  final String reportId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final fileState = ref.watch(reportFileControllerProvider(reportId));
    void retry() =>
        ref.read(reportFileControllerProvider(reportId).notifier).retry();

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(
            AppSpacing.screenPadding,
            AppSpacing.md,
            AppSpacing.screenPadding,
            AppSpacing.md,
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              AppPageHeader(
                key: const ValueKey('original-report-header'),
                title: AppLocalizations.of(context).originalReport,
                fallbackRoute: AppRoutes.reportDetails(reportId),
              ),
              const SizedBox(height: AppSpacing.md),
              Expanded(
                child: fileState.when(
                  loading: () => const AppSkeleton.box(
                    key: ValueKey('original-report-loading'),
                    width: double.infinity,
                    height: double.infinity,
                    radius: AppRadius.lg,
                  ),
                  error: (_, _) => _FileError(onRetry: retry),
                  data: (state) => _FileBody(state: state, onRetry: retry),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _FileBody extends ConsumerWidget {
  const _FileBody({required this.state, required this.onRetry});

  final ReportFileState state;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final file = state.file;

    return switch (state.status) {
      ReportFileLoadStatus.loaded when file != null => switch (file.kind) {
        ReportFileKind.jpeg ||
        ReportFileKind.png => _FileCard(child: _ImageViewer(file: file)),
        ReportFileKind.pdf => _FileCard(
          child: ref.watch(reportPdfViewerBuilderProvider)(context, file),
        ),
        ReportFileKind.unsupported => _UnsupportedFile(onRetry: onRetry),
      },
      ReportFileLoadStatus.unsupported => _UnsupportedFile(onRetry: onRetry),
      ReportFileLoadStatus.notFound => _FileNotFound(onRetry: onRetry),
      ReportFileLoadStatus.failure ||
      ReportFileLoadStatus.loaded => _FileError(onRetry: onRetry),
    };
  }
}

/// White rounded card with a subtle border that holds the file.
class _FileCard extends StatelessWidget {
  const _FileCard({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return AppCard(
      key: const ValueKey('original-report-card'),
      padding: const EdgeInsets.all(AppSpacing.sm),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(AppRadius.md),
        child: SizedBox.expand(child: child),
      ),
    );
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

/// Centres a state view and lets it scroll on short screens.
class _StateFrame extends StatelessWidget {
  const _StateFrame({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Center(child: SingleChildScrollView(child: child));
  }
}

class _FileError extends StatelessWidget {
  const _FileError({required this.onRetry});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    return _StateFrame(
      child: AppErrorState(
        key: const ValueKey('original-report-error'),
        title: AppLocalizations.of(context).unableToLoadOriginalReport,
        icon: Icons.cloud_off_rounded,
        retryKey: const ValueKey('original-report-retry-button'),
        onRetry: onRetry,
      ),
    );
  }
}

class _FileNotFound extends StatelessWidget {
  const _FileNotFound({required this.onRetry});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return _StateFrame(
      child: AppEmptyState(
        key: const ValueKey('original-report-not-found'),
        title: l10n.fileNotFound,
        icon: Icons.search_off_rounded,
        iconColor: AppColors.textSecondary,
        iconTint: AppColors.neutralTint,
        actionKey: const ValueKey('original-report-retry-button'),
        actionLabel: l10n.retry,
        actionIcon: Icons.refresh_rounded,
        onAction: onRetry,
      ),
    );
  }
}

class _UnsupportedFile extends StatelessWidget {
  const _UnsupportedFile({required this.onRetry});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return _StateFrame(
      child: AppEmptyState(
        key: const ValueKey('original-report-unsupported'),
        title: l10n.unsupportedFileType,
        icon: Icons.insert_drive_file_outlined,
        iconColor: AppColors.lowText,
        iconTint: AppColors.lowTint,
        actionKey: const ValueKey('original-report-retry-button'),
        actionLabel: l10n.retry,
        actionIcon: Icons.refresh_rounded,
        onAction: onRetry,
      ),
    );
  }
}
