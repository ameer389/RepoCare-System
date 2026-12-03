import 'package:flutter/material.dart';
import '../../../../l10n/app_localizations.dart';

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

class HealthScoreRing extends StatelessWidget {
  const HealthScoreRing({required this.score, this.size = 104, super.key});
  final int? score;
  final double size;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      label: score == null
          ? '${l10n.heartHealthScore}: ${l10n.heartScoreUnavailable}'
          : l10n.heartScoreSemantic(score!),
      child: ExcludeSemantics(
        child: SizedBox.square(
          dimension: size,
          child: Stack(
            alignment: Alignment.center,
            children: [
              SizedBox.square(
                dimension: size,
                child: CircularProgressIndicator(
                  value: score == null ? 0 : score!.clamp(0, 100) / 100,
                  strokeWidth: 7,
                  backgroundColor: Colors.white.withValues(alpha: .25),
                  color: Colors.white,
                ),
              ),
              Padding(
                padding: const EdgeInsets.all(12),
                child: score == null
                    ? Text(
                        l10n.heartScoreUnavailable,
                        textAlign: TextAlign.center,
                        style: Theme.of(context).textTheme.labelSmall?.copyWith(
                          color: Colors.white,
                          fontWeight: FontWeight.w700,
                        ),
                      )
                    : Directionality(
                        textDirection: TextDirection.ltr,
                        child: FittedBox(
                          fit: BoxFit.scaleDown,
                          child: Text(
                            '$score',
                            textAlign: TextAlign.center,
                            style: Theme.of(context).textTheme.headlineMedium
                                ?.copyWith(
                                  color: Colors.white,
                                  fontWeight: FontWeight.w700,
                                ),
                          ),
                        ),
                      ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
