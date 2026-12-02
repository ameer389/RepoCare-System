import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/glucose_data_exception.dart';
import '../../data/models/glucose_data_models.dart';
import '../../domain/carelink_export_guide.dart';
import '../controllers/carelink_import_controller.dart';
import '../providers/glucose_data_providers.dart';
import '../widgets/carelink_formatting.dart';
import '../widgets/devices_header.dart';

// Imports a CareLink Personal CSV export: choose the file, confirm the time
// zone its local times are in, import, then see what was saved.
class CareLinkImportPage extends ConsumerStatefulWidget {
  const CareLinkImportPage({super.key});

  @override
  ConsumerState<CareLinkImportPage> createState() => _CareLinkImportPageState();
}

class _CareLinkImportPageState extends ConsumerState<CareLinkImportPage> {
  bool _suggested = false;

  void _suggest(GlucoseSourcesData? sources) {
    if (_suggested || sources == null) {
      return;
    }
    _suggested = true;
    final zone = suggestedCareLinkTimeZone(
      previousImportZone: sources.latestImport?.timeZone,
      deviceOffset: ref.read(careLinkDeviceOffsetProvider),
    );
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) {
        ref
            .read(careLinkImportControllerProvider.notifier)
            .suggestTimeZone(zone);
      }
    });
  }

  Future<void> _confirmZoneChange(String previous, String selected) async {
    final l10n = AppLocalizations.of(context);
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        key: const ValueKey('carelink-zone-mismatch-dialog'),
        title: Text(l10n.careLinkTimeZoneMismatchTitle),
        content: Text(l10n.careLinkTimeZoneMismatchMessage(previous, selected)),
        actions: [
          TextButton(
            key: const ValueKey('carelink-zone-mismatch-cancel'),
            onPressed: () => Navigator.of(dialogContext).pop(false),
            child: Text(l10n.cancel),
          ),
          TextButton(
            key: const ValueKey('carelink-zone-mismatch-confirm'),
            onPressed: () => Navigator.of(dialogContext).pop(true),
            child: Text(l10n.careLinkTimeZoneMismatchConfirm),
          ),
        ],
      ),
    );
    if (confirmed == true && mounted) {
      await ref
          .read(careLinkImportControllerProvider.notifier)
          .submit(confirmTimeZoneChange: true);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final state = ref.watch(careLinkImportControllerProvider);
    final controller = ref.read(careLinkImportControllerProvider.notifier);
    _suggest(ref.watch(glucoseSourcesProvider).asData?.value);

    ref.listen(careLinkImportControllerProvider, (previous, next) {
      final zone = next.timeZone;
      final earlier = next.previousTimeZone;
      if (next.error == GlucoseDataErrorKind.timezoneMismatch &&
          previous?.error != GlucoseDataErrorKind.timezoneMismatch &&
          earlier != null &&
          zone != null) {
        unawaited(_confirmZoneChange(earlier, zone));
      }
    });

    final result = state.result;
    final error = state.error;
    final textTheme = Theme.of(context).textTheme;
    final body = textTheme.bodyMedium?.copyWith(
      color: AppColors.textPrimary,
      fontWeight: FontWeight.w600,
      height: 1.35,
    );

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: ListView(
          key: const ValueKey('carelink-import'),
          padding: const EdgeInsets.fromLTRB(
            AppSpacing.lg,
            AppSpacing.md,
            AppSpacing.lg,
            AppSpacing.xl,
          ),
          children: [
            DevicesHeader(
              title: l10n.careLinkImportTitle,
              onBack: () => context.canPop()
                  ? context.pop()
                  : context.go(AppRoutes.devicesGlucoseInsights),
            ),
            const SizedBox(height: AppSpacing.lg),
            Text(l10n.careLinkImportIntro, style: body),
            const SizedBox(height: AppSpacing.xs),
            TextButton(
              key: const ValueKey('carelink-import-guide'),
              onPressed: () =>
                  context.push(AppRoutes.devicesGlucoseInsightsCareLinkGuide),
              style: TextButton.styleFrom(
                padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
                alignment: AlignmentDirectional.centerStart,
              ),
              child: Text(
                l10n.careLinkExportGuideLink,
                style: textTheme.bodyMedium?.copyWith(
                  color: AppColors.primary,
                  fontWeight: FontWeight.w700,
                  decoration: TextDecoration.underline,
                  decorationColor: AppColors.primary,
                ),
              ),
            ),
            const SizedBox(height: AppSpacing.sm),
            _Card(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  AppButton(
                    key: const ValueKey('carelink-choose-file'),
                    label: state.fileName == null
                        ? l10n.careLinkChooseFile
                        : l10n.careLinkChangeFile,
                    icon: Icons.folder_open_rounded,
                    variant: AppButtonVariant.secondary,
                    onPressed: state.busy
                        ? null
                        : () => unawaited(controller.pickFile()),
                  ),
                  if (state.fileName case final name?) ...[
                    const SizedBox(height: AppSpacing.sm),
                    Text(
                      l10n.careLinkSelectedFile(name),
                      key: const ValueKey('carelink-selected-file'),
                      style: body,
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(height: AppSpacing.md),
            _TimeZoneCard(state: state, controller: controller),
            const SizedBox(height: AppSpacing.md),
            AppButton(
              key: const ValueKey('carelink-import-submit'),
              label: l10n.careLinkImportSubmit,
              icon: Icons.upload_rounded,
              isLoading: state.busy,
              onPressed: state.canImport
                  ? () => unawaited(controller.submit())
                  : null,
            ),
            if (state.busy) ...[
              const SizedBox(height: AppSpacing.md),
              LinearProgressIndicator(
                key: const ValueKey('carelink-progress'),
                value: state.phase == CareLinkImportPhase.uploading
                    ? state.progress
                    : null,
              ),
              const SizedBox(height: AppSpacing.xs),
              Text(
                state.phase == CareLinkImportPhase.uploading
                    ? l10n.careLinkUploading((state.progress * 100).round())
                    : l10n.careLinkProcessing,
                key: const ValueKey('carelink-progress-text'),
                style: body,
              ),
            ],
            if (error != null &&
                error != GlucoseDataErrorKind.timezoneMismatch &&
                result == null) ...[
              const SizedBox(height: AppSpacing.md),
              _Banner(
                key: const ValueKey('carelink-error'),
                message: careLinkErrorMessage(error, l10n),
                warning: true,
              ),
            ],
            if (result != null) ...[
              const SizedBox(height: AppSpacing.md),
              _Summary(
                result: result,
                onRetry:
                    result.outcome == CareLinkImportOutcome.partialFailure &&
                        !state.busy
                    ? () => unawaited(controller.submit())
                    : null,
              ),
            ],
            const SizedBox(height: AppSpacing.md),
            Text(
              l10n.careLinkPrivacyNote,
              key: const ValueKey('carelink-privacy-note'),
              textAlign: TextAlign.center,
              style: textTheme.bodySmall?.copyWith(
                color: AppColors.textSecondary,
                fontWeight: FontWeight.w600,
                height: 1.3,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _TimeZoneCard extends StatelessWidget {
  const _TimeZoneCard({required this.state, required this.controller});

  final CareLinkImportState state;
  final CareLinkImportController controller;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;
    final selected = state.timeZone;
    final zones = [
      ...careLinkTimeZones,
      if (selected != null && !careLinkTimeZones.contains(selected)) selected,
    ];
    return _Card(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.careLinkTimeZoneTitle,
            style: textTheme.titleSmall?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w800,
            ),
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(
            l10n.careLinkTimeZoneHelp,
            style: textTheme.bodySmall?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w600,
              height: 1.3,
            ),
          ),
          const SizedBox(height: AppSpacing.sm),
          DropdownButton<String>(
            key: const ValueKey('carelink-time-zone'),
            isExpanded: true,
            value: selected,
            hint: Text(l10n.careLinkTimeZoneHint),
            items: [
              for (final zone in zones)
                DropdownMenuItem(
                  value: zone,
                  child: Text(zone, textDirection: TextDirection.ltr),
                ),
            ],
            onChanged: state.busy
                ? null
                : (zone) {
                    if (zone != null) {
                      controller.selectTimeZone(zone);
                    }
                  },
          ),
          // Its own Material, so the tap ink shows on the card.
          Material(
            type: MaterialType.transparency,
            child: CheckboxListTile(
              key: const ValueKey('carelink-time-zone-confirm'),
              contentPadding: EdgeInsets.zero,
              controlAffinity: ListTileControlAffinity.leading,
              value: state.timeZoneConfirmed,
              onChanged: selected == null || state.busy
                  ? null
                  : (value) => controller.confirmTimeZone(value ?? false),
              title: Text(
                l10n.careLinkTimeZoneConfirm,
                style: textTheme.bodyMedium?.copyWith(
                  color: AppColors.textPrimary,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _Summary extends StatelessWidget {
  const _Summary({required this.result, required this.onRetry});

  final CareLinkImportResult result;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;
    final date = intl.DateFormat.yMMMd(l10n.localeName);
    final from = result.observedFrom;
    final to = result.observedTo;
    final partial = result.outcome == CareLinkImportOutcome.partialFailure;
    final line = textTheme.bodyMedium?.copyWith(
      color: AppColors.textPrimary,
      fontWeight: FontWeight.w600,
      height: 1.35,
    );
    final caption = textTheme.bodySmall?.copyWith(
      color: AppColors.textSecondary,
      fontWeight: FontWeight.w600,
      height: 1.3,
    );

    return _Card(
      key: const ValueKey('carelink-summary'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            l10n.careLinkSummaryTitle,
            style: textTheme.titleSmall?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w800,
            ),
          ),
          const SizedBox(height: AppSpacing.sm),
          _Banner(
            key: ValueKey('carelink-outcome-${result.outcome.name}'),
            message: switch (result.outcome) {
              CareLinkImportOutcome.succeeded => l10n.careLinkResultSucceeded,
              CareLinkImportOutcome.alreadyImported =>
                l10n.careLinkResultAlreadyImported,
              CareLinkImportOutcome.partialFailure =>
                l10n.careLinkResultPartial,
            },
            warning: partial,
          ),
          const SizedBox(height: AppSpacing.sm),
          Text(l10n.careLinkCountAccepted(result.accepted), style: line),
          if (result.updated > 0)
            Text(l10n.careLinkCountUpdated(result.updated), style: line),
          Text(l10n.careLinkCountDuplicate(result.duplicate), style: line),
          Text(l10n.careLinkCountUnsupported(result.unsupported), style: line),
          Text(l10n.careLinkCountUncertain(result.uncertain), style: line),
          Text(l10n.careLinkCountRejected(result.rejected), style: line),
          if (result.failed > 0)
            Text(
              l10n.careLinkCountFailed(result.failed),
              key: const ValueKey('carelink-count-failed'),
              style: line,
            ),
          const SizedBox(height: AppSpacing.sm),
          if (from != null && to != null)
            Text(
              l10n.careLinkObservedSpan(
                date.format(from.toLocal()),
                date.format(to.toLocal()),
              ),
              style: caption,
            ),
          Text(l10n.careLinkUsedTimeZone(result.timeZone), style: caption),
          if (!result.insulinComplete) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.careLinkInsulinIncomplete,
              key: const ValueKey('carelink-insulin-incomplete'),
              style: caption,
            ),
          ],
          const SizedBox(height: AppSpacing.md),
          if (partial)
            AppButton(
              key: const ValueKey('carelink-retry'),
              label: l10n.careLinkRetry,
              icon: Icons.refresh_rounded,
              onPressed: onRetry,
            )
          else
            AppButton(
              key: const ValueKey('carelink-view-insights'),
              label: l10n.careLinkViewInsights,
              icon: Icons.show_chart_rounded,
              variant: AppButtonVariant.secondary,
              onPressed: () => context.canPop()
                  ? context.pop()
                  : context.go(AppRoutes.devicesGlucoseInsights),
            ),
        ],
      ),
    );
  }
}

class _Banner extends StatelessWidget {
  const _Banner({required this.message, required this.warning, super.key});

  final String message;
  final bool warning;

  @override
  Widget build(BuildContext context) {
    final accent = warning ? const Color(0xFFB46A00) : AppColors.blue;
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: warning
            ? const Color(0xFFFFF0C2)
            : AppColors.blue.withValues(alpha: 0.10),
        borderRadius: BorderRadius.circular(AppRadius.md),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(
            warning ? Icons.info_outline_rounded : Icons.check_circle_outline,
            color: accent,
            size: 20,
          ),
          const SizedBox(width: AppSpacing.sm),
          Expanded(
            child: Text(
              message,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w600,
                height: 1.35,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _Card extends StatelessWidget {
  const _Card({required this.child, super.key});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: child,
    );
  }
}
