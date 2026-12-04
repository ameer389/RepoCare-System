import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_icon_tile.dart';
import '../../../../../core/widgets/app_skeleton.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/biomarker_response.dart';
import '../../../data/models/report_insight_response.dart';
import '../../controllers/report_details_controller.dart';
import '../../report_presentation.dart';
import '../ask_about_biomarker_button.dart';
import '../backend_insight_text.dart';

/// "Why this matters": the backend's "about" and "what your result may
/// mean" texts for one biomarker, and "Ask about this".
class BiomarkerWhyCard extends StatelessWidget {
  const BiomarkerWhyCard({
    required this.reportId,
    required this.biomarker,
    required this.insightStatus,
    this.finding,
    this.explanation,
    this.insightLanguage,
    super.key,
  });

  final String reportId;
  final BiomarkerResponse biomarker;
  final ReportInsightStatus insightStatus;
  final AbnormalFindingResponse? finding;
  final BiomarkerExplanationResponse? explanation;
  final String? insightLanguage;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final about = explanation?.about.trim() ?? '';
    final meaning = explanation?.meaning.trim() ?? '';
    final message = biomarkerInsightMessage(
      explanation: explanation,
      finding: finding,
    );

    return AppCard(
      key: const ValueKey('biomarker-why-card'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              const AppIconTile(
                icon: Icons.auto_awesome,
                size: 32,
                iconSize: 16,
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Semantics(
                  header: true,
                  child: Text(l10n.whyThisMatters, style: AppTextStyles.title),
                ),
              ),
            ],
          ),
          const SizedBox(height: 14),
          if (insightStatus == ReportInsightStatus.loading)
            const Column(
              key: ValueKey('biomarker-why-loading'),
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                AppSkeleton.line(),
                SizedBox(height: 8),
                FractionallySizedBox(
                  widthFactor: 0.7,
                  child: AppSkeleton.line(),
                ),
              ],
            )
          else ...[
            if (about.isNotEmpty) ...[
              Text(l10n.aboutThisTest, style: AppTextStyles.subheading),
              const SizedBox(height: 4),
              BackendInsightText(about, insightLanguage),
              const SizedBox(height: 14),
            ],
            if (meaning.isNotEmpty) ...[
              Text(l10n.whatYourResultMayMean, style: AppTextStyles.subheading),
              const SizedBox(height: 4),
            ],
            BackendInsightText(
              message ?? l10n.noAdditionalBiomarkerInfo,
              message == null ? null : insightLanguage,
              key: const ValueKey('biomarker-why-message'),
              style: message == null
                  ? AppTextStyles.bodyLong.copyWith(
                      color: AppColors.textSecondary,
                    )
                  : null,
            ),
          ],
          const SizedBox(height: 16),
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: AskAboutBiomarkerButton(
              key: const ValueKey('ask-about-this-button'),
              reportId: reportId,
              biomarker: biomarker,
              insightStatus: insightStatus,
              label: l10n.askAboutThis,
            ),
          ),
        ],
      ),
    );
  }
}
