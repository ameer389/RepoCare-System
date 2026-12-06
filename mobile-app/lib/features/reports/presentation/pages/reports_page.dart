import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_gradients.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_choice_chip.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/get_medical_reports_response.dart';
import '../controllers/reports_controller.dart';
import '../providers/reports_providers.dart';
import '../report_formatting.dart';
import '../report_presentation.dart';

/// The Reports tab: upload action, optional panel filter and the user's
/// reports grouped by month.
class ReportsPage extends ConsumerWidget {
  const ReportsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final reportsState = ref.watch(reportsControllerProvider);

    return RouteLifecycleListener(
      onInitialVisible: reportsState.hasValue
          ? () => unawaited(
              ref.read(reportsControllerProvider.notifier).refresh(),
            )
          : null,
      onVisibleAgain: () =>
          unawaited(ref.read(reportsControllerProvider.notifier).refresh()),
      onResumed: () =>
          unawaited(ref.read(reportsControllerProvider.notifier).refresh()),
      child: Scaffold(
        extendBody: true,
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            Positioned.fill(
              // The list pads itself past the floating navigation and the
              // bottom safe area (see _listPadding).
              child: SafeArea(
                bottom: false,
                child: reportsState.hasValue
                    ? _ReportsContent(state: reportsState.requireValue)
                    : reportsState.hasError
                    ? _ReportsStateView(
                        child: AppErrorState(
                          title: AppLocalizations.of(
                            context,
                          ).unableToLoadReports,
                          message: AppLocalizations.of(context).tryAgain,
                          icon: Icons.cloud_off_rounded,
                          retryKey: const ValueKey('reports-retry-button'),
                          onRetry: () => ref
                              .read(reportsControllerProvider.notifier)
                              .retry(),
                        ),
                      )
                    : const _ReportsStateView(child: _ReportsSkeleton()),
              ),
            ),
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
    );
  }
}

EdgeInsets _listPadding(BuildContext context) {
  return EdgeInsets.fromLTRB(
    AppSpacing.screenPadding,
    AppSpacing.md,
    AppSpacing.screenPadding,
    DashboardBottomNavigation.scrollClearance(context),
  );
}

/// Header, upload action and a loading or error body.
class _ReportsStateView extends StatelessWidget {
  const _ReportsStateView({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return ListView(
      key: const ValueKey('reports-list'),
      padding: _listPadding(context),
      children: [
        const _ReportsHeader(),
        const SizedBox(height: AppSpacing.lg),
        const _UploadReportCard(),
        const SizedBox(height: AppSpacing.lg),
        child,
      ],
    );
  }
}

class _ReportsContent extends ConsumerStatefulWidget {
  const _ReportsContent({required this.state});

  final ReportsState state;

  @override
  ConsumerState<_ReportsContent> createState() => _ReportsContentState();
}

class _ReportsContentState extends ConsumerState<_ReportsContent> {
  /// Selected panel filter; null shows every report.
  String? _panel;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final reports = widget.state.reports;
    final panels = reportListPanels(reports);
    final showFilter = panels.length >= 2;
    // A filter whose panel left the list (after a refresh) shows everything.
    final panel = showFilter && panels.contains(_panel) ? _panel : null;
    final groups = groupReportsByMonth([
      for (final report in reports)
        if (reportMatchesPanel(report, panel)) report,
    ]);

    return RefreshIndicator(
      onRefresh: () => ref.read(reportsControllerProvider.notifier).refetch(),
      child: ListView(
        key: const ValueKey('reports-list'),
        physics: const AlwaysScrollableScrollPhysics(),
        padding: _listPadding(context),
        children: [
          const _ReportsHeader(),
          const SizedBox(height: AppSpacing.lg),
          if (widget.state.isEmpty) ...[
            AppEmptyState(
              key: const ValueKey('reports-empty-state'),
              title: l10n.noReportsYet,
              message: l10n.uploadMedicalReportToSeeHere,
              icon: Icons.description_outlined,
            ),
            const _UploadReportCard(),
          ] else ...[
            const _UploadReportCard(),
            if (showFilter) ...[
              const SizedBox(height: AppSpacing.md),
              _PanelFilterRow(
                panels: panels,
                selected: panel,
                onSelected: (value) => setState(() => _panel = value),
              ),
            ],
            for (final group in groups) ...[
              const SizedBox(height: AppSpacing.lg),
              _MonthHeading(month: group.month),
              const SizedBox(height: 10),
              for (var i = 0; i < group.reports.length; i++) ...[
                if (i > 0) const SizedBox(height: 10),
                _ReportRow(report: group.reports[i]),
              ],
            ],
          ],
        ],
      ),
    );
  }
}

/// Large "Reports" title and its subtitle; no back button (it is a tab).
class _ReportsHeader extends StatelessWidget {
  const _ReportsHeader();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AppPageHeader(
      key: const ValueKey('reports-header'),
      showBack: false,
      largeTitle: l10n.reports,
      subtitle: l10n.reportsSubtitle,
    );
  }
}

/// The screen's brand moment: a full-width gradient upload card.
class _UploadReportCard extends StatelessWidget {
  const _UploadReportCard();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final radius = BorderRadius.circular(AppRadius.lg);

    // One button node that reads its title and subtitle (InkWell taps it).
    return Semantics(
      container: true,
      button: true,
      child: DecoratedBox(
        decoration: BoxDecoration(
          gradient: AppGradients.brandButton,
          borderRadius: radius,
          boxShadow: AppShadows.logo,
        ),
        child: Material(
          type: MaterialType.transparency,
          child: InkWell(
            key: const ValueKey('reports-upload-button'),
            onTap: () => context.push(AppRoutes.reportsUpload),
            borderRadius: radius,
            child: Padding(
              padding: const EdgeInsets.all(AppSpacing.cardPadding),
              child: Row(
                children: [
                  const AppIconTile(
                    icon: Icons.upload_rounded,
                    color: AppColors.onDark,
                    tint: AppColors.onDarkGlass,
                    size: 44,
                  ),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text(
                          l10n.dashboardUploadTitle,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: AppTextStyles.title.copyWith(
                            color: AppColors.onDark,
                          ),
                        ),
                        Text(
                          l10n.dashboardUploadSubtitle,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: AppTextStyles.caption.copyWith(
                            color: AppColors.onDarkBody,
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(width: AppSpacing.sm),
                  // Mirrors in RTL through matchTextDirection.
                  const Icon(
                    Icons.arrow_forward_rounded,
                    size: 20,
                    color: AppColors.onDarkBody,
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// "All" plus one chip per panel in the list, scrolling horizontally.
class _PanelFilterRow extends StatelessWidget {
  const _PanelFilterRow({
    required this.panels,
    required this.selected,
    required this.onSelected,
  });

  final List<String> panels;
  final String? selected;
  final ValueChanged<String?> onSelected;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    // A handful of panels at most: one non-lazy row.
    return SingleChildScrollView(
      key: const ValueKey('reports-panel-filter'),
      scrollDirection: Axis.horizontal,
      child: Row(
        children: [
          AppChoiceChip(
            key: const ValueKey('reports-filter-all'),
            label: l10n.reportsFilterAll,
            selected: selected == null,
            dense: true,
            onSelected: () => onSelected(null),
          ),
          for (final panel in panels) ...[
            const SizedBox(width: AppSpacing.sm),
            AppChoiceChip(
              key: ValueKey('reports-filter-$panel'),
              label: reportPanelLabel(panel, l10n),
              selected: selected == panel,
              dense: true,
              leading: Icon(
                reportPanelIdentity(panel).icon,
                size: 16,
                color: reportPanelIdentity(panel).color,
              ),
              onSelected: () => onSelected(panel),
            ),
          ],
        ],
      ),
    );
  }
}

class _MonthHeading extends StatelessWidget {
  const _MonthHeading({required this.month});

  /// Null for reports without a usable date.
  final DateTime? month;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final month = this.month;
    final keySuffix = month == null
        ? 'none'
        : '${month.year}-${month.month.toString().padLeft(2, '0')}';

    return Semantics(
      header: true,
      child: Text(
        month == null
            ? l10n.reportsNoDate
            : bidiIsolate(formatReportMonth(month, l10n.localeName)),
        key: ValueKey('reports-month-$keySuffix'),
        style: AppTextStyles.subheading.copyWith(
          color: AppColors.textSecondary,
        ),
      ),
    );
  }
}

/// One report: panel tile · name, date, panels · status chip and chevron.
class _ReportRow extends StatelessWidget {
  const _ReportRow({required this.report});

  final MedicalReportSummary report;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final identity = reportPanelIdentity(report.reportType);
    final date = reportListDate(report);
    final panelLabels = reportListPanelLabels(report, l10n);
    final status = report.status.trim().toUpperCase();

    return AppCard(
      key: ValueKey('report-card-${report.reportId}'),
      padding: const EdgeInsetsDirectional.fromSTEB(14, 14, 10, 14),
      onTap: () => context.push(AppRoutes.reportDetails(report.reportId)),
      child: Row(
        children: [
          AppIconTile(
            key: ValueKey('report-panel-icon-${report.reportId}'),
            icon: identity.icon,
            color: identity.color,
            tint: identity.tint,
            size: 44,
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              mainAxisSize: MainAxisSize.min,
              children: [
                BidiNameText(
                  reportDisplayName(report, l10n),
                  key: ValueKey('report-name-${report.reportId}'),
                  maxLines: 2,
                  style: AppTextStyles.itemTitle,
                ),
                if (date != null)
                  Text(
                    bidiIsolate(formatReportDay(date, l10n.localeName)),
                    key: ValueKey('report-date-${report.reportId}'),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: AppTextStyles.caption,
                  ),
                if (panelLabels != null)
                  BidiText(
                    [
                      for (var i = 0; i < panelLabels.length; i++) ...[
                        if (i > 0) const BidiSegment(' · '),
                        BidiSegment.isolated(panelLabels[i]),
                      ],
                    ],
                    key: ValueKey('report-panels-${report.reportId}'),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: AppTextStyles.caption.copyWith(
                      color: AppColors.textTertiary,
                    ),
                  ),
              ],
            ),
          ),
          // Completed is the normal state: only the other statuses get a
          // chip, so processing and failed reports stand out.
          if (status.isNotEmpty && status != 'COMPLETED') ...[
            const SizedBox(width: AppSpacing.sm),
            AppStatusChip(
              key: ValueKey('report-status-$status'),
              tone: reportStatusTone(status),
              label: reportStatusLabel(status, l10n),
              icon: status == 'FAILED' ? Icons.error_outline_rounded : null,
              busy: status == 'PROCESSING',
              dense: true,
            ),
          ],
          const SizedBox(width: 4),
          // Points to the end edge; mirrors in RTL via matchTextDirection.
          const Icon(
            Icons.chevron_right_rounded,
            size: 22,
            color: AppColors.textTertiary,
          ),
        ],
      ),
    );
  }
}

/// Placeholder rows while the list loads: icon tile and two lines each.
class _ReportsSkeleton extends StatelessWidget {
  const _ReportsSkeleton();

  @override
  Widget build(BuildContext context) {
    return Column(
      key: const ValueKey('reports-loading-skeleton'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const Align(
          alignment: AlignmentDirectional.centerStart,
          child: AppSkeleton.line(width: 96, height: 14),
        ),
        for (var i = 0; i < 4; i++) ...[
          const SizedBox(height: 10),
          const AppCard(
            padding: EdgeInsets.all(14),
            child: Row(
              children: [
                AppSkeleton.box(width: 44, height: 44, radius: 14),
                SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      AppSkeleton.line(width: 170, height: 14),
                      SizedBox(height: 8),
                      AppSkeleton.line(width: 96, height: 10),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ],
      ],
    );
  }
}
