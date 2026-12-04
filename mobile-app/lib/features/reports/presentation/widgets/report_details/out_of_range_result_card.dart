import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_range_bar.dart';
import '../../../../../core/widgets/app_skeleton.dart';
import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/biomarker_response.dart';
import '../../../data/models/report_insight_response.dart';
import '../../controllers/report_details_controller.dart';
import '../../report_formatting.dart';
import '../../report_presentation.dart';
import '../ask_about_biomarker_button.dart';
import '../backend_insight_text.dart';

/// One out-of-range result: name, flag chip, value, range bar, reference and
/// a collapsible "about / what it may mean" explanation.
class OutOfRangeResultCard extends StatelessWidget {
  const OutOfRangeResultCard({
    required this.reportId,
    required this.biomarker,
    required this.insightStatus,
    required this.expanded,
    required this.onToggle,
    this.explanation,
    this.distinctFinding,
    this.insightLanguage,
    super.key,
  });

  final String reportId;
  final BiomarkerResponse biomarker;
  final ReportInsightStatus insightStatus;
  final bool expanded;
  final VoidCallback onToggle;
  final BiomarkerExplanationResponse? explanation;

  /// Abnormal finding whose message is not already the explanation meaning.
  final AbnormalFindingResponse? distinctFinding;

  final String? insightLanguage;

  static const animationDuration = Duration(milliseconds: 200);

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final code = biomarker.code;
    final reference = biomarkerReferenceRange(biomarker);
    const radius = AppRadius.lg;

    return AppCard(
      key: ValueKey('biomarker-card-$code'),
      padding: EdgeInsets.zero,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          InkWell(
            key: ValueKey('biomarker-card-header-$code'),
            borderRadius: const BorderRadius.vertical(
              top: Radius.circular(radius),
            ),
            onTap: () =>
                context.push(AppRoutes.reportBiomarkerDetails(reportId, code)),
            child: Padding(
              padding: const EdgeInsets.fromLTRB(16, 16, 16, 12),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            BidiNameText(
                              biomarker.displayName,
                              key: ValueKey('biomarker-name-$code'),
                              maxLines: 2,
                              style: AppTextStyles.itemTitle,
                            ),
                            const SizedBox(height: 4),
                            AppStatusChip.fromFlag(
                              biomarker.flag,
                              key: ValueKey(
                                'biomarker-flag-${biomarker.flag!.toUpperCase()}',
                              ),
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(width: 12),
                      Flexible(
                        child: BidiValueUnit(
                          key: ValueKey('biomarker-value-$code'),
                          value: biomarkerValueText(biomarker, l10n),
                          unit: biomarker.unit,
                          textAlign: TextAlign.end,
                          valueStyle: AppTextStyles.metricL.copyWith(
                            color: reportValueColor(biomarker.flag),
                          ),
                          unitStyle: AppTextStyles.unit,
                        ),
                      ),
                    ],
                  ),
                  if (shouldShowRangeIndicator(biomarker)) ...[
                    const SizedBox(height: 14),
                    AppRangeBar(
                      key: const ValueKey('biomarker-range-indicator'),
                      value: biomarker.value,
                      referenceMin: biomarker.referenceMin,
                      referenceMax: biomarker.referenceMax,
                      referenceRule: biomarker.referenceRule,
                      valueComparator: biomarker.valueComparator,
                      flag: biomarker.flag,
                    ),
                  ],
                  const SizedBox(height: 10),
                  if (reference == null)
                    Text(
                      l10n.referenceNotAvailable,
                      key: ValueKey('biomarker-reference-$code'),
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: AppTextStyles.caption,
                    )
                  else
                    BidiLabeledValue(
                      key: ValueKey('biomarker-reference-$code'),
                      label: '${l10n.referenceRange}:',
                      value: reference,
                      valueKey: ValueKey('biomarker-reference-range-$code'),
                      style: AppTextStyles.caption,
                    ),
                ],
              ),
            ),
          ),
          AnimatedSize(
            duration: animationDuration,
            curve: Curves.easeOut,
            alignment: AlignmentDirectional.topCenter,
            child: expanded
                ? _Explanation(card: this)
                : _CollapsedRow(code: code, onTap: onToggle),
          ),
        ],
      ),
    );
  }
}

class _CollapsedRow extends StatelessWidget {
  const _CollapsedRow({required this.code, required this.onTap});

  final String code;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return InkWell(
      key: ValueKey('biomarker-expand-$code'),
      onTap: onTap,
      borderRadius: const BorderRadius.vertical(
        bottom: Radius.circular(AppRadius.lg),
      ),
      child: Semantics(
        button: true,
        expanded: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 14),
          child: Row(
            children: [
              Expanded(
                child: Text(
                  l10n.reportWhatDoesItMean,
                  style: AppTextStyles.label.copyWith(color: AppColors.brand),
                ),
              ),
              const Icon(
                Icons.expand_more_rounded,
                size: 20,
                color: AppColors.textTertiary,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _Explanation extends StatelessWidget {
  const _Explanation({required this.card});

  final OutOfRangeResultCard card;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final about = card.explanation?.about.trim() ?? '';
    final meaning = card.explanation?.meaning.trim() ?? '';
    final finding = card.distinctFinding?.message.trim() ?? '';
    final hasText =
        about.isNotEmpty || meaning.isNotEmpty || finding.isNotEmpty;
    final headingStyle = AppTextStyles.label.copyWith(
      color: AppColors.brandDark,
      fontWeight: FontWeight.w600,
    );
    final language = card.insightLanguage;

    final Widget body;
    if (card.insightStatus == ReportInsightStatus.loading && !hasText) {
      body = const Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          AppSkeleton.line(),
          SizedBox(height: 8),
          FractionallySizedBox(widthFactor: 0.7, child: AppSkeleton.line()),
        ],
      );
    } else if (hasText) {
      body = Column(
        key: ValueKey('insight-explanation-${card.biomarker.code}'),
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (about.isNotEmpty) ...[
            Text(l10n.aboutThisTest, style: headingStyle),
            const SizedBox(height: 4),
            BackendInsightText(about, language),
          ],
          if (meaning.isNotEmpty || finding.isNotEmpty) ...[
            if (about.isNotEmpty) const SizedBox(height: 10),
            Text(l10n.whatYourResultMayMean, style: headingStyle),
            const SizedBox(height: 4),
            if (meaning.isNotEmpty) BackendInsightText(meaning, language),
            if (meaning.isNotEmpty && finding.isNotEmpty)
              const SizedBox(height: 6),
            if (finding.isNotEmpty) BackendInsightText(finding, language),
          ],
        ],
      );
    } else {
      body = Text(
        l10n.noAdditionalBiomarkerInfo,
        style: AppTextStyles.bodyLong.copyWith(color: AppColors.textSecondary),
      );
    }

    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 0, 16, 14),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const Divider(height: 1, thickness: 1, color: AppColors.divider),
          const SizedBox(height: 12),
          body,
          const SizedBox(height: 12),
          Wrap(
            spacing: 8,
            runSpacing: 4,
            crossAxisAlignment: WrapCrossAlignment.center,
            children: [
              AskAboutBiomarkerButton(
                key: const ValueKey('ask-about-this-button'),
                reportId: card.reportId,
                biomarker: card.biomarker,
                insightStatus: card.insightStatus,
                label: l10n.reportAskAboutResult,
              ),
              TextButton(
                key: ValueKey('biomarker-collapse-${card.biomarker.code}'),
                onPressed: card.onToggle,
                style: TextButton.styleFrom(
                  foregroundColor: AppColors.textSecondary,
                  textStyle: AppTextStyles.label,
                  minimumSize: const Size(44, 36),
                  padding: const EdgeInsets.symmetric(horizontal: 8),
                ),
                child: Text(l10n.reportHideExplanation),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
