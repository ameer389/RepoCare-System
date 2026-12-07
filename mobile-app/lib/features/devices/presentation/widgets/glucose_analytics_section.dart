import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_choice_chip.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_metric_tile.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_segmented_tabs.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../core/widgets/app_stacked_bar.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_analytics_models.dart';
import '../providers/glucose_data_providers.dart';
import 'glucose_history_section.dart' show providerLabel;

// Deterministic summary of the stored CGM data: period, source and freshness,
// sufficiency, metrics, ranges, recurring patterns, comparison with the
// previous period, day-by-day and time-of-day summaries, and bolus/carb
// context. Everything is computed by the backend; this only rounds for
// display. Imported data is never presented as live.
class GlucoseAnalyticsSection extends ConsumerWidget {
  const GlucoseAnalyticsSection({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final async = ref.watch(glucoseAnalyticsControllerProvider);
    final controller = ref.read(glucoseAnalyticsControllerProvider.notifier);
    final state = async.asData?.value;

    final Widget body;
    if (state == null) {
      body = async.hasError
          ? AppInfoNote(
              key: const ValueKey('glucose-analytics-failed'),
              text: l10n.glucoseAnalyticsFailed,
              icon: Icons.cloud_off_rounded,
              tone: AppInfoNoteTone.warning,
            )
          : const _Card(child: _Loading());
    } else {
      final data = state.data;
      body = Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          AppSegmentedTabs(
            key: const ValueKey('glucose-analytics-period'),
            labels: [
              for (final days in glucoseAnalyticsPresets)
                l10n.glucoseAnalyticsDays(days),
            ],
            segmentKeys: [
              for (final days in glucoseAnalyticsPresets)
                ValueKey('glucose-analytics-days-$days'),
            ],
            selectedIndex: glucoseAnalyticsPresets.indexOf(state.days),
            onChanged: (index) => unawaited(
              controller.selectDays(glucoseAnalyticsPresets[index]),
            ),
          ),
          if (state.source != 'AUTO' ||
              (data?.excludedSources.isNotEmpty ?? false)) ...[
            const SizedBox(height: AppSpacing.sm),
            Wrap(
              spacing: AppSpacing.sm,
              runSpacing: AppSpacing.sm,
              children: [
                for (final (value, label) in [
                  ('AUTO', l10n.glucoseAnalyticsSourceAuto),
                  ('NIGHTSCOUT', l10n.glucoseSourceNightscout),
                  ('CARELINK_CSV', l10n.glucoseSourceCareLinkImport),
                ])
                  AppChoiceChip(
                    key: ValueKey('glucose-analytics-source-$value'),
                    label: label,
                    selected: state.source == value,
                    dense: true,
                    onSelected: () => unawaited(controller.selectSource(value)),
                  ),
              ],
            ),
          ],
          const SizedBox(height: AppSpacing.sm),
          if (state.loading)
            const _Card(child: _Loading())
          else if (state.failed || data == null)
            AppInfoNote(
              key: const ValueKey('glucose-analytics-failed'),
              text: l10n.glucoseAnalyticsFailed,
              icon: Icons.cloud_off_rounded,
              tone: AppInfoNoteTone.warning,
            )
          else
            _Analytics(data: data),
        ],
      );
    }
    return Column(
      key: const ValueKey('glucose-analytics'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(title: l10n.glucoseAnalyticsTitle),
        const SizedBox(height: 10),
        body,
      ],
    );
  }
}

class _Analytics extends StatelessWidget {
  const _Analytics({required this.data});

  final GlucoseAnalytics data;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final f = _Format(l10n.localeName);
    final overview = _Card(
      key: const ValueKey('glucose-analytics-overview'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.glucoseAnalyticsPeriod(
              f.date(data.startDate),
              f.date(data.endDate),
            ),
            style: _title(context),
          ),
          _caption(
            context,
            l10n.glucoseAnalyticsTimeZone(data.timeZone),
            key: 'glucose-analytics-zone',
            ltr: true,
          ),
          if (data.provider != null)
            _caption(
              context,
              data.imported
                  ? l10n.glucoseAnalyticsSourceImported(
                      providerLabel(data.provider!, l10n),
                    )
                  : data.lastSuccessAt == null
                  ? providerLabel(data.provider!, l10n)
                  : l10n.glucoseAnalyticsSourceSynced(
                      providerLabel(data.provider!, l10n),
                      f.dateTime(data.lastSuccessAt!),
                    ),
              key: 'glucose-analytics-source',
            ),
          if (data.multipleSources)
            _caption(
              context,
              l10n.glucoseAnalyticsMultipleSources,
              key: 'glucose-analytics-multiple-sources',
            ),
          for (final other in data.excludedSources) ...[
            if (other.afterSelectedEnd > 0)
              _caption(
                context,
                l10n.glucoseAnalyticsExcludedAfterEnd(
                  providerLabel(other.provider, l10n),
                  other.afterSelectedEnd,
                ),
                key: 'glucose-analytics-excluded-after-${other.provider.name}',
              ),
            if (other.inSelectedGaps > 0)
              _caption(
                context,
                l10n.glucoseAnalyticsExcludedInGaps(
                  providerLabel(other.provider, l10n),
                  other.inSelectedGaps,
                ),
                key: 'glucose-analytics-excluded-gaps-${other.provider.name}',
              ),
          ],
          if (data.hasData && data.partial)
            _caption(
              context,
              l10n.glucoseAnalyticsPartial,
              key: 'glucose-analytics-partial',
            ),
        ],
      ),
    );
    if (!data.hasData) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          overview,
          const SizedBox(height: AppSpacing.sm),
          _Card(
            key: const ValueKey('glucose-analytics-empty'),
            child: Text(l10n.glucoseAnalyticsEmpty, style: _body(context)),
          ),
        ],
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        overview,
        const SizedBox(height: AppSpacing.sm),
        _Card(
          key: const ValueKey('glucose-analytics-metrics'),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              if (data.firstReadingAt != null && data.lastReadingAt != null)
                _caption(
                  context,
                  l10n.glucoseAnalyticsSpan(
                    f.dateTime(data.firstReadingAt!),
                    f.dateTime(data.lastReadingAt!),
                  ),
                ),
              _caption(
                context,
                l10n.glucoseAnalyticsCoverage(
                  f.percent(data.coveragePercent),
                  data.readings,
                ),
                key: 'glucose-analytics-coverage',
              ),
              if (data.gapCount > 0)
                _caption(context, l10n.glucoseAnalyticsGaps(data.gapCount)),
              const SizedBox(height: AppSpacing.xs),
              Text(
                data.representative
                    ? l10n.glucoseAnalyticsRepresentative
                    : l10n.glucoseAnalyticsDescriptive,
                key: ValueKey(
                  'glucose-analytics-${data.representative ? 'representative' : 'descriptive'}',
                ),
                style: _body(context),
              ),
              const SizedBox(height: AppSpacing.md),
              _MetricGrid(
                tiles: [
                  _metric(
                    l10n.glucoseAnalyticsMean,
                    l10n.glucoseAnalyticsMgDl(f.whole(data.meanMgDl!)),
                  ),
                  _metric(
                    l10n.glucoseAnalyticsSd,
                    l10n.glucoseAnalyticsMgDl(f.whole(data.sdMgDl!)),
                  ),
                  _metric(l10n.glucoseAnalyticsCv, f.percent(data.cvPercent!)),
                  // GMI only when the backend found the period eligible.
                  if (data.gmiPercent != null)
                    _metric(
                      l10n.glucoseAnalyticsGmi,
                      f.percent(data.gmiPercent!),
                      key: 'glucose-analytics-gmi',
                    ),
                ],
              ),
              const SizedBox(height: AppSpacing.sm),
              if (data.gmiPercent != null)
                _caption(context, l10n.glucoseAnalyticsGmiNote)
              else
                _caption(
                  context,
                  l10n.glucoseAnalyticsGmiSuppressed,
                  key: 'glucose-analytics-gmi-suppressed',
                ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        _Card(
          key: const ValueKey('glucose-analytics-ranges'),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(l10n.glucoseAnalyticsRangesTitle, style: _title(context)),
              const SizedBox(height: AppSpacing.xs),
              // The same five shares as the rows below, as one bar.
              ExcludeSemantics(child: _DistributionBar(ranges: data.ranges)),
              const SizedBox(height: AppSpacing.xs),
              for (final share in data.ranges.reversed)
                _RangeRow(share: share, format: f),
              const SizedBox(height: AppSpacing.xs),
              _caption(context, l10n.glucoseAnalyticsRangesNote),
            ],
          ),
        ),
        if (data.dayList.length > 1) ...[
          const SizedBox(height: AppSpacing.sm),
          _DailyTir(days: data.dayList, format: f),
        ],
        const SizedBox(height: AppSpacing.sm),
        _Patterns(data: data),
        const SizedBox(height: AppSpacing.sm),
        _Comparison(data: data, format: f),
        if (data.treatments.isNotEmpty) ...[
          const SizedBox(height: AppSpacing.sm),
          _Card(
            key: const ValueKey('glucose-analytics-treatments'),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.glucoseAnalyticsTreatmentsTitle,
                  style: _title(context),
                ),
                for (final t in data.treatments)
                  Text(
                    l10n.glucoseAnalyticsTreatmentsRow(
                      providerLabel(t.provider, l10n),
                      t.deliveredBoluses,
                      f.oneDecimal(t.deliveredBolusUnits),
                      t.carbEntries,
                      f.whole(t.carbGrams),
                    ),
                    style: _body(context),
                  ),
                if (data.treatmentsCombinedUnavailable)
                  _caption(context, l10n.glucoseAnalyticsTreatmentsSeparate),
                _caption(
                  context,
                  l10n.glucoseAnalyticsTreatmentsNote,
                  key: 'glucose-analytics-not-tdd',
                ),
              ],
            ),
          ),
        ],
        if (data.meterReadings > 0) ...[
          const SizedBox(height: AppSpacing.xs),
          _caption(context, l10n.glucoseAnalyticsMeterNote(data.meterReadings)),
        ],
        const SizedBox(height: AppSpacing.sm),
        _Card(
          child: Material(
            // Own Material: the tiles' ink must not be hidden by the card colour.
            type: MaterialType.transparency,
            child: Column(
              children: [
                ExpansionTile(
                  key: const ValueKey('glucose-analytics-days'),
                  tilePadding: EdgeInsets.zero,
                  title: Text(
                    l10n.glucoseAnalyticsDaysTitle,
                    style: _title(context),
                  ),
                  children: [
                    for (final day in data.dayList)
                      _row(
                        context,
                        f.date(day.date),
                        day.status == 'NOT_OBSERVED' || day.readings == 0
                            ? l10n.glucoseAnalyticsNoData
                            : '${l10n.glucoseAnalyticsDayRow(f.whole(day.meanMgDl!), f.percent(day.tirPercent), f.percent(day.coveragePercent))}'
                                  '${day.status == 'PARTIAL' ? ' · ${l10n.glucoseAnalyticsPartialDay}' : ''}',
                      ),
                  ],
                ),
                ExpansionTile(
                  key: const ValueKey('glucose-analytics-hours'),
                  tilePadding: EdgeInsets.zero,
                  title: Text(
                    l10n.glucoseAnalyticsHoursTitle,
                    style: _title(context),
                  ),
                  children: [
                    for (final hour in data.hours)
                      _row(
                        context,
                        _hour(hour.hour),
                        hour.readings == 0
                            ? l10n.glucoseAnalyticsNoData
                            : l10n.glucoseAnalyticsHourRow(
                                f.whole(hour.medianMgDl!),
                                f.percent(hour.tirPercent),
                              ),
                      ),
                  ],
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}

class _Patterns extends StatelessWidget {
  const _Patterns({required this.data});

  final GlucoseAnalytics data;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return _Card(
      key: const ValueKey('glucose-analytics-patterns'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.glucoseAnalyticsPatternsTitle, style: _title(context)),
          const SizedBox(height: AppSpacing.xs),
          if (data.patterns.isNotEmpty)
            for (final p in data.patterns)
              Text(
                p.low
                    ? l10n.glucoseAnalyticsPatternLow(
                        _hour(p.startHour),
                        _hour(p.endHour),
                        p.affectedDays,
                        p.eligibleDays,
                      )
                    : l10n.glucoseAnalyticsPatternHigh(
                        _hour(p.startHour),
                        _hour(p.endHour),
                        p.affectedDays,
                        p.eligibleDays,
                      ),
                key: ValueKey(
                  'glucose-analytics-pattern-${p.low ? 'low' : 'high'}-${p.startHour}',
                ),
                style: _body(context),
              )
          else
            Text(
              data.patternStatus == 'NONE_DETECTED'
                  ? l10n.glucoseAnalyticsPatternsNone
                  : l10n.glucoseAnalyticsPatternsInsufficient,
              key: ValueKey(
                'glucose-analytics-patterns-${data.patternStatus == 'NONE_DETECTED' ? 'none' : 'insufficient'}',
              ),
              style: _body(context),
            ),
          const SizedBox(height: AppSpacing.xs),
          _caption(context, l10n.glucoseAnalyticsPatternsNote),
        ],
      ),
    );
  }
}

class _Comparison extends StatelessWidget {
  const _Comparison({required this.data, required this.format});

  final GlucoseAnalytics data;
  final _Format format;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final c = data.comparison;
    return _Card(
      key: const ValueKey('glucose-analytics-comparison'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.glucoseAnalyticsComparisonTitle(data.days),
            style: _title(context),
          ),
          const SizedBox(height: AppSpacing.xs),
          if (!c.compared)
            Text(
              l10n.glucoseAnalyticsNoPrior,
              key: const ValueKey('glucose-analytics-no-prior'),
              style: _body(context),
            )
          else ...[
            if (c.meanMgDl != null)
              Text(
                l10n.glucoseAnalyticsDeltaMean(format.signed(c.meanMgDl!, 0)),
                style: _body(context),
              ),
            if (c.tirPp != null)
              Text(
                l10n.glucoseAnalyticsDeltaTir(format.signed(c.tirPp!, 1)),
                style: _body(context),
              ),
            if (c.tbrPp != null)
              Text(
                l10n.glucoseAnalyticsDeltaTbr(format.signed(c.tbrPp!, 1)),
                style: _body(context),
              ),
            if (c.tarPp != null)
              Text(
                l10n.glucoseAnalyticsDeltaTar(format.signed(c.tarPp!, 1)),
                style: _body(context),
              ),
            if (c.previousCoveragePercent != null)
              _caption(
                context,
                l10n.glucoseAnalyticsPreviousCoverage(
                  format.percent(c.previousCoveragePercent!),
                ),
              ),
            if (c.status == 'COMPARED_WITH_LIMITATIONS')
              _caption(
                context,
                l10n.glucoseAnalyticsComparisonLimited,
                key: 'glucose-analytics-comparison-limited',
              ),
          ],
        ],
      ),
    );
  }
}

// The five ranges in the shared status palette: lows in red (darkest for
// very low), in range in green, highs in amber (darkest for very high).
Color _bandColor(GlucoseBand band) => switch (band) {
  GlucoseBand.veryHigh => AppColors.lowText,
  GlucoseBand.high => AppColors.low,
  GlucoseBand.inRange => AppColors.normal,
  GlucoseBand.low => AppColors.high,
  GlucoseBand.veryLow => AppColors.highText,
};

class _DistributionBar extends StatelessWidget {
  const _DistributionBar({required this.ranges});

  final List<GlucoseRangeShare> ranges;

  @override
  Widget build(BuildContext context) {
    return AppStackedBar(
      key: const ValueKey('glucose-analytics-distribution'),
      height: 14,
      segments: [
        for (final share in ranges)
          AppStackedBarSegment(
            value: share.percent,
            color: _bandColor(share.band),
          ),
      ],
    );
  }
}

// Time in range of each local day; a day without readings is drawn as a short
// grey mark and never as 0%.
class _DailyTir extends StatelessWidget {
  const _DailyTir({required this.days, required this.format});

  final List<GlucoseDaySummary> days;
  final _Format format;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final missing = days
        .where((d) => d.status == 'NOT_OBSERVED' || d.readings == 0)
        .length;
    return _Card(
      key: const ValueKey('glucose-analytics-daily-tir'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.glucoseAnalyticsDailyTirTitle, style: _title(context)),
          const SizedBox(height: AppSpacing.sm),
          Semantics(
            label: l10n.glucoseAnalyticsDailyTirSemantics(
              format.date(days.first.date),
              format.date(days.last.date),
              missing,
            ),
            child: ExcludeSemantics(
              child: SizedBox(
                height: 64,
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.end,
                  children: [
                    for (final day in days)
                      Expanded(
                        child: Padding(
                          padding: const EdgeInsets.symmetric(horizontal: 1),
                          child:
                              day.status == 'NOT_OBSERVED' || day.readings == 0
                              ? Container(
                                  height: 3,
                                  decoration: BoxDecoration(
                                    color: AppColors.neutralMark,
                                    borderRadius: BorderRadius.circular(2),
                                  ),
                                )
                              : FractionallySizedBox(
                                  heightFactor: (day.tirPercent / 100).clamp(
                                    0.02,
                                    1.0,
                                  ),
                                  alignment: Alignment.bottomCenter,
                                  child: Container(
                                    decoration: const BoxDecoration(
                                      color: AppColors.normal,
                                      borderRadius: BorderRadius.vertical(
                                        top: Radius.circular(3),
                                      ),
                                    ),
                                  ),
                                ),
                        ),
                      ),
                  ],
                ),
              ),
            ),
          ),
          const SizedBox(height: AppSpacing.xs),
          _caption(
            context,
            l10n.glucoseAnalyticsDailyTirNote(
              format.date(days.first.date),
              format.date(days.last.date),
            ),
          ),
        ],
      ),
    );
  }
}

class _RangeRow extends StatelessWidget {
  const _RangeRow({required this.share, required this.format});

  final GlucoseRangeShare share;
  final _Format format;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final label = switch (share.band) {
      GlucoseBand.veryHigh => l10n.glucoseAnalyticsBandVeryHigh,
      GlucoseBand.high => l10n.glucoseAnalyticsBandHigh,
      GlucoseBand.inRange => l10n.glucoseAnalyticsBandInRange,
      GlucoseBand.low => l10n.glucoseAnalyticsBandLow,
      GlucoseBand.veryLow => l10n.glucoseAnalyticsBandVeryLow,
    };
    final color = _bandColor(share.band);
    return Padding(
      key: ValueKey('glucose-analytics-band-${share.band.name}'),
      padding: const EdgeInsets.symmetric(vertical: 2),
      child: Row(
        children: [
          Container(
            width: 10,
            height: 10,
            decoration: BoxDecoration(color: color, shape: BoxShape.circle),
          ),
          const SizedBox(width: AppSpacing.sm),
          Expanded(child: Text(label, style: _body(context))),
          Text(
            format.percent(share.percent),
            style: AppTextStyles.label.copyWith(fontWeight: FontWeight.w600),
          ),
        ],
      ),
    );
  }
}

class _Format {
  _Format(String locale)
    : _whole = intl.NumberFormat('0', locale),
      _one = intl.NumberFormat('0.0', locale),
      _date = intl.DateFormat.yMMMd(locale),
      _dateTime = intl.DateFormat.yMMMd(locale).add_jm(),
      _locale = locale;

  final intl.NumberFormat _whole;
  final intl.NumberFormat _one;
  final intl.DateFormat _date;
  final intl.DateFormat _dateTime;
  final String _locale;

  String whole(double value) => _whole.format(value);
  String oneDecimal(double value) => _one.format(value);
  String percent(double value) => '${_one.format(value)}%';
  String date(DateTime value) => _date.format(value);
  String dateTime(DateTime value) => _dateTime.format(value.toLocal());

  // "+1.2" / "−1.2" / "0.0": a signed difference.
  String signed(double value, int decimals) {
    final format = intl.NumberFormat(decimals == 0 ? '0' : '0.0', _locale);
    final text = format.format(value.abs());
    final zero = format.format(0);
    if (text == zero) {
      return text;
    }
    return value > 0 ? '+$text' : '−$text';
  }
}

String _hour(int hour) => '${hour.toString().padLeft(2, '0')}:00';

// One metric in the shared tile; the value is already a complete localized
// string (number and unit), so it is shown as is.
Widget _metric(String label, String value, {String? key}) => AppMetricTile(
  key: key == null ? null : ValueKey(key),
  label: label,
  value: value,
  valueStyle: AppTextStyles.metricS,
  isolateValue: false,
  labelMaxLines: 2,
);

// Metric tiles two per row.
class _MetricGrid extends StatelessWidget {
  const _MetricGrid({required this.tiles});

  final List<Widget> tiles;

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        for (var i = 0; i < tiles.length; i += 2) ...[
          if (i > 0) const SizedBox(height: AppSpacing.md),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(child: tiles[i]),
              const SizedBox(width: AppSpacing.md),
              Expanded(
                child: i + 1 < tiles.length
                    ? tiles[i + 1]
                    : const SizedBox.shrink(),
              ),
            ],
          ),
        ],
      ],
    );
  }
}

Widget _row(BuildContext context, String label, String value) => Padding(
  padding: const EdgeInsets.symmetric(vertical: 2),
  child: Row(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      SizedBox(width: 96, child: Text(label, style: _captionStyle(context))),
      Expanded(child: Text(value, style: _captionStyle(context))),
    ],
  ),
);

Widget _caption(
  BuildContext context,
  String text, {
  String? key,
  bool ltr = false,
}) => Text(
  text,
  key: key == null ? null : ValueKey(key),
  textDirection: ltr ? TextDirection.ltr : null,
  style: _captionStyle(context),
);

class _Loading extends StatelessWidget {
  const _Loading();

  @override
  Widget build(BuildContext context) => const Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      AppSkeleton.line(width: 160, height: 14),
      SizedBox(height: AppSpacing.md),
      AppSkeleton.line(),
      SizedBox(height: AppSpacing.sm),
      AppSkeleton.line(width: 220),
      SizedBox(height: AppSpacing.md),
      AppSkeleton.box(width: double.infinity, height: 14, radius: 7),
    ],
  );
}

class _Card extends StatelessWidget {
  const _Card({required this.child, super.key});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    // The shared design-system card, full width.
    return SizedBox(
      width: double.infinity,
      child: AppCard(child: child),
    );
  }
}

// The shared type scale.
TextStyle? _title(BuildContext context) => AppTextStyles.itemTitle;

TextStyle? _body(BuildContext context) => AppTextStyles.body;

TextStyle? _captionStyle(BuildContext context) => AppTextStyles.caption;
