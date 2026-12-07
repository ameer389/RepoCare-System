import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/health_summary_model.dart';

String heartStatusLabel(AppLocalizations l10n, String status) =>
    switch (status.toUpperCase()) {
      'GOOD' => l10n.heartStatusGood,
      'ATTENTION' => l10n.heartStatusAttention,
      'INCOMPLETE' => l10n.heartStatusIncomplete,
      _ => l10n.heartStatusUnknown,
    };

String heartComponentLabel(AppLocalizations l10n, String component) =>
    switch (component.toUpperCase()) {
      'BMI' => l10n.heartScoreBmi,
      'LIPIDS' => l10n.heartScoreLipids,
      'GLUCOSE' => l10n.heartScoreGlucose,
      _ => l10n.heartScoreComponentUnavailable,
    };

String heartReasonLabel(AppLocalizations l10n, String? reason) =>
    switch (reason?.toUpperCase()) {
      'AGE_NOT_ELIGIBLE' => l10n.heartScoreReasonAge,
      'MISSING_PROFILE_DATA' => l10n.heartScoreReasonProfile,
      'BMI_NOT_SCORED' => l10n.heartScoreReasonBmi,
      'NO_RECENT_RESULT' => l10n.heartScoreReasonRecent,
      'RESULT_NOT_SCORABLE' => l10n.heartScoreReasonScorable,
      _ => l10n.heartScoreReasonUnknown,
    };

/// Backend component points without a trailing `.0` (`87`, `87.5`).
String heartScorePointsText(num points) => points == points.roundToDouble()
    ? points.round().toString()
    : points.toString();

/// What the user can provide so an unavailable factor can be calculated
/// ("a blood glucose test", "your height and weight in your profile"), by
/// the backend reason code; null when there is nothing to provide (age,
/// BMI range not scored, unknown reasons).
String? heartReasonNeed(
  AppLocalizations l10n,
  String component,
  String? reason,
) {
  final code = component.trim().toUpperCase();
  return switch (reason?.trim().toUpperCase()) {
    'MISSING_PROFILE_DATA' => l10n.heartScoreNeedProfile,
    'NO_RECENT_RESULT' || 'RESULT_NOT_SCORABLE' => switch (code) {
      'LIPIDS' => l10n.heartScoreNeedLipidsTest,
      'GLUCOSE' => l10n.heartScoreNeedGlucoseTest,
      _ => null,
    },
    _ => null,
  };
}

/// The one-line sentence of an unavailable factor: "Unavailable — we need
/// a blood glucose test to calculate it", or the reason sentence when there
/// is nothing to provide.
String heartUnavailableSentence(
  AppLocalizations l10n,
  String component,
  String? reason,
) {
  final need = heartReasonNeed(l10n, component, reason);
  return need == null
      ? heartReasonLabel(l10n, reason)
      : l10n.heartScoreUnavailableNeed(need);
}

/// Score components in ring order (outer → inner).
const heartScoreComponentCodes = ['BMI', 'LIPIDS', 'GLUCOSE'];

/// What the user can do so a missing component can be calculated.
enum ScoreMissingAction {
  /// Upload a report (→ upload route).
  uploadReport,

  /// Complete the profile (→ edit profile route).
  completeProfile,
}

/// Why the backend returned no score: the components whose points are null
/// (in ring order; a component absent from `scoreBasis` counts as missing)
/// and the one action that helps, if any.
@immutable
class ScoreIncompleteInfo {
  const ScoreIncompleteInfo({required this.missing, required this.action});

  /// Backend component codes, e.g. `['GLUCOSE']`.
  final List<String> missing;
  final ScoreMissingAction? action;
}

/// The action for one missing component, by the backend reason code: none
/// when there is nothing to provide (age, BMI range not scored); the profile
/// for missing profile data or BMI; otherwise a report.
ScoreMissingAction? _missingAction(String code, String? reason) =>
    switch (reason?.trim().toUpperCase()) {
      'AGE_NOT_ELIGIBLE' || 'BMI_NOT_SCORED' => null,
      'MISSING_PROFILE_DATA' => ScoreMissingAction.completeProfile,
      _ =>
        code == 'BMI'
            ? ScoreMissingAction.completeProfile
            : ScoreMissingAction.uploadReport,
    };

/// Shared by the Dashboard hero and the Health score hero so both explain an
/// unavailable score the same way. A report is preferred over the profile
/// when both would help. Display mapping only: nothing is computed.
ScoreIncompleteInfo scoreIncompleteInfo(List<ScoreBasisItemModel> basis) {
  final missing = <String>[];
  final actions = <ScoreMissingAction>{};
  for (final code in heartScoreComponentCodes) {
    final item = basis
        .where((b) => b.component.trim().toUpperCase() == code)
        .firstOrNull;
    if (item?.points != null) continue;
    missing.add(code);
    final action = _missingAction(code, item?.reason);
    if (action != null) actions.add(action);
  }
  return ScoreIncompleteInfo(
    missing: missing,
    action: actions.contains(ScoreMissingAction.uploadReport)
        ? ScoreMissingAction.uploadReport
        : actions.firstOrNull,
  );
}

/// "Missing: Blood glucose, Blood lipids" / "ينقصها: سكر الدم، دهون الدم",
/// or null when nothing is missing.
String? scoreMissingText(AppLocalizations l10n, List<String> missing) {
  if (missing.isEmpty) return null;
  return l10n.heartScoreMissing(
    missing
        .map((code) => heartComponentLabel(l10n, code))
        .join(l10n.heartScoreListSeparator),
  );
}

/// Shown on a navy hero when the backend returns no score: one block that
/// says the score can't be calculated yet, what is missing and, when it
/// helps, a small glass button to upload a report or complete the profile.
class ScoreIncompleteExplanation extends StatelessWidget {
  const ScoreIncompleteExplanation({required this.basis, super.key});

  final List<ScoreBasisItemModel> basis;

  static const actionKey = ValueKey('score-incomplete-action');
  static const missingKey = ValueKey('score-incomplete-missing');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final info = scoreIncompleteInfo(basis);
    final missing = scoreMissingText(l10n, info.missing);
    final action = info.action;
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Icon(
          Icons.info_outline_rounded,
          size: 18,
          color: AppColors.onDarkMuted,
        ),
        const SizedBox(width: 8),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                l10n.heartScoreCantCalculate,
                style: AppTextStyles.label.copyWith(color: AppColors.onDark),
              ),
              if (missing != null) ...[
                const SizedBox(height: 2),
                Text(
                  missing,
                  key: missingKey,
                  style: AppTextStyles.caption.copyWith(
                    color: AppColors.onDarkSecondary,
                  ),
                ),
              ],
              if (action != null) ...[
                const SizedBox(height: 10),
                _GlassButton(
                  key: actionKey,
                  label: switch (action) {
                    ScoreMissingAction.uploadReport =>
                      l10n.heartScoreUploadAction,
                    ScoreMissingAction.completeProfile =>
                      l10n.heartScoreCompleteProfileAction,
                  },
                  icon: switch (action) {
                    ScoreMissingAction.uploadReport =>
                      Icons.upload_file_rounded,
                    ScoreMissingAction.completeProfile =>
                      Icons.person_outline_rounded,
                  },
                  onPressed: () => context.push(switch (action) {
                    ScoreMissingAction.uploadReport => AppRoutes.reportsUpload,
                    ScoreMissingAction.completeProfile => AppRoutes.profileEdit,
                  }),
                ),
              ],
            ],
          ),
        ),
      ],
    );
  }
}

/// Small translucent button for the navy hero.
class _GlassButton extends StatelessWidget {
  const _GlassButton({
    required this.label,
    required this.icon,
    required this.onPressed,
    super.key,
  });

  final String label;
  final IconData icon;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    return TextButton.icon(
      onPressed: onPressed,
      icon: Icon(icon, size: 16),
      label: Text(label),
      style: TextButton.styleFrom(
        foregroundColor: AppColors.onDark,
        backgroundColor: AppColors.onDarkGlass,
        textStyle: AppTextStyles.caption.copyWith(fontWeight: FontWeight.w600),
        padding: const EdgeInsets.symmetric(horizontal: 12),
        minimumSize: const Size(0, 36),
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(AppRadius.sm),
          side: const BorderSide(color: AppColors.onDarkGlassBorder),
        ),
      ),
    );
  }
}
