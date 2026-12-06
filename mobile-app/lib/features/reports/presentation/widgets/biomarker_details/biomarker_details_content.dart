import 'package:flutter/material.dart';

import '../../../../../core/theme/app_spacing.dart';
import '../../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../../data/models/biomarker_response.dart';
import '../../../data/models/report_insight_response.dart';
import '../../controllers/report_details_controller.dart';
import 'biomarker_details_header.dart';
import 'biomarker_value_card.dart';
import 'biomarker_why_card.dart';

/// One biomarker: header, value card and "why this matters".
class BiomarkerDetailsContent extends StatelessWidget {
  const BiomarkerDetailsContent({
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
    return ListView(
      key: const ValueKey('biomarker-details-list'),
      padding: EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        AppSpacing.md,
        AppSpacing.screenPadding,
        DashboardBottomNavigation.scrollClearance(context),
      ),
      children: [
        BiomarkerDetailsHeader(
          title: biomarker.displayName,
          reportId: reportId,
        ),
        const SizedBox(height: AppSpacing.sectionGap),
        BiomarkerValueCard(biomarker: biomarker),
        const SizedBox(height: AppSpacing.sectionGap),
        BiomarkerWhyCard(
          reportId: reportId,
          biomarker: biomarker,
          insightStatus: insightStatus,
          finding: finding,
          explanation: explanation,
          insightLanguage: insightLanguage,
        ),
      ],
    );
  }
}
