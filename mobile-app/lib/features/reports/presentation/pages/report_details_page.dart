import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../ai_chat/presentation/controllers/chat_controller.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/biomarker_response.dart';
import '../../data/models/get_medical_report_response.dart';
import '../../data/models/report_insight_response.dart';
import '../controllers/report_details_controller.dart';
import '../providers/reports_providers.dart';

const _normalFlagColor = Color(0xFF16C784);
const _lowFlagColor = Color(0xFFF5A623);
const _highFlagColor = Color(0xFFE53935);

class ReportDetailsPage extends ConsumerWidget {
  const ReportDetailsPage({required this.reportId, super.key});

  final String reportId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final details = ref.watch(reportDetailsControllerProvider(reportId));

    return RouteLifecycleListener(
      onInitialVisible: details.hasValue
          ? () => _refreshReportDetails(ref, reportId)
          : null,
      onVisibleAgain: () => _refreshReportDetails(ref, reportId),
      onResumed: () => _refreshReportDetails(ref, reportId),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                child: details.hasValue
                    ? _ReportDetailsContent(state: details.requireValue)
                    : details.hasError
                    ? _ReportDetailsError(
                        onRetry: () => ref
                            .read(
                              reportDetailsControllerProvider(
                                reportId,
                              ).notifier,
                            )
                            .retry(),
                      )
                    : const _ReportDetailsLoading(),
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.lg,
              end: AppSpacing.lg,
              bottom: MediaQuery.paddingOf(context).bottom + AppSpacing.md,
              child: const DashboardBottomNavigation(
                activeTab: DashboardBottomNavTab.reports,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class BiomarkerDetailsPage extends ConsumerWidget {
  const BiomarkerDetailsPage({
    required this.reportId,
    required this.biomarkerCode,
    super.key,
  });

  final String reportId;
  final String biomarkerCode;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final details = ref.watch(reportDetailsControllerProvider(reportId));

    return RouteLifecycleListener(
      onInitialVisible: details.hasValue
          ? () => _refreshReportDetails(ref, reportId)
          : null,
      onVisibleAgain: () => _refreshReportDetails(ref, reportId),
      onResumed: () => _refreshReportDetails(ref, reportId),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              child: SafeArea(
                child: details.hasValue
                    ? _ResolvedBiomarkerDetails(
                        state: details.requireValue,
                        biomarkerCode: biomarkerCode,
                      )
                    : details.hasError
                    ? _BiomarkerDetailsMessage(
                        reportId: reportId,
                        title: null,
                        message: null,
                        isLoading: false,
                      )
                    : _BiomarkerDetailsMessage(
                        reportId: reportId,
                        title: null,
                        message: null,
                        isLoading: true,
                      ),
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.lg,
              end: AppSpacing.lg,
              bottom: MediaQuery.paddingOf(context).bottom + AppSpacing.md,
              child: const DashboardBottomNavigation(
                activeTab: DashboardBottomNavTab.reports,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

void _refreshReportDetails(WidgetRef ref, String reportId) {
  unawaited(
    ref.read(reportDetailsControllerProvider(reportId).notifier).refresh(),
  );
}

class _ResolvedBiomarkerDetails extends StatelessWidget {
  const _ResolvedBiomarkerDetails({
    required this.state,
    required this.biomarkerCode,
  });

  final ReportDetailsState state;
  final String biomarkerCode;

  @override
  Widget build(BuildContext context) {
    final biomarker = _findDisplayableBiomarker(
      state.report.biomarkers,
      biomarkerCode,
    );

    if (biomarker == null) {
      return _BiomarkerDetailsMessage(
        reportId: state.report.reportId,
        title: AppLocalizations.of(context).biomarkerDetails,
        message: AppLocalizations.of(context).biomarkerNotFound,
        isLoading: false,
      );
    }

    final finding = _matchingFinding(state.insight, biomarker.code);
    final explanation = _matchingExplanation(state.insight, biomarker.code);

    return _BiomarkerDetailsContent(
      report: state.report,
      biomarker: biomarker,
      finding: finding,
      explanation: explanation,
      insightLanguage: state.insight?.language,
      insightStatus: state.insightStatus,
    );
  }
}

class _BiomarkerDetailsMessage extends StatelessWidget {
  const _BiomarkerDetailsMessage({
    required this.reportId,
    required this.title,
    required this.message,
    required this.isLoading,
  });

  final String reportId;
  final String? title;
  final String? message;
  final bool isLoading;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.md,
        AppSpacing.md,
        AppSpacing.md,
        152,
      ),
      children: [
        _BiomarkerDetailsHeader(
          title: title ?? l10n.biomarkerDetails,
          reportId: reportId,
        ),
        const SizedBox(height: 160),
        Center(
          child: isLoading
              ? const CircularProgressIndicator()
              : Text(
                  message ?? l10n.unableToLoadReport,
                  textAlign: TextAlign.center,
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    color: AppColors.textPrimary,
                    fontWeight: FontWeight.w900,
                  ),
                ),
        ),
      ],
    );
  }
}

class _BiomarkerDetailsContent extends StatelessWidget {
  const _BiomarkerDetailsContent({
    required this.report,
    required this.biomarker,
    required this.insightStatus,
    this.finding,
    this.explanation,
    this.insightLanguage,
  });

  final GetMedicalReportResponse report;
  final BiomarkerResponse biomarker;
  final ReportInsightStatus insightStatus;
  final AbnormalFindingResponse? finding;
  final BiomarkerExplanationResponse? explanation;
  final String? insightLanguage;

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.md,
        AppSpacing.md,
        AppSpacing.md,
        152,
      ),
      children: [
        _BiomarkerDetailsHeader(
          title: biomarker.displayName,
          reportId: report.reportId,
        ),
        const SizedBox(height: AppSpacing.lg),
        _BiomarkerDetailsValueCard(biomarker: biomarker),
        const SizedBox(height: AppSpacing.md),
        _WhyThisMattersCard(
          reportId: report.reportId,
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

class _BiomarkerDetailsHeader extends StatelessWidget {
  const _BiomarkerDetailsHeader({required this.title, required this.reportId});

  final String title;
  final String reportId;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      height: 58,
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          colors: [AppColors.sky, AppColors.blue],
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
        ),
        borderRadius: BorderRadius.circular(28),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        children: [
          _HeaderIconButton(
            tooltip: l10n.backTooltip,
            icon: const BackButtonIcon(),
            onTap: () => context.canPop()
                ? context.pop()
                : context.go(AppRoutes.reportDetails(reportId)),
          ),
          const SizedBox(width: AppSpacing.xs),
          Expanded(
            child: Text(
              title,
              key: const ValueKey('biomarker-details-title'),
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w900,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _BiomarkerDetailsValueCard extends StatelessWidget {
  const _BiomarkerDetailsValueCard({required this.biomarker});

  final BiomarkerResponse biomarker;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final valueText = _valueText(biomarker, l10n);
    final unit = biomarker.unit?.trim();
    final flagColor = _flagColor(biomarker.flag);

    return AppCard(
      padding: const EdgeInsets.all(AppSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            _panelTypeLabel(biomarker.panelType, l10n),
            key: const ValueKey('biomarker-details-panel'),
            style: Theme.of(context).textTheme.labelLarge?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w900,
            ),
          ),
          const SizedBox(height: AppSpacing.md),
          Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              Expanded(
                child: Wrap(
                  crossAxisAlignment: WrapCrossAlignment.end,
                  spacing: AppSpacing.xs,
                  children: [
                    Text(
                      valueText,
                      key: const ValueKey('biomarker-details-value'),
                      style: Theme.of(context).textTheme.displaySmall?.copyWith(
                        color: flagColor,
                        fontWeight: FontWeight.w900,
                        height: 0.95,
                      ),
                    ),
                    if (unit != null && unit.isNotEmpty)
                      Text(
                        unit,
                        key: const ValueKey('biomarker-details-unit'),
                        style: Theme.of(context).textTheme.titleSmall?.copyWith(
                          color: AppColors.textSecondary,
                          fontWeight: FontWeight.w900,
                        ),
                      ),
                  ],
                ),
              ),
              if (biomarker.flag != null)
                _BiomarkerDetailsStatusPill(flag: biomarker.flag!),
            ],
          ),
          if (_shouldShowRangeIndicator(biomarker)) ...[
            const SizedBox(height: AppSpacing.xl),
            _LargeBiomarkerRangeIndicator(biomarker: biomarker),
          ],
          const SizedBox(height: AppSpacing.md),
          Row(
            children: [
              Expanded(
                child: _BiomarkerInfoTile(
                  title: l10n.reference,
                  value: _referenceTextWithUnit(biomarker, l10n),
                ),
              ),
              const SizedBox(width: AppSpacing.sm),
              Expanded(
                child: _BiomarkerInfoTile(
                  title: l10n.lastTest,
                  value: l10n.notAvailable,
                  valueKey: const ValueKey('biomarker-last-test-value'),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _BiomarkerDetailsStatusPill extends StatelessWidget {
  const _BiomarkerDetailsStatusPill({required this.flag});

  final String flag;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final color = _flagColor(flag);
    final label = _flagLabel(flag, l10n);

    return Container(
      key: const ValueKey('biomarker-details-flag'),
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 7),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.14),
        borderRadius: BorderRadius.circular(18),
      ),
      child: Text(
        label,
        style: Theme.of(context).textTheme.labelLarge?.copyWith(
          color: color,
          fontWeight: FontWeight.w900,
        ),
      ),
    );
  }
}

class _LargeBiomarkerRangeIndicator extends StatelessWidget {
  const _LargeBiomarkerRangeIndicator({required this.biomarker});

  final BiomarkerResponse biomarker;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const width = 288.0;
    const paintHeight = 30.0;
    const markerSize = 18.0;
    const bubbleWidth = 92.0;
    final position = _markerFraction(
      value: biomarker.value!,
      referenceMin: biomarker.referenceMin!,
      referenceMax: biomarker.referenceMax!,
    );
    final markerColor = _flagColor(biomarker.flag);
    final painter = BiomarkerRangeIndicatorPainter(
      normalizedPosition: position,
      markerColor: markerColor,
      markerSize: markerSize,
      barHeight: 11,
    );
    final markerX = painter.markerCenterX(const Size(width, paintHeight));
    final bubbleLeft = (markerX - (bubbleWidth / 2))
        .clamp(0.0, width - bubbleWidth)
        .toDouble();
    final min = biomarker.referenceMin;
    final max = biomarker.referenceMax;

    return Directionality(
      textDirection: TextDirection.ltr,
      child: Center(
        child: SizedBox(
          key: const ValueKey('biomarker-detail-range-indicator'),
          width: width,
          child: Column(
            children: [
              SizedBox(
                height: 64,
                child: Stack(
                  clipBehavior: Clip.none,
                  children: [
                    Positioned(
                      left: 0,
                      right: 0,
                      top: 34,
                      height: paintHeight,
                      child: CustomPaint(
                        key: const ValueKey(
                          'biomarker-detail-range-custom-paint',
                        ),
                        painter: painter,
                        child: const SizedBox.expand(),
                      ),
                    ),
                    Positioned(
                      left: bubbleLeft,
                      top: 0,
                      width: bubbleWidth,
                      child: Container(
                        key: const ValueKey('biomarker-current-value-bubble'),
                        padding: const EdgeInsets.symmetric(
                          horizontal: 8,
                          vertical: 6,
                        ),
                        decoration: BoxDecoration(
                          color: markerColor,
                          borderRadius: BorderRadius.circular(14),
                        ),
                        child: Text(
                          _valueTextWithUnit(biomarker, l10n),
                          textAlign: TextAlign.center,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: Theme.of(context).textTheme.labelSmall
                              ?.copyWith(
                                color: Colors.white,
                                fontWeight: FontWeight.w900,
                              ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  _RangeLabel(label: l10n.low, color: _lowFlagColor),
                  _RangeLabel(label: l10n.normal, color: _normalFlagColor),
                  _RangeLabel(label: l10n.high, color: _highFlagColor),
                ],
              ),
              const SizedBox(height: 2),
              SizedBox(
                height: 18,
                child: Stack(
                  children: [
                    if (min != null)
                      Positioned(
                        left: (width * 0.2) - 24,
                        width: 48,
                        child: _BoundaryLabel(value: _formatNumber(min)),
                      ),
                    if (max != null)
                      Positioned(
                        left: (width * 0.8) - 24,
                        width: 48,
                        child: _BoundaryLabel(value: _formatNumber(max)),
                      ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _RangeLabel extends StatelessWidget {
  const _RangeLabel({required this.label, required this.color});

  final String label;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Text(
      label,
      style: Theme.of(context).textTheme.labelSmall?.copyWith(
        color: color,
        fontWeight: FontWeight.w900,
      ),
    );
  }
}

class _BoundaryLabel extends StatelessWidget {
  const _BoundaryLabel({required this.value});

  final String value;

  @override
  Widget build(BuildContext context) {
    return Text(
      value,
      textAlign: TextAlign.center,
      style: Theme.of(context).textTheme.labelSmall?.copyWith(
        color: AppColors.textSecondary,
        fontWeight: FontWeight.w800,
      ),
    );
  }
}

class _BiomarkerInfoTile extends StatelessWidget {
  const _BiomarkerInfoTile({
    required this.title,
    required this.value,
    this.valueKey,
  });

  final String title;
  final String value;
  final Key? valueKey;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(AppSpacing.sm),
      decoration: BoxDecoration(
        color: AppColors.background,
        borderRadius: BorderRadius.circular(AppRadius.sm),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            title.toUpperCase(),
            style: Theme.of(context).textTheme.labelSmall?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w900,
            ),
          ),
          const SizedBox(height: 2),
          Text(
            value,
            key: valueKey,
            maxLines: 2,
            overflow: TextOverflow.ellipsis,
            style: Theme.of(context).textTheme.titleSmall?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w900,
            ),
          ),
        ],
      ),
    );
  }
}

class _WhyThisMattersCard extends StatefulWidget {
  const _WhyThisMattersCard({
    required this.reportId,
    required this.biomarker,
    required this.insightStatus,
    this.finding,
    this.explanation,
    this.insightLanguage,
  });

  final String reportId;
  final BiomarkerResponse biomarker;
  final ReportInsightStatus insightStatus;
  final AbnormalFindingResponse? finding;
  final BiomarkerExplanationResponse? explanation;
  final String? insightLanguage;

  @override
  State<_WhyThisMattersCard> createState() => _WhyThisMattersCardState();
}

class _WhyThisMattersCardState extends State<_WhyThisMattersCard> {
  bool _opening = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final about = widget.explanation?.about.trim();
    final meaning = widget.explanation?.meaning.trim();
    final message = meaning != null && meaning.isNotEmpty
        ? meaning
        : widget.finding?.message.trim();

    return Container(
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.blue.withValues(alpha: 0.10),
        borderRadius: BorderRadius.circular(AppRadius.md),
        border: Border.all(color: AppColors.blue.withValues(alpha: 0.10)),
        boxShadow: AppShadows.card,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(
                Icons.auto_awesome_rounded,
                color: AppColors.blue,
                size: 18,
              ),
              const SizedBox(width: AppSpacing.sm),
              Expanded(
                child: Text(
                  l10n.whyThisMatters,
                  style: Theme.of(context).textTheme.titleSmall?.copyWith(
                    color: AppColors.blue,
                    fontWeight: FontWeight.w900,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: AppSpacing.sm),
          if (widget.insightStatus == ReportInsightStatus.loading)
            const LinearProgressIndicator(minHeight: 3)
          else ...[
            if (about != null && about.isNotEmpty) ...[
              Text(
                l10n.aboutThisTest,
                style: Theme.of(context).textTheme.labelLarge,
              ),
              _BackendInsightText(about, widget.insightLanguage),
              const SizedBox(height: AppSpacing.sm),
            ],
            if (meaning != null && meaning.isNotEmpty)
              Text(
                l10n.whatYourResultMayMean,
                style: Theme.of(context).textTheme.labelLarge,
              ),
            _BackendInsightText(
              message != null && message.isNotEmpty
                  ? message
                  : l10n.noAdditionalBiomarkerInfo,
              widget.insightLanguage,
              key: const ValueKey('biomarker-why-message'),
            ),
          ],
          const SizedBox(height: AppSpacing.md),
          FilledButton.icon(
            key: const ValueKey('ask-about-this-button'),
            onPressed: _opening
                ? null
                : () async {
                    setState(() => _opening = true);
                    final insightText = message != null && message.isNotEmpty
                        ? message
                        : null;
                    final name = widget.biomarker.displayName.isNotEmpty
                        ? widget.biomarker.displayName
                        : widget.biomarker.code;
                    final detailed = insightText == null
                        ? null
                        : l10n.chatInsightQuestion(name, insightText);
                    final usableInsight =
                        detailed != null && detailed.length <= 4000;
                    final intent = ChatLaunchIntent(
                      question: usableInsight
                          ? detailed
                          : l10n.chatBiomarkerQuestion(name),
                      contextType: usableInsight
                          ? 'REPORT_INSIGHT'
                          : 'MEDICAL_REPORT',
                      contextId: widget.reportId,
                      reportId: widget.reportId,
                      biomarkerCode: widget.biomarker.code,
                      biomarkerName: name,
                      insightText: usableInsight ? insightText : null,
                    );
                    try {
                      await context.push(AppRoutes.aiChat, extra: intent);
                    } finally {
                      if (mounted) setState(() => _opening = false);
                    }
                  },
            style: FilledButton.styleFrom(
              backgroundColor: AppColors.blue,
              foregroundColor: Colors.white,
              padding: const EdgeInsets.symmetric(horizontal: AppSpacing.md),
              minimumSize: const Size(0, 42),
              shape: RoundedRectangleBorder(
                borderRadius: BorderRadius.circular(AppRadius.sm),
              ),
            ),
            icon: const Icon(Icons.chat_bubble_outline_rounded, size: 18),
            label: Text(
              l10n.askAboutThis,
              style: const TextStyle(fontWeight: FontWeight.w900),
            ),
          ),
        ],
      ),
    );
  }
}

class _ReportDetailsContent extends ConsumerWidget {
  const _ReportDetailsContent({required this.state});

  final ReportDetailsState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final reportId = state.report.reportId;
    final insight = state.insight;
    final findingsByCode = {
      if (insight != null)
        for (final finding in insight.abnormalFindings)
          if (!insight.biomarkerExplanations.any(
            (explanation) =>
                explanation.code == finding.biomarkerCode &&
                explanation.meaning == finding.message,
          ))
            finding.biomarkerCode: finding,
    };

    return RefreshIndicator(
      onRefresh: () => ref
          .read(reportDetailsControllerProvider(reportId).notifier)
          .refresh(),
      child: ListView(
        padding: const EdgeInsets.fromLTRB(
          AppSpacing.md,
          AppSpacing.md,
          AppSpacing.md,
          152,
        ),
        children: [
          const _DetailsHeader(),
          const SizedBox(height: AppSpacing.lg),
          _ReportInfoCard(report: state.report),
          const SizedBox(height: AppSpacing.md),
          _DetectedPanelsCard(report: state.report),
          const SizedBox(height: AppSpacing.md),
          _InsightSection(
            reportId: state.report.reportId,
            status: state.insightStatus,
            insight: state.insight,
          ),
          const SizedBox(height: AppSpacing.md),
          _StatusBody(state: state, findingsByCode: findingsByCode),
          const SizedBox(height: AppSpacing.md),
          _ReportActionsCard(state: state),
        ],
      ),
    );
  }
}

class _ReportDetailsLoading extends StatelessWidget {
  const _ReportDetailsLoading();

  @override
  Widget build(BuildContext context) {
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.md,
        AppSpacing.md,
        AppSpacing.md,
        152,
      ),
      children: const [
        _DetailsHeader(),
        SizedBox(height: 200),
        Center(child: CircularProgressIndicator()),
      ],
    );
  }
}

class _ReportDetailsError extends StatelessWidget {
  const _ReportDetailsError({required this.onRetry});

  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return ListView(
      padding: const EdgeInsets.fromLTRB(
        AppSpacing.md,
        AppSpacing.md,
        AppSpacing.md,
        152,
      ),
      children: [
        const _DetailsHeader(),
        const SizedBox(height: 140),
        Center(
          child: Column(
            children: [
              const Icon(
                Icons.cloud_off_rounded,
                color: AppColors.textSecondary,
                size: 48,
              ),
              const SizedBox(height: AppSpacing.md),
              Text(
                l10n.unableToLoadReport,
                style: Theme.of(context).textTheme.titleMedium?.copyWith(
                  color: AppColors.textPrimary,
                  fontWeight: FontWeight.w900,
                ),
              ),
              const SizedBox(height: AppSpacing.md),
              FilledButton.icon(
                onPressed: onRetry,
                icon: const Icon(Icons.refresh_rounded),
                label: Text(l10n.tryAgain),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _DetailsHeader extends StatelessWidget {
  const _DetailsHeader();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      height: 58,
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          colors: [AppColors.sky, AppColors.blue],
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
        ),
        borderRadius: BorderRadius.circular(28),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        children: [
          _HeaderIconButton(
            tooltip: l10n.backTooltip,
            icon: const BackButtonIcon(),
            onTap: () => context.canPop()
                ? context.pop()
                : context.go(AppRoutes.reports),
          ),
          const SizedBox(width: AppSpacing.xs),
          Expanded(
            child: Text(
              l10n.reportResults,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w900,
              ),
            ),
          ),
          _HeaderIconButton(
            tooltip: l10n.comingSoon,
            icon: const Icon(Icons.ios_share_rounded),
            onTap: () => _comingSoon(context),
          ),
        ],
      ),
    );
  }
}

class _HeaderIconButton extends StatelessWidget {
  const _HeaderIconButton({
    required this.tooltip,
    required this.icon,
    required this.onTap,
  });

  final String tooltip;
  final Widget icon;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 48,
      height: 48,
      decoration: BoxDecoration(
        color: Colors.white.withValues(alpha: 0.14),
        shape: BoxShape.circle,
      ),
      child: IconButton(
        tooltip: tooltip,
        onPressed: onTap,
        icon: icon,
        color: Colors.white,
      ),
    );
  }
}

class _ReportInfoCard extends StatelessWidget {
  const _ReportInfoCard({required this.report});

  final GetMedicalReportResponse report;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return AppCard(
      padding: const EdgeInsets.all(AppSpacing.md),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 48,
                height: 48,
                decoration: BoxDecoration(
                  color: const Color(0xFFEAF4FF),
                  borderRadius: BorderRadius.circular(AppRadius.sm),
                ),
                child: const Icon(
                  Icons.description_outlined,
                  color: AppColors.blue,
                ),
              ),
              const SizedBox(width: AppSpacing.md),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      report.reportName.trim().isEmpty
                          ? _panelTypeLabel(report.reportType, l10n)
                          : report.reportName.trim(),
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: Theme.of(context).textTheme.titleMedium?.copyWith(
                        color: AppColors.textPrimary,
                        fontWeight: FontWeight.w900,
                      ),
                    ),
                    const SizedBox(height: AppSpacing.xs),
                    Text(
                      _formatDate(report.reportDate, l10n.localeName),
                      style: Theme.of(context).textTheme.bodySmall?.copyWith(
                        color: AppColors.textSecondary,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: AppSpacing.sm),
          Align(
            alignment: AlignmentDirectional.centerEnd,
            child: _StatusBadge(status: report.status),
          ),
        ],
      ),
    );
  }
}

class _DetectedPanelsCard extends StatelessWidget {
  const _DetectedPanelsCard({required this.report});

  final GetMedicalReportResponse report;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final detected = report.detectedReportTypes
        .where((type) => type.trim().isNotEmpty)
        .map((type) => _panelTypeLabel(type, l10n))
        .toList(growable: false);
    final panels = detected.isEmpty
        ? _panelTypeLabel(report.reportType, l10n)
        : detected.join(' • ');
    final counts = _flagCounts(report.biomarkers);

    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.detectedPanels,
            style: Theme.of(context).textTheme.labelLarge?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w900,
            ),
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(
            panels,
            style: Theme.of(context).textTheme.titleSmall?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w900,
            ),
          ),
          if (report.status.toUpperCase() == 'COMPLETED') ...[
            const SizedBox(height: AppSpacing.md),
            Row(
              children: [
                Expanded(
                  child: _FlagCountTile(
                    count: counts.normal,
                    label: l10n.normal,
                    color: const Color(0xFF16C784),
                  ),
                ),
                const SizedBox(width: AppSpacing.sm),
                Expanded(
                  child: _FlagCountTile(
                    count: counts.high,
                    label: l10n.high,
                    color: const Color(0xFFE53935),
                  ),
                ),
                const SizedBox(width: AppSpacing.sm),
                Expanded(
                  child: _FlagCountTile(
                    count: counts.low,
                    label: l10n.low,
                    color: const Color(0xFFF5A623),
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

class _ReportActionsCard extends ConsumerWidget {
  const _ReportActionsCard({required this.state});

  final ReportDetailsState state;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final reportId = state.report.reportId;

    return AppCard(
      padding: const EdgeInsets.all(AppSpacing.md),
      child: Row(
        children: [
          Expanded(
            child: OutlinedButton.icon(
              key: const ValueKey('view-original-report-button'),
              onPressed: () => context.push(AppRoutes.reportFile(reportId)),
              icon: const Icon(Icons.visibility_outlined),
              label: Text(
                l10n.viewOriginalReport,
                overflow: TextOverflow.ellipsis,
              ),
            ),
          ),
          const SizedBox(width: AppSpacing.sm),
          IconButton(
            key: const ValueKey('delete-report-button'),
            tooltip: l10n.deleteReport,
            onPressed: state.isDeleting
                ? null
                : () => _deleteReport(context, ref, reportId),
            color: AppColors.error,
            icon: state.isDeleting
                ? const SizedBox.square(
                    dimension: 20,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                : const Icon(Icons.delete_outline_rounded),
          ),
        ],
      ),
    );
  }
}

class _FlagCountTile extends StatelessWidget {
  const _FlagCountTile({
    required this.count,
    required this.label,
    required this.color,
  });

  final int count;
  final String label;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(vertical: AppSpacing.sm),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.12),
        borderRadius: BorderRadius.circular(AppRadius.sm),
      ),
      child: Column(
        children: [
          Text(
            count.toString(),
            style: Theme.of(context).textTheme.titleMedium?.copyWith(
              color: color,
              fontWeight: FontWeight.w900,
            ),
          ),
          Text(
            label.toUpperCase(),
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: Theme.of(context).textTheme.labelSmall?.copyWith(
              color: color,
              fontWeight: FontWeight.w900,
            ),
          ),
        ],
      ),
    );
  }
}

class _StatusBody extends ConsumerWidget {
  const _StatusBody({required this.state, required this.findingsByCode});

  final ReportDetailsState state;
  final Map<String, AbnormalFindingResponse> findingsByCode;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final report = state.report;
    final status = report.status.toUpperCase();

    return switch (status) {
      'PROCESSING' => _StateMessageCard(
        icon: Icons.hourglass_top_rounded,
        title: l10n.processingYourReport,
        message: l10n.yourReportIsStillBeingProcessed,
        color: AppColors.blue,
      ),
      'FAILED' => _StateMessageCard(
        icon: Icons.error_outline_rounded,
        title: l10n.reportProcessingFailed,
        message: l10n.reportProcessingFailed,
        color: AppColors.error,
        action: FilledButton.icon(
          key: const ValueKey('retry-report-button'),
          onPressed: state.isRetrying
              ? null
              : () => _retryReport(context, ref, report.reportId),
          icon: state.isRetrying
              ? const SizedBox.square(
                  dimension: 18,
                  child: CircularProgressIndicator(strokeWidth: 2),
                )
              : const Icon(Icons.refresh_rounded),
          label: Text(state.isRetrying ? l10n.retrying : l10n.retryProcessing),
        ),
      ),
      'UNSUPPORTED' => _StateMessageCard(
        icon: Icons.info_outline_rounded,
        title: l10n.unsupported,
        message: l10n.unsupportedReportDescription,
        color: const Color(0xFFB46A00),
      ),
      _ => _BiomarkerResults(
        reportId: report.reportId,
        biomarkers: report.biomarkers,
        findingsByCode: findingsByCode,
        insight: state.insight,
      ),
    };
  }
}

class _StateMessageCard extends StatelessWidget {
  const _StateMessageCard({
    required this.icon,
    required this.title,
    required this.message,
    required this.color,
    this.action,
  });

  final IconData icon;
  final String title;
  final String message;
  final Color color;
  final Widget? action;

  @override
  Widget build(BuildContext context) {
    return AppCard(
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(icon, color: color),
          const SizedBox(width: AppSpacing.sm),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: Theme.of(context).textTheme.titleSmall?.copyWith(
                    color: AppColors.textPrimary,
                    fontWeight: FontWeight.w900,
                  ),
                ),
                const SizedBox(height: AppSpacing.xs),
                Text(
                  message,
                  style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                    color: AppColors.textSecondary,
                    fontWeight: FontWeight.w600,
                  ),
                ),
                if (action != null) ...[
                  const SizedBox(height: AppSpacing.md),
                  Align(
                    alignment: AlignmentDirectional.centerStart,
                    child: action,
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _BiomarkerResults extends StatelessWidget {
  const _BiomarkerResults({
    required this.reportId,
    required this.biomarkers,
    required this.findingsByCode,
    required this.insight,
  });

  final String reportId;
  final List<BiomarkerResponse> biomarkers;
  final Map<String, AbnormalFindingResponse> findingsByCode;
  final ReportInsightResponse? insight;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final groups = _groupBiomarkersByPanel(biomarkers);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          l10n.biomarkerResults,
          style: Theme.of(context).textTheme.titleSmall?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w900,
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        for (final entry in groups.entries) ...[
          Padding(
            padding: const EdgeInsets.only(
              top: AppSpacing.sm,
              bottom: AppSpacing.xs,
            ),
            child: Text(
              _panelTypeLabel(entry.key, l10n),
              style: Theme.of(context).textTheme.labelLarge?.copyWith(
                color: AppColors.textSecondary,
                fontWeight: FontWeight.w900,
              ),
            ),
          ),
          for (final biomarker in entry.value) ...[
            _BiomarkerCard(
              reportId: reportId,
              biomarker: biomarker,
              finding: findingsByCode[biomarker.code],
              explanation: _matchingExplanation(insight, biomarker.code),
              insightLanguage: insight?.language,
            ),
            const SizedBox(height: AppSpacing.sm),
          ],
        ],
      ],
    );
  }
}

class _BiomarkerCard extends StatelessWidget {
  const _BiomarkerCard({
    required this.reportId,
    required this.biomarker,
    this.finding,
    this.explanation,
    this.insightLanguage,
  });

  final String reportId;
  final BiomarkerResponse biomarker;
  final AbnormalFindingResponse? finding;
  final BiomarkerExplanationResponse? explanation;
  final String? insightLanguage;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final flagColor = _flagColor(biomarker.flag);
    final valueText = _valueText(biomarker, l10n);
    final unit = biomarker.unit;
    final cardRadius = BorderRadius.circular(AppRadius.md);

    return Material(
      key: ValueKey('biomarker-card-${biomarker.code}'),
      color: AppColors.surface,
      surfaceTintColor: Colors.transparent,
      elevation: 2,
      shadowColor: Colors.black.withValues(alpha: 0.10),
      shape: RoundedRectangleBorder(borderRadius: cardRadius),
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        borderRadius: cardRadius,
        onTap: () => context.push(
          AppRoutes.reportBiomarkerDetails(reportId, biomarker.code),
        ),
        child: Padding(
          padding: const EdgeInsets.all(AppSpacing.md),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    key: ValueKey('biomarker-status-stripe-${biomarker.code}'),
                    width: 4,
                    height: 48,
                    decoration: BoxDecoration(
                      color: flagColor,
                      borderRadius: BorderRadius.circular(4),
                    ),
                  ),
                  const SizedBox(width: AppSpacing.sm),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Row(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Expanded(
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    biomarker.displayName,
                                    maxLines: 2,
                                    overflow: TextOverflow.ellipsis,
                                    style: Theme.of(context)
                                        .textTheme
                                        .titleSmall
                                        ?.copyWith(
                                          color: AppColors.textPrimary,
                                          fontWeight: FontWeight.w900,
                                        ),
                                  ),
                                  const SizedBox(height: 2),
                                  Text(
                                    '${l10n.referenceRange}: ${_referenceText(biomarker, l10n)}',
                                    maxLines: 2,
                                    overflow: TextOverflow.ellipsis,
                                    style: Theme.of(context)
                                        .textTheme
                                        .labelSmall
                                        ?.copyWith(
                                          color: AppColors.textSecondary,
                                          fontWeight: FontWeight.w700,
                                        ),
                                  ),
                                ],
                              ),
                            ),
                            const SizedBox(width: AppSpacing.sm),
                            Column(
                              crossAxisAlignment: CrossAxisAlignment.end,
                              children: [
                                Text(
                                  valueText,
                                  key: ValueKey(
                                    'biomarker-value-${biomarker.code}',
                                  ),
                                  style: Theme.of(context).textTheme.titleMedium
                                      ?.copyWith(
                                        color: AppColors.textPrimary,
                                        fontWeight: FontWeight.w900,
                                        height: 1,
                                      ),
                                ),
                                if (unit != null && unit.trim().isNotEmpty)
                                  Text(
                                    unit,
                                    style: Theme.of(context)
                                        .textTheme
                                        .labelSmall
                                        ?.copyWith(
                                          color: AppColors.textSecondary,
                                          fontWeight: FontWeight.w800,
                                        ),
                                  ),
                                const SizedBox(height: AppSpacing.xs),
                                if (biomarker.flag != null)
                                  _FlagBadge(flag: biomarker.flag!),
                              ],
                            ),
                          ],
                        ),
                        if (_shouldShowRangeIndicator(biomarker)) ...[
                          const SizedBox(height: AppSpacing.sm),
                          BiomarkerRangeIndicator(
                            value: biomarker.value!,
                            referenceMin: biomarker.referenceMin!,
                            referenceMax: biomarker.referenceMax!,
                            flag: biomarker.flag,
                          ),
                        ],
                        if (finding != null &&
                            finding!.message.trim().isNotEmpty) ...[
                          const SizedBox(height: AppSpacing.sm),
                          Text(
                            finding!.message,
                            style: Theme.of(context).textTheme.bodySmall
                                ?.copyWith(
                                  color: AppColors.textSecondary,
                                  fontWeight: FontWeight.w600,
                                ),
                          ),
                        ],
                      ],
                    ),
                  ),
                ],
              ),
              if (explanation != null) ...[
                const SizedBox(height: AppSpacing.sm),
                _ExplanationCard(
                  explanation: explanation!,
                  language: insightLanguage,
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

class BiomarkerRangeIndicator extends StatelessWidget {
  const BiomarkerRangeIndicator({
    required this.value,
    required this.referenceMin,
    required this.referenceMax,
    this.flag,
    super.key,
  });

  final double value;
  final double referenceMin;
  final double referenceMax;
  final String? flag;

  @override
  Widget build(BuildContext context) {
    final position = _markerFraction(
      value: value,
      referenceMin: referenceMin,
      referenceMax: referenceMax,
    );

    return SizedBox(
      key: const ValueKey('biomarker-range-indicator'),
      width: BiomarkerRangeIndicatorPainter.indicatorWidth,
      height: BiomarkerRangeIndicatorPainter.indicatorHeight,
      child: CustomPaint(
        key: const ValueKey('biomarker-range-custom-paint'),
        painter: BiomarkerRangeIndicatorPainter(
          normalizedPosition: position,
          markerColor: _flagColor(flag),
        ),
        child: const SizedBox.expand(),
      ),
    );
  }
}

class BiomarkerRangeIndicatorPainter extends CustomPainter {
  const BiomarkerRangeIndicatorPainter({
    required this.normalizedPosition,
    required this.markerColor,
    this.markerSize = markerDiameter,
    this.barHeight = _barHeight,
  });

  static const indicatorWidth = 108.0;
  static const indicatorHeight = 22.0;
  static const markerDiameter = 16.0;

  static const _barHeight = 6.0;
  static const _markerStrokeWidth = 3.0;
  static const _lowColor = _lowFlagColor;
  static const _normalColor = _normalFlagColor;
  static const _highColor = _highFlagColor;

  final double normalizedPosition;
  final Color markerColor;
  final double markerSize;
  final double barHeight;

  double markerCenterX(Size size) {
    final clampedPosition = normalizedPosition.clamp(0.0, 1.0);
    final radius = markerSize / 2;
    final usableWidth = (size.width - markerSize).clamp(0.0, size.width);
    return radius + (usableWidth * clampedPosition);
  }

  @override
  void paint(Canvas canvas, Size size) {
    if (size.width <= 0 || size.height <= 0) {
      return;
    }

    final centerY = size.height / 2;
    final barTop = centerY - (barHeight / 2);
    final barRect = Rect.fromLTWH(0, barTop, size.width, barHeight);
    final barRadius = Radius.circular(barHeight / 2);
    final roundedTrack = RRect.fromRectAndRadius(barRect, barRadius);

    canvas.save();
    canvas.clipRRect(roundedTrack);
    canvas.drawRect(
      Rect.fromLTWH(0, barTop, size.width * 0.2, barHeight),
      Paint()..color = _lowColor,
    );
    canvas.drawRect(
      Rect.fromLTWH(size.width * 0.2, barTop, size.width * 0.6, barHeight),
      Paint()..color = _normalColor,
    );
    canvas.drawRect(
      Rect.fromLTWH(size.width * 0.8, barTop, size.width * 0.2, barHeight),
      Paint()..color = _highColor,
    );
    canvas.restore();

    final markerCenter = Offset(markerCenterX(size), centerY);
    final markerRadius = markerSize / 2;
    canvas.drawCircle(
      markerCenter,
      markerRadius,
      Paint()..color = Colors.white,
    );
    canvas.drawCircle(
      markerCenter,
      markerRadius - (_markerStrokeWidth / 2),
      Paint()
        ..color = markerColor
        ..style = PaintingStyle.stroke
        ..strokeWidth = _markerStrokeWidth,
    );
  }

  @override
  bool shouldRepaint(BiomarkerRangeIndicatorPainter oldDelegate) {
    return normalizedPosition != oldDelegate.normalizedPosition ||
        markerColor != oldDelegate.markerColor ||
        markerSize != oldDelegate.markerSize ||
        barHeight != oldDelegate.barHeight;
  }
}

class _FlagBadge extends StatelessWidget {
  const _FlagBadge({required this.flag});

  final String flag;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final color = _flagColor(flag);

    return Container(
      key: ValueKey('biomarker-flag-${flag.toUpperCase()}'),
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.12),
        borderRadius: BorderRadius.circular(16),
      ),
      child: Text(
        _flagLabel(flag, l10n).toUpperCase(),
        style: Theme.of(context).textTheme.labelSmall?.copyWith(
          color: color,
          fontWeight: FontWeight.w900,
        ),
      ),
    );
  }
}

class _InsightSection extends StatelessWidget {
  const _InsightSection({
    required this.reportId,
    required this.status,
    this.insight,
  });

  final String reportId;
  final ReportInsightStatus status;
  final ReportInsightResponse? insight;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final insight = this.insight;

    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 28,
                height: 28,
                decoration: BoxDecoration(
                  color: AppColors.blue.withValues(alpha: 0.12),
                  borderRadius: BorderRadius.circular(AppRadius.sm),
                ),
                child: const Icon(
                  Icons.auto_awesome_rounded,
                  color: AppColors.blue,
                  size: 18,
                ),
              ),
              const SizedBox(width: AppSpacing.sm),
              Expanded(
                child: Text(
                  l10n.insights,
                  style: Theme.of(context).textTheme.titleSmall?.copyWith(
                    color: AppColors.textPrimary,
                    fontWeight: FontWeight.w900,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: AppSpacing.sm),
          if (status == ReportInsightStatus.loading)
            const LinearProgressIndicator(minHeight: 3)
          else if (status == ReportInsightStatus.available && insight != null)
            _InsightContent(insight: insight)
          else
            Text(
              l10n.insightsUnavailableYet,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: AppColors.textSecondary,
                fontWeight: FontWeight.w600,
              ),
            ),
          const SizedBox(height: AppSpacing.md),
          _AskRepoCareAiButton(reportId: reportId),
        ],
      ),
    );
  }
}

class _InsightContent extends StatelessWidget {
  const _InsightContent({required this.insight});

  final ReportInsightResponse insight;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _BackendInsightText(insight.summary, insight.language),
        if (insight.sourceAttribution.trim().isNotEmpty) ...[
          const SizedBox(height: AppSpacing.md),
          _BackendInsightText(
            insight.sourceAttribution,
            insight.language,
            key: const ValueKey('insight-source-attribution'),
            style: Theme.of(
              context,
            ).textTheme.bodySmall?.copyWith(color: AppColors.textSecondary),
          ),
        ],
        if (insight.recommendedFollowUp != null &&
            insight.recommendedFollowUp!.trim().isNotEmpty) ...[
          const SizedBox(height: AppSpacing.md),
          Text(
            l10n.recommendedFollowUp,
            style: Theme.of(context).textTheme.labelLarge?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w900,
            ),
          ),
          const SizedBox(height: AppSpacing.xs),
          _BackendInsightText(insight.recommendedFollowUp!, insight.language),
        ],
      ],
    );
  }
}

class _ExplanationCard extends StatelessWidget {
  const _ExplanationCard({required this.explanation, required this.language});

  final BiomarkerExplanationResponse explanation;
  final String? language;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      key: ValueKey('insight-explanation-${explanation.code}'),
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.background,
        borderRadius: BorderRadius.circular(AppRadius.md),
        border: Border.all(color: AppColors.blue.withValues(alpha: 0.18)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.aboutThisTest,
            style: Theme.of(context).textTheme.labelLarge?.copyWith(
              color: AppColors.blue,
              fontWeight: FontWeight.w700,
            ),
          ),
          _BackendInsightText(explanation.about, language),
          const SizedBox(height: AppSpacing.sm),
          Text(
            l10n.whatYourResultMayMean,
            style: Theme.of(context).textTheme.labelLarge?.copyWith(
              color: AppColors.blue,
              fontWeight: FontWeight.w700,
            ),
          ),
          _BackendInsightText(explanation.meaning, language),
        ],
      ),
    );
  }
}

class _BackendInsightText extends StatelessWidget {
  const _BackendInsightText(this.text, this.language, {super.key, this.style});
  final String text;
  final String? language;
  final TextStyle? style;

  @override
  Widget build(BuildContext context) => Text(
    text,
    textDirection: language == null
        ? null
        : language == 'ar'
        ? TextDirection.rtl
        : TextDirection.ltr,
    textAlign: TextAlign.start,
    style:
        style ??
        Theme.of(context).textTheme.bodyMedium?.copyWith(
          color: AppColors.textPrimary,
          height: 1.4,
        ),
  );
}

class _AskRepoCareAiButton extends StatelessWidget {
  const _AskRepoCareAiButton({required this.reportId});
  final String reportId;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return SizedBox(
      height: 42,
      child: FilledButton.icon(
        key: const ValueKey('ask-repocare-ai-button'),
        onPressed: () => context.push(
          AppRoutes.aiChat,
          extra: ChatLaunchIntent(
            question: l10n.chatReportQuestion,
            contextType: 'MEDICAL_REPORT',
            contextId: reportId,
            reportId: reportId,
            biomarkerCode: '',
            biomarkerName: '',
          ),
        ),
        style: FilledButton.styleFrom(
          backgroundColor: AppColors.blue,
          foregroundColor: Colors.white,
          padding: const EdgeInsets.symmetric(horizontal: AppSpacing.md),
          minimumSize: const Size(0, 42),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(AppRadius.sm),
          ),
        ),
        icon: const Icon(Icons.chat_bubble_outline_rounded, size: 18),
        label: Text(
          l10n.askRepoCareAi,
          style: const TextStyle(fontWeight: FontWeight.w900, fontSize: 13),
        ),
      ),
    );
  }
}

class _StatusBadge extends StatelessWidget {
  const _StatusBadge({required this.status});

  final String status;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final normalized = status.toUpperCase();
    final color = switch (normalized) {
      'COMPLETED' => const Color(0xFF16C784),
      'PROCESSING' => AppColors.blue,
      'FAILED' => AppColors.error,
      'UNSUPPORTED' => const Color(0xFFB46A00),
      _ => AppColors.textSecondary,
    };

    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.12),
        borderRadius: BorderRadius.circular(16),
      ),
      child: Text(
        _statusLabel(normalized, l10n),
        style: Theme.of(context).textTheme.labelMedium?.copyWith(
          color: color,
          fontWeight: FontWeight.w900,
        ),
      ),
    );
  }
}

({int normal, int high, int low}) _flagCounts(List<BiomarkerResponse> items) {
  var normal = 0;
  var high = 0;
  var low = 0;

  for (final item in items) {
    switch (item.flag?.toUpperCase()) {
      case 'NORMAL':
        normal += 1;
      case 'HIGH':
        high += 1;
      case 'LOW':
        low += 1;
    }
  }

  return (normal: normal, high: high, low: low);
}

BiomarkerResponse? _findDisplayableBiomarker(
  List<BiomarkerResponse> biomarkers,
  String biomarkerCode,
) {
  for (final biomarker in biomarkers) {
    if (biomarker.code == biomarkerCode && _shouldDisplayBiomarker(biomarker)) {
      return biomarker;
    }
  }

  return null;
}

AbnormalFindingResponse? _matchingFinding(
  ReportInsightResponse? insight,
  String biomarkerCode,
) {
  if (insight == null) {
    return null;
  }

  for (final finding in insight.abnormalFindings) {
    if (finding.biomarkerCode == biomarkerCode) {
      return finding;
    }
  }

  return null;
}

BiomarkerExplanationResponse? _matchingExplanation(
  ReportInsightResponse? insight,
  String biomarkerCode,
) {
  if (insight == null) return null;
  for (final explanation in insight.biomarkerExplanations) {
    if (explanation.code == biomarkerCode) return explanation;
  }
  return null;
}

Map<String, List<BiomarkerResponse>> _groupBiomarkersByPanel(
  List<BiomarkerResponse> biomarkers,
) {
  final grouped = <String, List<BiomarkerResponse>>{};

  for (final biomarker in biomarkers) {
    if (!_shouldDisplayBiomarker(biomarker)) {
      continue;
    }

    grouped.putIfAbsent(biomarker.panelType, () => []).add(biomarker);
  }

  for (final group in grouped.values) {
    group.sort((a, b) {
      final aCategory = _hasUsableReferenceInfo(a) ? 0 : 1;
      final bCategory = _hasUsableReferenceInfo(b) ? 0 : 1;
      final categoryComparison = aCategory.compareTo(bCategory);

      if (categoryComparison != 0) {
        return categoryComparison;
      }

      return a.order.compareTo(b.order);
    });
  }

  return grouped;
}

bool _shouldDisplayBiomarker(BiomarkerResponse biomarker) {
  return biomarker.value != null;
}

bool _hasUsableReferenceInfo(BiomarkerResponse biomarker) {
  final min = biomarker.referenceMin;
  final max = biomarker.referenceMax;

  return switch (biomarker.referenceRule.toUpperCase()) {
    'RANGE' when min != null && max != null && max > min => true,
    'LT' || 'LTE' when max != null => true,
    'GT' || 'GTE' when min != null => true,
    _ => false,
  };
}

bool _shouldShowRangeIndicator(BiomarkerResponse biomarker) {
  final min = biomarker.referenceMin;
  final max = biomarker.referenceMax;
  final comparator = biomarker.valueComparator?.toUpperCase();

  return biomarker.referenceRule.toUpperCase() == 'RANGE' &&
      biomarker.value != null &&
      min != null &&
      max != null &&
      max > min &&
      (comparator == null || comparator == 'EQ');
}

double _markerFraction({
  required double value,
  required double referenceMin,
  required double referenceMax,
}) {
  final span = referenceMax - referenceMin;
  final visualPadding = span / 3;
  final visualMin = referenceMin - visualPadding;
  final visualMax = referenceMax + visualPadding;

  // Presentation-only positioning; biomarker flags remain backend-owned.
  return ((value - visualMin) / (visualMax - visualMin)).clamp(0.0, 1.0);
}

String _valueText(BiomarkerResponse biomarker, AppLocalizations l10n) {
  final value = biomarker.value;
  if (value == null) {
    return l10n.notAvailable;
  }

  final formatted = _formatNumber(value);
  return switch (biomarker.valueComparator?.toUpperCase()) {
    'LT' => '<$formatted',
    'LTE' => '≤$formatted',
    'GT' => '> $formatted',
    'GTE' => '≥$formatted',
    _ => formatted,
  };
}

String _valueTextWithUnit(BiomarkerResponse biomarker, AppLocalizations l10n) {
  final value = _valueText(biomarker, l10n);
  final unit = biomarker.unit?.trim();

  if (unit == null || unit.isEmpty || value == l10n.notAvailable) {
    return value;
  }

  return '$value $unit';
}

String _referenceText(BiomarkerResponse biomarker, AppLocalizations l10n) {
  final min = biomarker.referenceMin;
  final max = biomarker.referenceMax;

  return switch (biomarker.referenceRule.toUpperCase()) {
    'RANGE' when min != null && max != null =>
      '${_formatNumber(min)} - ${_formatNumber(max)}',
    'LT' when max != null => '< ${_formatNumber(max)}',
    'LTE' when max != null => '≤ ${_formatNumber(max)}',
    'GT' when min != null => '> ${_formatNumber(min)}',
    'GTE' when min != null => '≥ ${_formatNumber(min)}',
    _ => l10n.referenceNotAvailable,
  };
}

String _referenceTextWithUnit(
  BiomarkerResponse biomarker,
  AppLocalizations l10n,
) {
  final reference = _referenceText(biomarker, l10n);
  final unit = biomarker.unit?.trim();

  if (unit == null || unit.isEmpty || reference == l10n.referenceNotAvailable) {
    return reference;
  }

  return '$reference $unit';
}

String _formatNumber(double value) {
  if (value == value.roundToDouble()) {
    return value.toStringAsFixed(0);
  }

  return value
      .toStringAsFixed(2)
      .replaceFirst(RegExp(r'0+$'), '')
      .replaceFirst(RegExp(r'\.$'), '');
}

String _panelTypeLabel(String reportType, AppLocalizations l10n) {
  return switch (reportType.trim().toUpperCase()) {
    'CBC' => l10n.completeBloodCount,
    'LFT' => l10n.liverFunction,
    'KFT' => l10n.kidneyFunction,
    'LIPID_PROFILE' => l10n.lipidProfile,
    'BLOOD_GLUCOSE' => l10n.bloodGlucose,
    'MIXED' => l10n.mixedReport,
    _ => reportType,
  };
}

String _flagLabel(String flag, AppLocalizations l10n) {
  return switch (flag.toUpperCase()) {
    'NORMAL' => l10n.normal,
    'HIGH' => l10n.high,
    'LOW' => l10n.low,
    _ => flag,
  };
}

Color _flagColor(String? flag) {
  return switch (flag?.toUpperCase()) {
    'NORMAL' => _normalFlagColor,
    'HIGH' => _highFlagColor,
    'LOW' => _lowFlagColor,
    _ => AppColors.textSecondary,
  };
}

String _statusLabel(String status, AppLocalizations l10n) {
  return switch (status) {
    'COMPLETED' => l10n.completed,
    'PROCESSING' => l10n.processing,
    'FAILED' => l10n.failed,
    'UNSUPPORTED' => l10n.unsupported,
    _ => status,
  };
}

String _formatDate(String value, String localeName) {
  final parsed = DateTime.tryParse(value);
  if (parsed == null) {
    return value;
  }

  return intl.DateFormat.yMMMd(localeName).format(parsed);
}

void _comingSoon(BuildContext context) {
  ScaffoldMessenger.of(context).showSnackBar(
    SnackBar(content: Text(AppLocalizations.of(context).comingSoon)),
  );
}

Future<void> _retryReport(
  BuildContext context,
  WidgetRef ref,
  String reportId,
) async {
  final result = await ref
      .read(reportDetailsControllerProvider(reportId).notifier)
      .retryProcessing();
  if (!context.mounted) {
    return;
  }

  if (result == ReportActionResult.failure) {
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(AppLocalizations.of(context).unableToRetryReport)),
    );
  }
}

Future<void> _deleteReport(
  BuildContext context,
  WidgetRef ref,
  String reportId,
) async {
  final confirmed = await _confirmDeleteReport(context);
  if (!confirmed || !context.mounted) {
    return;
  }

  final messenger = ScaffoldMessenger.of(context);
  final l10n = AppLocalizations.of(context);
  final result = await ref
      .read(reportDetailsControllerProvider(reportId).notifier)
      .deleteReport();
  if (!context.mounted) {
    return;
  }

  if (result == ReportActionResult.success) {
    ref.invalidate(reportDetailsControllerProvider(reportId));
    context.go(AppRoutes.reports);
    messenger.showSnackBar(
      SnackBar(content: Text(l10n.reportDeletedSuccessfully)),
    );
  } else {
    messenger.showSnackBar(SnackBar(content: Text(l10n.unableToDeleteReport)));
  }
}

Future<bool> _confirmDeleteReport(BuildContext context) async {
  final l10n = AppLocalizations.of(context);
  final confirmed = await showDialog<bool>(
    context: context,
    builder: (context) => AlertDialog(
      title: Text(l10n.deleteReportQuestion),
      content: Text(l10n.deleteReportConfirmation),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(context).pop(false),
          child: Text(l10n.cancel),
        ),
        TextButton(
          key: const ValueKey('confirm-delete-report-button'),
          onPressed: () => Navigator.of(context).pop(true),
          style: TextButton.styleFrom(foregroundColor: AppColors.error),
          child: Text(l10n.delete),
        ),
      ],
    ),
  );

  return confirmed ?? false;
}
