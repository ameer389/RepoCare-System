import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_choice_chip.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_segmented_tabs.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/glucose_data_exception.dart';
import '../../data/models/glucose_analytics_models.dart';
import '../../data/models/glucose_comparison_models.dart';
import '../../data/models/glucose_data_models.dart';
import '../controllers/glucose_comparison_controller.dart';
import '../providers/glucose_data_providers.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/device_detail_frame.dart';
import '../widgets/glucose_comparison_formatting.dart';
import '../widgets/glucose_meals_section.dart' show MealCard;
import '../widgets/meal_formatting.dart';

// Compare two equal periods (7, 14 or 30 local days) of ONE source: the
// newest period against the one before it, or two chosen start dates. A is
// the selected period, B the reference; changes are always A minus B. Shows
// what was observed in each period and never scores overall health.
class GlucoseComparisonPage extends ConsumerWidget {
  const GlucoseComparisonPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final selection = ref.watch(comparisonSelectionProvider);
    final today = ref.watch(nightscoutClockProvider)().toLocal();
    final zone = ref.watch(glucoseZoneProvider);
    final sources =
        ref.watch(glucoseSourcesProvider).asData?.value.sources ?? const [];
    final problem = selection.problem(today);
    final zoneId = zone.asData?.value;
    final request = zoneId == null ? null : selection.request(zoneId, today);
    final result = request == null
        ? null
        : ref.watch(glucoseComparisonProvider(request));

    final Widget body;
    if (problem != null) {
      // A date choice the comparison cannot use: explained, never sent.
      body = AppInfoNote(
        key: const ValueKey('glucose-compare-problem'),
        text: _problemText(problem, l10n),
        icon: Icons.event_busy_rounded,
        tone: AppInfoNoteTone.warning,
      );
    } else if (zone.hasError) {
      body = _Failure(onRetry: () => ref.invalidate(glucoseSourcesProvider));
    } else if (result == null || (result.isLoading && !result.hasValue)) {
      // Skeleton only for a first load: a recompute keeps the result shown.
      body = const MealCard(
        key: ValueKey('glucose-compare-loading'),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            AppSkeleton.line(width: 180, height: 14),
            SizedBox(height: AppSpacing.md),
            AppSkeleton.line(),
            SizedBox(height: AppSpacing.sm),
            AppSkeleton.line(width: 220),
            SizedBox(height: AppSpacing.md),
            AppSkeleton.box(width: double.infinity, height: 14, radius: 7),
          ],
        ),
      );
    } else if (result.hasError && !result.hasValue) {
      body = _Failure(
        error: result.error,
        onRetry: () => ref.invalidate(glucoseComparisonProvider(request!)),
      );
    } else {
      body = _Result(comparison: result.requireValue, sources: sources);
    }

    return DeviceDetailFrame(
      title: l10n.glucoseCompareTitle,
      listKey: const ValueKey('glucose-compare'),
      fallbackRoute: AppRoutes.devicesGlucoseInsights,
      children: [
        _Controls(selection: selection, today: today, sources: sources),
        const SizedBox(height: AppSpacing.md),
        body,
        const SizedBox(height: AppSpacing.md),
        Text(
          l10n.glucoseCompareDisclaimer,
          key: const ValueKey('glucose-compare-disclaimer'),
          textAlign: TextAlign.center,
          style: mealCaptionStyle(context),
        ),
      ],
    );
  }
}

String _problemText(ComparisonProblem problem, AppLocalizations l10n) =>
    switch (problem) {
      ComparisonProblem.missingDates => l10n.glucoseCompareProblemMissing,
      ComparisonProblem.aInFuture => l10n.glucoseCompareProblemAFuture,
      ComparisonProblem.bInFuture => l10n.glucoseCompareProblemBFuture,
      ComparisonProblem.overlap => l10n.glucoseCompareProblemOverlap,
    };

String _apiProvider(GlucoseDataProvider provider) => switch (provider) {
  GlucoseDataProvider.nightscout => 'NIGHTSCOUT',
  GlucoseDataProvider.carelinkCsv => 'CARELINK_CSV',
  GlucoseDataProvider.other => 'AUTO',
};

class _Controls extends ConsumerWidget {
  const _Controls({
    required this.selection,
    required this.today,
    required this.sources,
  });

  final ComparisonSelection selection;
  final DateTime today;
  final List<GlucoseSourceSummary> sources;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final f = ComparisonFormat(l10n);
    final controller = ref.read(comparisonSelectionProvider.notifier);
    final withData = sources
        .where(
          (s) =>
              s.readingsTo != null && s.provider != GlucoseDataProvider.other,
        )
        .toList();

    Future<void> pick(bool a) async {
      final last = DateTime(
        today.year,
        today.month,
        today.day,
      ).subtract(Duration(days: selection.days - 1));
      final first = DateTime(
        today.year,
        today.month,
        today.day,
      ).subtract(const Duration(days: comparisonMaxAgeDays));
      final current = (a ? selection.aStart : selection.bStart) ?? last;
      final picked = await showDatePicker(
        context: context,
        initialDate: current.isAfter(last)
            ? last
            : current.isBefore(first)
            ? first
            : current,
        firstDate: first,
        lastDate: last,
        helpText: a
            ? l10n.glucoseComparePeriodAStart
            : l10n.glucoseComparePeriodBStart,
      );
      if (picked != null) {
        a ? controller.setAStart(picked) : controller.setBStart(picked);
      }
    }

    Widget dateRow(bool a) {
      final start = a ? selection.aStart : selection.bStart;
      final end = a ? selection.aEnd : selection.bEnd;
      return Padding(
        padding: const EdgeInsets.only(top: AppSpacing.sm),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              a
                  ? l10n.glucoseComparePeriodAStart
                  : l10n.glucoseComparePeriodBStart,
              style: mealCaptionStyle(context),
            ),
            const SizedBox(height: AppSpacing.xs),
            AppButton(
              key: ValueKey('glucose-compare-${a ? 'a' : 'b'}-start'),
              label: start == null || end == null
                  ? l10n.glucoseComparePickDate
                  : f.range(start, end),
              icon: Icons.calendar_today_rounded,
              variant: AppButtonVariant.secondary,
              dense: true,
              onPressed: () => unawaited(pick(a)),
            ),
          ],
        ),
      );
    }

    return MealCard(
      key: const ValueKey('glucose-compare-controls'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.glucoseCompareLength, style: _label),
          const SizedBox(height: AppSpacing.sm),
          AppSegmentedTabs(
            labels: [
              for (final days in glucoseAnalyticsPresets)
                l10n.glucoseAnalyticsDays(days),
            ],
            segmentKeys: [
              for (final days in glucoseAnalyticsPresets)
                ValueKey('glucose-compare-days-$days'),
            ],
            selectedIndex: glucoseAnalyticsPresets.indexOf(selection.days),
            onChanged: (index) =>
                controller.selectDays(glucoseAnalyticsPresets[index], today),
          ),
          const SizedBox(height: AppSpacing.md),
          Text(l10n.glucoseComparePeriods, style: _label),
          const SizedBox(height: AppSpacing.sm),
          // Chips (as for the source below) size to their label and wrap,
          // so both options stay readable in full on narrow phones.
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.sm,
            children: [
              AppChoiceChip(
                key: const ValueKey('glucose-compare-mode-auto'),
                label: l10n.glucoseCompareModeAutomatic,
                selected: !selection.custom,
                dense: true,
                onSelected: () => controller.setCustom(false, today),
              ),
              AppChoiceChip(
                key: const ValueKey('glucose-compare-mode-custom'),
                label: l10n.glucoseCompareModeCustom,
                selected: selection.custom,
                dense: true,
                onSelected: () => controller.setCustom(true, today),
              ),
            ],
          ),
          if (selection.custom) ...[dateRow(true), dateRow(false)],
          if (withData.isNotEmpty) ...[
            const SizedBox(height: AppSpacing.md),
            Text(l10n.glucoseCompareSource, style: _label),
            const SizedBox(height: AppSpacing.sm),
            Wrap(
              spacing: AppSpacing.sm,
              runSpacing: AppSpacing.sm,
              children: [
                AppChoiceChip(
                  key: const ValueKey('glucose-compare-source-auto'),
                  label: l10n.glucoseAnalyticsSourceAuto,
                  selected: selection.source == 'AUTO',
                  dense: true,
                  onSelected: () => controller.selectSource('AUTO'),
                ),
                for (final (index, source) in withData.indexed)
                  AppChoiceChip(
                    key: ValueKey('glucose-compare-source-$index'),
                    label: comparisonSourceLabel(
                      source.provider,
                      source.sourceId,
                      sources,
                      l10n,
                    ),
                    dense: true,
                    selected:
                        selection.source == _apiProvider(source.provider) &&
                        (selection.sourceId == null ||
                            selection.sourceId == source.sourceId),
                    onSelected: () => controller.selectSource(
                      _apiProvider(source.provider),
                      sourceId: source.sourceId,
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

class _Failure extends StatelessWidget {
  const _Failure({required this.onRetry, this.error});

  final Object? error;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final kind = error is GlucoseDataException
        ? (error! as GlucoseDataException).kind
        : null;
    final message = switch (kind) {
      GlucoseDataErrorKind.periodsOverlap => l10n.glucoseCompareProblemOverlap,
      GlucoseDataErrorKind.periodInFuture => l10n.glucoseCompareErrorFuture,
      GlucoseDataErrorKind.periodTooOld => l10n.glucoseCompareErrorTooOld,
      GlucoseDataErrorKind.notAvailable => l10n.glucoseCompareNotAvailable,
      _ => l10n.glucoseCompareFailed,
    };
    return MealCard(
      key: const ValueKey('glucose-compare-failed'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Icon(
                Icons.cloud_off_rounded,
                size: 20,
                color: AppColors.textSecondary,
              ),
              const SizedBox(width: AppSpacing.sm),
              Expanded(child: Text(message, style: mealBodyStyle(context))),
            ],
          ),
          const SizedBox(height: AppSpacing.sm),
          AppButton(
            key: const ValueKey('glucose-compare-retry'),
            label: l10n.retry,
            icon: Icons.refresh_rounded,
            variant: AppButtonVariant.soft,
            dense: true,
            expand: false,
            onPressed: onRetry,
          ),
        ],
      ),
    );
  }
}

class _Result extends StatelessWidget {
  const _Result({required this.comparison, required this.sources});

  final GlucoseComparison comparison;
  final List<GlucoseSourceSummary> sources;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final f = ComparisonFormat(l10n);
    final c = comparison;
    final periods = MealCard(
      key: const ValueKey('glucose-compare-periods'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _PeriodBlock(period: c.a, format: f),
          const SizedBox(height: AppSpacing.sm),
          _PeriodBlock(period: c.b, format: f),
          const SizedBox(height: AppSpacing.sm),
          const Divider(height: AppSpacing.md, color: AppColors.divider),
          Text(
            l10n.glucoseCompareDirection,
            key: const ValueKey('glucose-compare-direction'),
            style: mealBodyStyle(context),
          ),
          if (c.provider case final provider?) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.glucoseOverviewLatestSource(
                comparisonSourceLabel(provider, c.sourceId, sources, l10n),
              ),
              key: const ValueKey('glucose-compare-source'),
              style: mealCaptionStyle(context),
            ),
            if (c.imported)
              Text(
                l10n.glucoseCompareImported,
                style: mealCaptionStyle(context),
              ),
            if (c.sourceReason == 'BEST_COMMON_SOURCE')
              Text(
                l10n.glucoseCompareBestSource,
                key: const ValueKey('glucose-compare-best-source'),
                style: mealCaptionStyle(context),
              ),
            if (c.candidates.where((x) => !x.selected).length case final others
                when others > 0)
              Text(
                l10n.glucoseCompareOtherSources(others),
                style: mealCaptionStyle(context),
              ),
          ],
        ],
      ),
    );

    if (!c.compared) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          periods,
          const SizedBox(height: AppSpacing.sm),
          MealCard(
            key: const ValueKey('glucose-compare-no-common'),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.glucoseCompareNoCommonTitle,
                  style: mealTitleStyle(context),
                ),
                const SizedBox(height: AppSpacing.xs),
                Text(
                  c.sourceReason == 'REQUESTED_SOURCE_INCOMPLETE'
                      ? l10n.glucoseCompareNoCommonRequested
                      : l10n.glucoseCompareNoCommonAuto,
                  style: mealBodyStyle(context),
                ),
                for (final candidate in c.candidates)
                  Text(
                    l10n.glucoseCompareCandidate(
                      comparisonSourceLabel(
                        candidate.provider,
                        candidate.sourceId,
                        sources,
                        l10n,
                      ),
                      candidate.readingsA,
                      candidate.readingsB,
                    ),
                    style: mealCaptionStyle(context),
                  ),
              ],
            ),
          ),
        ],
      );
    }

    final a = c.a.metrics!;
    final b = c.b.metrics!;
    final d = c.deltas;
    final changes = [
      for (final note in c.changes) ?comparisonNoteText(note, f),
    ];
    final limitations = [
      for (final note in c.limitations) ?comparisonNoteText(note, f),
    ];

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        periods,
        const SizedBox(height: AppSpacing.sm),
        MealCard(
          key: const ValueKey('glucose-compare-summary'),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                l10n.glucoseCompareSummaryTitle,
                style: mealTitleStyle(context),
              ),
              const SizedBox(height: AppSpacing.xs),
              for (final sentence in changes)
                Padding(
                  padding: const EdgeInsets.only(bottom: 2),
                  child: Text(sentence, style: mealBodyStyle(context)),
                ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        _TirBars(a: a, b: b, delta: d?.tirPp, format: f),
        const SizedBox(height: AppSpacing.sm),
        MealCard(
          key: const ValueKey('glucose-compare-details'),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                l10n.glucoseCompareDetailsTitle,
                style: mealTitleStyle(context),
              ),
              _row(
                context,
                l10n.glucoseCompareBelowRange,
                a.tbrPercent,
                b.tbrPercent,
                d?.tbrPp,
                f,
                key: 'tbr',
              ),
              _row(
                context,
                l10n.glucoseAnalyticsBandVeryLow,
                a.bands[GlucoseBand.veryLow],
                b.bands[GlucoseBand.veryLow],
                d?.veryLowPp,
                f,
                key: 'very-low',
              ),
              _row(
                context,
                l10n.glucoseCompareAboveRange,
                a.tarPercent,
                b.tarPercent,
                d?.tarPp,
                f,
                key: 'tar',
              ),
              _row(
                context,
                l10n.glucoseAnalyticsBandVeryHigh,
                a.bands[GlucoseBand.veryHigh],
                b.bands[GlucoseBand.veryHigh],
                d?.veryHighPp,
                f,
                key: 'very-high',
              ),
              _row(
                context,
                l10n.glucoseAnalyticsMean,
                a.meanMgDl,
                b.meanMgDl,
                d?.meanMgDl,
                f,
                mgDl: true,
                key: 'mean',
              ),
              _row(
                context,
                l10n.glucoseAnalyticsSd,
                a.sdMgDl,
                b.sdMgDl,
                d?.sdMgDl,
                f,
                mgDl: true,
                key: 'sd',
              ),
              _row(
                context,
                l10n.glucoseAnalyticsCv,
                a.cvPercent,
                b.cvPercent,
                d?.cvPp,
                f,
                key: 'cv',
              ),
              if (a.gmiPercent != null &&
                  b.gmiPercent != null &&
                  d?.gmiPp != null)
                _row(
                  context,
                  l10n.glucoseAnalyticsGmi,
                  a.gmiPercent,
                  b.gmiPercent,
                  d!.gmiPp,
                  f,
                  key: 'gmi',
                )
              else
                Padding(
                  padding: const EdgeInsets.only(top: AppSpacing.xs),
                  child: Text(
                    l10n.glucoseCompareGmiWithheld,
                    key: const ValueKey('glucose-compare-gmi-withheld'),
                    style: mealCaptionStyle(context),
                  ),
                ),
              _row(
                context,
                l10n.glucoseCompareCoverage,
                a.coveragePercent,
                b.coveragePercent,
                null,
                f,
                key: 'coverage',
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        _Patterns(changes: c.patternChanges, format: f),
        if (limitations.isNotEmpty) ...[
          const SizedBox(height: AppSpacing.sm),
          MealCard(
            key: const ValueKey('glucose-compare-limitations'),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.glucoseCompareLimitationsTitle,
                  style: mealTitleStyle(context),
                ),
                const SizedBox(height: AppSpacing.xs),
                for (final sentence in limitations)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 2),
                    child: Text(sentence, style: mealBodyStyle(context)),
                  ),
              ],
            ),
          ),
        ],
      ],
    );
  }
}

// One metric: both periods and the signed change, on two lines so it fits a
// narrow screen with large text. Percentages change in percentage points.
Widget _row(
  BuildContext context,
  String label,
  double? a,
  double? b,
  double? delta,
  ComparisonFormat f, {
  required String key,
  bool mgDl = false,
}) {
  final l10n = f.l10n;
  String value(double? v) => v == null
      ? l10n.glucoseCompareNoValue
      : mgDl
      ? l10n.glucoseAnalyticsMgDl(f.whole(v))
      : f.percent(v);
  final change = delta == null
      ? null
      : mgDl
      ? l10n.glucoseAnalyticsMgDl(f.signed(delta, decimals: 0))
      : l10n.glucoseComparePp(f.signed(delta));
  return Padding(
    key: ValueKey('glucose-compare-row-$key'),
    padding: const EdgeInsets.only(top: AppSpacing.xs),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(label, style: mealBodyStyle(context)),
        Text(
          change == null
              ? l10n.glucoseCompareRowValuesNoChange(value(a), value(b))
              : l10n.glucoseCompareRowValues(value(a), value(b), change),
          style: mealCaptionStyle(context),
        ),
      ],
    ),
  );
}

class _PeriodBlock extends StatelessWidget {
  const _PeriodBlock({required this.period, required this.format});

  final ComparisonPeriod period;
  final ComparisonFormat format;

  @override
  Widget build(BuildContext context) {
    final l10n = format.l10n;
    final metrics = period.metrics;
    final observed = period.observedDays;
    final notObserved = period.daysNotObserved ?? 0;
    final withoutReadings = period.daysWithoutReadings ?? 0;
    return Column(
      key: ValueKey('glucose-compare-period-${period.label}'),
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          period.label == 'A'
              ? l10n.glucoseCompareLabelA(
                  format.range(period.startDate, period.endDate),
                )
              : l10n.glucoseCompareLabelB(
                  format.range(period.startDate, period.endDate),
                ),
          style: mealTitleStyle(context),
        ),
        if (metrics != null &&
            observed != null &&
            period.requestedCoveragePercent != null)
          Text(
            l10n.glucoseCompareObserved(
              format.oneDecimal(observed),
              period.days,
              format.percent(metrics.coveragePercent),
              format.percent(period.requestedCoveragePercent!),
            ),
            style: mealCaptionStyle(context),
          ),
        if (notObserved > 0)
          Text(
            l10n.glucoseCompareDaysNotObserved(notObserved),
            style: mealCaptionStyle(context),
          ),
        if (withoutReadings > 0)
          Text(
            l10n.glucoseCompareDaysWithoutReadings(withoutReadings),
            style: mealCaptionStyle(context),
          ),
      ],
    );
  }
}

// Time in range of both periods side by side. Neutral colours: a change is
// described, not judged.
class _TirBars extends StatelessWidget {
  const _TirBars({
    required this.a,
    required this.b,
    required this.delta,
    required this.format,
  });

  final ComparisonMetrics a;
  final ComparisonMetrics b;
  final double? delta;
  final ComparisonFormat format;

  @override
  Widget build(BuildContext context) {
    final l10n = format.l10n;
    final tirA = a.tirPercent;
    final tirB = b.tirPercent;
    Widget bar(String label, double? value, Color color) => Padding(
      padding: const EdgeInsets.symmetric(vertical: 3),
      child: Row(
        children: [
          SizedBox(
            width: 24,
            child: Text(label, style: mealBodyStyle(context)),
          ),
          Expanded(
            child: ClipRRect(
              borderRadius: BorderRadius.circular(AppRadius.sm),
              child: Stack(
                children: [
                  Container(height: 14, color: AppColors.segmentedTrack),
                  FractionallySizedBox(
                    widthFactor: ((value ?? 0) / 100).clamp(0, 1),
                    child: Container(height: 14, color: color),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(width: AppSpacing.sm),
          Text(
            value == null ? l10n.glucoseCompareNoValue : format.percent(value),
            style: mealBodyStyle(context),
          ),
        ],
      ),
    );
    return MealCard(
      key: const ValueKey('glucose-compare-tir'),
      child: Semantics(
        container: true,
        label: tirA == null || tirB == null || delta == null
            ? null
            : l10n.glucoseCompareTirSemantics(
                format.percent(tirA),
                format.percent(tirB),
                format.signed(delta!),
              ),
        child: ExcludeSemantics(
          excluding: tirA != null && tirB != null && delta != null,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(l10n.glucoseCompareTirTitle, style: mealTitleStyle(context)),
              const SizedBox(height: AppSpacing.xs),
              bar(l10n.glucoseCompareShortA, tirA, AppColors.brand),
              bar(l10n.glucoseCompareShortB, tirB, AppColors.neutralMark),
              if (delta != null)
                Text(
                  l10n.glucoseCompareTirChange(format.signed(delta!)),
                  key: const ValueKey('glucose-compare-tir-change'),
                  style: mealBodyStyle(context),
                ),
            ],
          ),
        ),
      ),
    );
  }
}

class _Patterns extends StatelessWidget {
  const _Patterns({required this.changes, required this.format});

  final List<ComparisonPatternChange> changes;
  final ComparisonFormat format;

  @override
  Widget build(BuildContext context) {
    final l10n = format.l10n;
    String evidence(String period, PatternEvidence e) => switch (e.status) {
      'DETECTED' => l10n.glucoseComparePatternDetected(
        period,
        e.affectedDays ?? 0,
        e.eligibleDays,
      ),
      'NOT_DETECTED' => l10n.glucoseComparePatternNotDetected(
        period,
        e.eligibleDays,
      ),
      _ => l10n.glucoseComparePatternInsufficient(period, e.eligibleDays),
    };
    return MealCard(
      key: const ValueKey('glucose-compare-patterns'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.glucoseComparePatternsTitle,
            style: mealTitleStyle(context),
          ),
          const SizedBox(height: AppSpacing.xs),
          if (changes.isEmpty)
            Text(l10n.glucoseComparePatternsNone, style: mealBodyStyle(context))
          else
            for (final change in changes) ...[
              Text(
                change.low
                    ? l10n.glucoseComparePatternLow(
                        format.whole(change.thresholdMgDl),
                        hourLabel(change.startHour),
                        hourLabel(change.endHour),
                      )
                    : l10n.glucoseComparePatternHigh(
                        format.whole(change.thresholdMgDl),
                        hourLabel(change.startHour),
                        hourLabel(change.endHour),
                      ),
                key: ValueKey(
                  'glucose-compare-pattern-${change.low ? 'low' : 'high'}-${change.startHour}',
                ),
                style: mealBodyStyle(context),
              ),
              Text(
                evidence(l10n.glucoseCompareShortA, change.a),
                style: mealCaptionStyle(context),
              ),
              Text(
                evidence(l10n.glucoseCompareShortB, change.b),
                style: mealCaptionStyle(context),
              ),
              const SizedBox(height: AppSpacing.xs),
            ],
          Text(
            l10n.glucoseAnalyticsPatternsNote,
            style: mealCaptionStyle(context),
          ),
        ],
      ),
    );
  }
}

// Small label above a control group.
const TextStyle _label = AppTextStyles.label;
