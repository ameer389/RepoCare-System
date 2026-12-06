import 'dart:async';

import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_info_note.dart';
import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../../dashboard/presentation/widgets/dashboard_formatting.dart';
import '../../../data/google_health_exception.dart';
import '../../../data/models/google_health_models.dart';
import '../../controllers/google_health_controller.dart';

/// When Google Health last synced, in big clear words, the result of that
/// sync, "Sync now" and the outcome of a manual sync.
class GoogleHealthSyncCard extends StatelessWidget {
  const GoogleHealthSyncCard({
    required this.state,
    required this.now,
    required this.onSync,
    super.key,
  });

  final GoogleHealthState state;
  final DateTime now;

  /// Null disables "Sync now" (expired access, connecting, disconnecting).
  final Future<void> Function()? onSync;

  /// Widest the last-result pill may grow before its label is cut.
  static const double chipMaxWidth = 120;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = state.status;
    final lastSync = status.lastSyncAt;
    final partial = status.lastSyncResult == GoogleHealthSyncResultKind.partial;
    final feedback = state.feedback;
    final sync = onSync;

    return AppCard(
      key: const ValueKey('google-health-sync'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  l10n.googleHealthSyncTitle,
                  style: AppTextStyles.caption,
                ),
              ),
              if (lastSync != null)
                ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: chipMaxWidth),
                  child: AppStatusChip(
                    key: ValueKey(
                      'google-health-last-result-${status.lastSyncResult.name}',
                    ),
                    tone: partial ? AppStatusTone.low : AppStatusTone.normal,
                    label: partial
                        ? l10n.googleHealthSyncPartial
                        : l10n.googleHealthSyncUpToDate,
                    dense: true,
                  ),
                ),
            ],
          ),
          const SizedBox(height: 2),
          Text(
            lastSync == null
                ? l10n.googleHealthNeverSynced
                : l10n.deviceLastSynced(
                    bidiIsolate(
                      dashboardRelativeTime(lastSync.toLocal(), now, l10n),
                    ),
                  ),
            key: const ValueKey('google-health-last-sync'),
            style: AppTextStyles.titleLarge,
          ),
          if (partial && feedback == null) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.googleHealthSyncPartialHint,
              key: const ValueKey('google-health-partial-hint'),
              style: AppTextStyles.caption.copyWith(
                color: AppColors.textSecondary,
              ),
            ),
          ],
          const SizedBox(height: 14),
          AppButton(
            key: const ValueKey('google-health-sync-now'),
            label: l10n.googleHealthSyncNow,
            icon: Icons.sync_rounded,
            variant: AppButtonVariant.soft,
            isLoading: state.syncing,
            onPressed: sync == null ? null : () => unawaited(sync()),
          ),
          if (feedback != null) ...[
            const SizedBox(height: 10),
            AppInfoNote(
              key: const ValueKey('google-health-sync-feedback'),
              text: googleHealthSyncFeedbackMessage(feedback, l10n),
              icon: googleHealthSyncFeedbackIsWarning(feedback)
                  ? Icons.info_outline_rounded
                  : Icons.check_circle_outline_rounded,
              tone: googleHealthSyncFeedbackIsWarning(feedback)
                  ? AppInfoNoteTone.warning
                  : AppInfoNoteTone.success,
              liveRegion: true,
            ),
          ],
        ],
      ),
    );
  }
}

/// A failed or partial sync needs attention; anything else went through.
bool googleHealthSyncFeedbackIsWarning(GoogleHealthSyncFeedback feedback) {
  final result = feedback.result;
  return result == null || result.result == GoogleHealthSyncResultKind.partial;
}

String googleHealthSyncFeedbackMessage(
  GoogleHealthSyncFeedback feedback,
  AppLocalizations l10n,
) {
  final result = feedback.result;
  if (result != null) {
    return switch (result.result) {
      GoogleHealthSyncResultKind.partial => l10n.googleHealthSyncDonePartial,
      GoogleHealthSyncResultKind.skippedRecent => l10n.googleHealthSyncSkipped,
      GoogleHealthSyncResultKind.success ||
      GoogleHealthSyncResultKind.unknown => l10n.googleHealthSyncDone,
    };
  }
  final retryAfter = feedback.retryAfter;
  return switch (feedback.error) {
    GoogleHealthErrorKind.throttled =>
      retryAfter == null
          ? l10n.googleHealthSyncThrottledShort
          : l10n.googleHealthSyncThrottled(retryAfter.inSeconds),
    GoogleHealthErrorKind.syncInProgress => l10n.googleHealthSyncInProgress,
    GoogleHealthErrorKind.providerUnavailable =>
      l10n.googleHealthSyncProviderUnavailable,
    GoogleHealthErrorKind.needsReauth => l10n.googleHealthReconnectNotice,
    GoogleHealthErrorKind.network => l10n.googleHealthSyncNetworkError,
    GoogleHealthErrorKind.sessionExpired =>
      l10n.googleHealthNoticeSessionExpired,
    _ => l10n.googleHealthSyncFailed,
  };
}
