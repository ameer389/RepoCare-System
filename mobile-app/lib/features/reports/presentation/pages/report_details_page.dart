import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../controllers/report_details_controller.dart';
import '../providers/reports_providers.dart';
import '../report_presentation.dart';
import '../widgets/biomarker_details/biomarker_details_content.dart';
import '../widgets/biomarker_details/biomarker_details_message.dart';
import '../widgets/report_details/report_details_content.dart';
import '../widgets/report_details/report_details_header.dart';
import '../widgets/report_details/report_details_skeleton.dart';

/// Results of one report.
class ReportDetailsPage extends ConsumerWidget {
  const ReportDetailsPage({required this.reportId, super.key});

  final String reportId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final details = ref.watch(reportDetailsControllerProvider(reportId));

    return _ReportsScaffold(
      reportId: reportId,
      hasValue: details.hasValue,
      child: details.hasValue
          ? ReportDetailsContent(state: details.requireValue)
          : details.hasError
          ? _ReportDetailsStateView(
              child: AppErrorState(
                title: AppLocalizations.of(context).unableToLoadReport,
                icon: Icons.cloud_off_rounded,
                retryKey: const ValueKey('retry-report-button'),
                onRetry: () => ref
                    .read(reportDetailsControllerProvider(reportId).notifier)
                    .retry(),
              ),
            )
          : const _ReportDetailsStateView(child: ReportDetailsSkeleton()),
    );
  }
}

/// One biomarker of a report.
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

    return _ReportsScaffold(
      reportId: reportId,
      hasValue: details.hasValue,
      child: details.hasValue
          ? _ResolvedBiomarkerDetails(
              state: details.requireValue,
              biomarkerCode: biomarkerCode,
            )
          : BiomarkerDetailsMessage(
              reportId: reportId,
              isLoading: !details.hasError,
            ),
    );
  }
}

/// Shared page frame: refresh on visibility / resume, safe area and the
/// floating bottom navigation (Reports tab).
class _ReportsScaffold extends StatelessWidget {
  const _ReportsScaffold({
    required this.reportId,
    required this.hasValue,
    required this.child,
  });

  final String reportId;
  final bool hasValue;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Consumer(
      builder: (context, ref, _) => RouteLifecycleListener(
        onInitialVisible: hasValue
            ? () => _refreshReportDetails(ref, reportId)
            : null,
        onVisibleAgain: () => _refreshReportDetails(ref, reportId),
        onResumed: () => _refreshReportDetails(ref, reportId),
        child: Scaffold(
          extendBody: true,
          backgroundColor: AppColors.background,
          body: Stack(
            children: [
              Positioned.fill(child: SafeArea(child: child)),
              PositionedDirectional(
                start: AppSpacing.navHorizontalInset,
                end: AppSpacing.navHorizontalInset,
                bottom:
                    MediaQuery.paddingOf(context).bottom +
                    AppSpacing.navBottomInset,
                child: const DashboardBottomNavigation(
                  activeTab: DashboardBottomNavTab.reports,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Header + a loading or error body for the report screen.
class _ReportDetailsStateView extends StatelessWidget {
  const _ReportDetailsStateView({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return ListView(
      key: const ValueKey('report-details-list'),
      padding: EdgeInsets.fromLTRB(
        AppSpacing.screenPadding,
        AppSpacing.md,
        AppSpacing.screenPadding,
        DashboardBottomNavigation.scrollClearance(context),
      ),
      children: [
        const ReportDetailsHeader(),
        const SizedBox(height: AppSpacing.sectionGap),
        child,
      ],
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
    final reportId = state.report.reportId;
    final biomarker = findDisplayableBiomarker(
      state.report.biomarkers,
      biomarkerCode,
    );

    if (biomarker == null) {
      return BiomarkerDetailsMessage(
        reportId: reportId,
        isLoading: false,
        notFound: true,
        message: AppLocalizations.of(context).biomarkerNotFound,
      );
    }

    return BiomarkerDetailsContent(
      reportId: reportId,
      biomarker: biomarker,
      insightStatus: state.insightStatus,
      finding: matchingFinding(state.insight, biomarker.code),
      explanation: matchingExplanation(state.insight, biomarker.code),
      insightLanguage: state.insight?.language,
    );
  }
}
