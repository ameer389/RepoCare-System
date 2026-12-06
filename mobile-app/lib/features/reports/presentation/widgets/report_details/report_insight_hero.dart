import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_button.dart';
import '../../../../../core/widgets/app_hero_card.dart';
import '../../../../../core/widgets/app_skeleton.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../../data/models/report_insight_response.dart';
import '../../controllers/report_details_controller.dart';
import '../../report_presentation.dart';
import '../backend_insight_text.dart';

/// The screen's navy moment: RepoCare's backend summary of the report, its
/// source, and "Ask about this report".
class ReportInsightHero extends StatelessWidget {
  const ReportInsightHero({
    required this.reportId,
    required this.status,
    this.insight,
    super.key,
  });

  final String reportId;
  final ReportInsightStatus status;
  final ReportInsightResponse? insight;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final insight = this.insight;
    final available =
        status == ReportInsightStatus.available && insight != null;
    final attribution = available ? insight.sourceAttribution.trim() : '';

    return AppHeroCard(
      key: const ValueKey('report-insight-hero'),
      radius: AppRadius.xl,
      padding: const EdgeInsets.all(18),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Container(
                width: 34,
                height: 34,
                decoration: BoxDecoration(
                  color: AppColors.onDarkGlass,
                  shape: BoxShape.circle,
                  border: Border.all(color: AppColors.onDarkGlassBorder),
                ),
                child: const Icon(Icons.auto_awesome, size: 18),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Semantics(
                  header: true,
                  child: Text(
                    l10n.insights,
                    style: AppTextStyles.cardTitle.copyWith(
                      color: AppColors.onDark,
                    ),
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 12),
          if (status == ReportInsightStatus.loading)
            const _InsightSkeleton()
          else if (available)
            _InsightBody(insight: insight)
          else
            Text(
              l10n.insightsUnavailableYet,
              key: const ValueKey('report-insight-unavailable'),
              style: AppTextStyles.body.copyWith(
                color: AppColors.onDarkSecondary,
              ),
            ),
          const SizedBox(height: 12),
          LayoutBuilder(
            builder: (context, constraints) => Row(
              children: [
                Expanded(
                  child: attribution.isEmpty
                      ? const SizedBox.shrink()
                      : BackendInsightText(
                          attribution,
                          insight!.language,
                          key: const ValueKey('insight-source-attribution'),
                          style: AppTextStyles.micro.copyWith(
                            color: AppColors.onDarkMuted,
                          ),
                        ),
                ),
                const SizedBox(width: 12),
                ConstrainedBox(
                  constraints: BoxConstraints(
                    maxWidth: constraints.maxWidth * 0.66,
                  ),
                  child: AppButton(
                    key: const ValueKey('ask-repocare-ai-button'),
                    label: l10n.reportAskAboutReport,
                    variant: AppButtonVariant.onDark,
                    dense: true,
                    expand: false,
                    onPressed: () => context.push(
                      AppRoutes.aiChat,
                      extra: reportChatIntent(l10n, reportId),
                    ),
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _InsightBody extends StatelessWidget {
  const _InsightBody({required this.insight});

  final ReportInsightResponse insight;

  @override
  Widget build(BuildContext context) {
    final followUp = insight.recommendedFollowUp?.trim();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        BackendInsightText(
          insight.summary,
          insight.language,
          key: const ValueKey('report-insight-summary'),
          style: AppTextStyles.body.copyWith(
            color: AppColors.onDarkBody,
            height: 1.75,
          ),
        ),
        if (followUp != null && followUp.isNotEmpty) ...[
          const SizedBox(height: 8),
          BackendInsightText(
            followUp,
            insight.language,
            key: const ValueKey('report-insight-follow-up'),
            style: AppTextStyles.caption.copyWith(
              color: AppColors.onDarkMuted,
              height: 1.6,
            ),
          ),
        ],
      ],
    );
  }
}

class _InsightSkeleton extends StatelessWidget {
  const _InsightSkeleton();

  @override
  Widget build(BuildContext context) {
    return const Column(
      key: ValueKey('report-insight-loading'),
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        AppSkeleton.line(color: AppColors.onDarkSkeleton),
        SizedBox(height: 10),
        AppSkeleton.line(color: AppColors.onDarkSkeleton),
        SizedBox(height: 10),
        FractionallySizedBox(
          widthFactor: 0.6,
          child: AppSkeleton.line(color: AppColors.onDarkSkeleton),
        ),
      ],
    );
  }
}
