import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_segmented_tabs.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_data_models.dart';
import '../../data/models/glucose_models.dart';
import '../providers/glucose_data_providers.dart';
import 'glucose_chart.dart';
import 'glucose_formatting.dart';

// The one glucose history of Glucose Insights, for every source together
// (Nightscout and CareLink imports, reconciled by the backend): which sources
// exist and when each was last imported or synced, then the chart with its
// observation window. Imported data is never presented as live.
class GlucoseHistorySection extends ConsumerWidget {
  const GlucoseHistorySection({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(title: l10n.glucoseHistoryTitle),
        const SizedBox(height: 10),
        const GlucoseSourcesCard(),
        const SizedBox(height: AppSpacing.md),
        const _HistoryCard(),
      ],
    );
  }
}

class GlucoseSourcesCard extends ConsumerWidget {
  const GlucoseSourcesCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final sources = ref.watch(glucoseSourcesProvider);
    final data = sources.asData?.value;

    if (data == null) {
      if (!sources.hasError) {
        return const SizedBox.shrink();
      }
      return _Card(
        key: const ValueKey('glucose-sources-failed'),
        child: Text(l10n.glucoseSourcesFailed, style: _bodyStyle(context)),
      );
    }
    final withData = data.sources.where((s) => s.readingsTo != null).toList();
    if (withData.isEmpty) {
      return const SizedBox.shrink();
    }
    return _Card(
      key: const ValueKey('glucose-sources'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.glucoseSourcesTitle, style: _titleStyle(context)),
          for (final source in withData) ...[
            const SizedBox(height: AppSpacing.sm),
            _SourceRow(source: source),
          ],
        ],
      ),
    );
  }
}

class _SourceRow extends StatelessWidget {
  const _SourceRow({required this.source});

  final GlucoseSourceSummary source;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final dateTime = intl.DateFormat.yMMMd(l10n.localeName).add_jm();
    final date = intl.DateFormat.yMMMd(l10n.localeName);
    final from = source.readingsFrom;
    final to = source.readingsTo;
    final last = source.lastSuccessAt;
    final zone = source.timeZone;
    final key = source.provider.name;

    return Column(
      key: ValueKey('glucose-source-$key'),
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Wrap(
          spacing: AppSpacing.sm,
          crossAxisAlignment: WrapCrossAlignment.center,
          children: [
            Text(
              providerLabel(source.provider, l10n),
              style: AppTextStyles.label,
            ),
            if (source.imported)
              Text(
                l10n.glucoseSourceImportedNotLive,
                key: ValueKey('glucose-source-$key-not-live'),
                style: _captionStyle(context),
              ),
          ],
        ),
        if (from != null && to != null)
          Text(
            l10n.glucoseSourceCoverage(
              date.format(from.toLocal()),
              date.format(to.toLocal()),
            ),
            style: _captionStyle(context),
          ),
        if (last != null)
          Text(
            source.imported
                ? l10n.glucoseSourceLastImport(dateTime.format(last.toLocal()))
                : l10n.glucoseSourceLastSync(dateTime.format(last.toLocal())),
            key: ValueKey('glucose-source-$key-last'),
            style: _captionStyle(context),
          ),
        if (zone != null)
          Text(
            l10n.glucoseSourceTimeZone(zone),
            textDirection: TextDirection.ltr,
            style: _captionStyle(context),
          ),
      ],
    );
  }
}

class _HistoryCard extends ConsumerWidget {
  const _HistoryCard();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final async = ref.watch(glucoseHistoryControllerProvider);
    final controller = ref.read(glucoseHistoryControllerProvider.notifier);
    final state = async.asData?.value;

    if (state == null) {
      return _Card(
        key: const ValueKey('glucose-history'),
        child: async.hasError
            ? Text(
                l10n.glucoseHistoryFailed,
                key: const ValueKey('glucose-history-failed'),
                style: _bodyStyle(context),
              )
            : const _ChartSkeleton(),
      );
    }

    final data = state.data;
    final history = data?.history;
    final locale = l10n.localeName;
    final Widget content;
    if (state.loading) {
      content = const _ChartSkeleton();
    } else if (state.failed) {
      content = Text(
        l10n.glucoseHistoryFailed,
        key: const ValueKey('glucose-history-failed'),
        style: _bodyStyle(context),
      );
    } else if (history == null || history.readings.isEmpty) {
      content = Text(
        l10n.glucoseHistoryEmpty,
        key: const ValueKey('glucose-history-empty'),
        style: _bodyStyle(context),
      );
    } else {
      content = GlucoseChart(history: history, now: state.now);
    }
    final providers = data?.providers ?? const <GlucoseDataProvider>{};
    final textDirection = Directionality.of(context);

    return _Card(
      key: const ValueKey('glucose-history'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          AppSegmentedTabs(
            key: const ValueKey('glucose-periods'),
            labels: [
              for (final period in GlucosePeriod.values)
                l10n.nightscoutPeriodHours(period.duration.inHours),
            ],
            segmentKeys: [
              for (final period in GlucosePeriod.values)
                ValueKey('glucose-period-${period.apiValue}'),
            ],
            selectedIndex: GlucosePeriod.values.indexOf(state.period),
            onChanged: (index) =>
                unawaited(controller.selectPeriod(GlucosePeriod.values[index])),
          ),
          const SizedBox(height: AppSpacing.sm),
          // Earlier on the left, later on the right, like the chart's time axis
          // in both languages.
          Directionality(
            textDirection: TextDirection.ltr,
            child: Row(
              children: [
                IconButton(
                  key: const ValueKey('glucose-history-earlier'),
                  tooltip: l10n.glucoseHistoryEarlier,
                  onPressed: state.canGoEarlier
                      ? () => unawaited(controller.earlier())
                      : null,
                  // Time runs left to right in both languages.
                  color: AppColors.brand,
                  icon: const Icon(Icons.chevron_left_rounded),
                ),
                Expanded(
                  child: Text(
                    l10n.glucoseHistoryWindow(
                      formatReadingTime(state.start, state.now, locale),
                      formatReadingTime(state.end, state.now, locale),
                    ),
                    key: const ValueKey('glucose-history-window'),
                    textAlign: TextAlign.center,
                    textDirection: textDirection,
                    style: _captionStyle(context),
                  ),
                ),
                IconButton(
                  key: const ValueKey('glucose-history-later'),
                  tooltip: l10n.glucoseHistoryLater,
                  onPressed: state.canGoLater
                      ? () => unawaited(controller.later())
                      : null,
                  color: AppColors.brand,
                  icon: const Icon(Icons.chevron_right_rounded),
                ),
              ],
            ),
          ),
          const SizedBox(height: AppSpacing.sm),
          content,
          if (providers.isNotEmpty && !state.loading) ...[
            const SizedBox(height: AppSpacing.sm),
            Text(
              l10n.glucoseHistorySources(
                providers.map((p) => providerLabel(p, l10n)).join(', '),
              ),
              key: const ValueKey('glucose-history-sources'),
              style: _captionStyle(context),
            ),
          ],
          if (providers.contains(GlucoseDataProvider.carelinkCsv) &&
              !state.loading) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.glucoseHistoryImportedNote,
              key: const ValueKey('glucose-history-imported-note'),
              style: _captionStyle(context),
            ),
          ],
          if ((data?.meterCount ?? 0) > 0 && !state.loading) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.glucoseHistoryMeterNote(data!.meterCount),
              key: const ValueKey('glucose-history-meter-note'),
              style: _captionStyle(context),
            ),
          ],
          if ((data?.uncertainCount ?? 0) > 0 && !state.loading) ...[
            const SizedBox(height: AppSpacing.xs),
            Text(
              l10n.glucoseHistoryUncertainNote(data!.uncertainCount),
              key: const ValueKey('glucose-history-uncertain-note'),
              style: _captionStyle(context),
            ),
          ],
        ],
      ),
    );
  }
}

String providerLabel(GlucoseDataProvider provider, AppLocalizations l10n) =>
    switch (provider) {
      GlucoseDataProvider.nightscout => l10n.glucoseSourceNightscout,
      GlucoseDataProvider.carelinkCsv => l10n.glucoseSourceCareLinkImport,
      GlucoseDataProvider.other => '—',
    };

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

// Chart-sized placeholder while a period loads.
class _ChartSkeleton extends StatelessWidget {
  const _ChartSkeleton();

  @override
  Widget build(BuildContext context) {
    return const AppSkeleton.box(
      width: double.infinity,
      height: GlucoseChart.chartHeight,
      radius: AppRadius.md,
    );
  }
}

TextStyle? _titleStyle(BuildContext context) => AppTextStyles.itemTitle;

TextStyle? _bodyStyle(BuildContext context) => AppTextStyles.body;

TextStyle? _captionStyle(BuildContext context) => AppTextStyles.caption;
