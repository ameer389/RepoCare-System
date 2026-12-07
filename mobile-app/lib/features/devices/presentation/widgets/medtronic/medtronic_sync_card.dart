import 'dart:async';

import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_info_note.dart';
import '../../../../../core/widgets/app_section_header.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../../dashboard/presentation/widgets/dashboard_formatting.dart';
import '../../controllers/medtronic_controller.dart';
import '../medtronic_formatting.dart';

/// How Medtronic syncs (automatically or only on request), when it last
/// synced, "Sync now" and the outcome of a manual sync.
class MedtronicSyncCard extends StatelessWidget {
  const MedtronicSyncCard({
    required this.state,
    required this.now,
    required this.onSync,
    super.key,
  });

  final MedtronicState state;
  final DateTime now;

  /// Null disables "Sync now" (not connected, or another action running).
  final Future<void> Function()? onSync;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final lastSync = state.status.lastSyncAt;
    final automatic = state.status.automaticSync;
    final feedback = state.feedback;
    final sync = onSync;

    return AppCard(
      key: const ValueKey('medtronic-sync'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          AppSectionHeader(title: l10n.medtronicSyncTitle),
          const SizedBox(height: 2),
          Text(
            lastSync == null
                ? l10n.medtronicNeverSynced
                : l10n.medtronicLastSync(
                    bidiIsolate(
                      dashboardRelativeTime(lastSync.toLocal(), now, l10n),
                    ),
                  ),
            key: const ValueKey('medtronic-last-sync'),
            style: AppTextStyles.titleLarge,
          ),
          if (state.status.lastSyncFailed) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.medtronicLastSyncFailed,
              key: const ValueKey('medtronic-last-sync-failed'),
              style: AppTextStyles.caption.copyWith(color: AppColors.lowText),
            ),
          ],
          const SizedBox(height: 10),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Padding(
                padding: const EdgeInsets.only(top: 1),
                child: Icon(
                  automatic
                      ? Icons.autorenew_rounded
                      : Icons.touch_app_outlined,
                  size: 16,
                  color: automatic ? AppColors.normal : AppColors.textSecondary,
                ),
              ),
              const SizedBox(width: 6),
              Expanded(
                child: Text(
                  automatic
                      ? l10n.medtronicSyncAutomatic
                      : l10n.medtronicSyncManualOnly,
                  key: ValueKey(
                    automatic
                        ? 'medtronic-sync-automatic'
                        : 'medtronic-sync-manual-only',
                  ),
                  style: AppTextStyles.caption,
                ),
              ),
            ],
          ),
          const SizedBox(height: 14),
          AppButton(
            key: const ValueKey('medtronic-sync-action'),
            label: state.syncing
                ? l10n.medtronicSyncing
                : l10n.medtronicSyncNow,
            icon: Icons.sync_rounded,
            variant: AppButtonVariant.soft,
            isLoading: state.syncing,
            onPressed: sync == null ? null : () => unawaited(sync()),
          ),
          if (feedback != null) ...[
            const SizedBox(height: 10),
            AppInfoNote(
              key: const ValueKey('medtronic-sync-feedback'),
              text: medtronicSyncFeedbackMessage(feedback, l10n),
              icon: medtronicSyncFeedbackIsPositive(feedback)
                  ? Icons.check_circle_outline_rounded
                  : Icons.info_outline_rounded,
              tone: medtronicSyncFeedbackIsPositive(feedback)
                  ? AppInfoNoteTone.success
                  : AppInfoNoteTone.warning,
              liveRegion: true,
            ),
          ],
        ],
      ),
    );
  }
}
