import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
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
        Text(l10n.glucoseHistoryTitle, style: _sectionStyle(context)),
        const SizedBox(height: AppSpacing.sm),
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
              style: _bodyStyle(context)?.copyWith(fontWeight: FontWeight.w800),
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
            : const SizedBox(
                height: 120,
                child: Center(child: CircularProgressIndicator()),
              ),
      );
    }

    final data = state.data;
    final history = data?.history;
    final locale = l10n.localeName;
    final Widget content;
    if (state.loading) {
      content = const SizedBox(
        height: 120,
        child: Center(child: CircularProgressIndicator()),
      );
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
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.xs,
            children: [
              for (final period in GlucosePeriod.values)
                ChoiceChip(
                  key: ValueKey('glucose-period-${period.apiValue}'),
                  label: Text(
                    l10n.nightscoutPeriodHours(period.duration.inHours),
                  ),
                  selected: state.period == period,
                  onSelected: (_) => unawaited(controller.selectPeriod(period)),
                ),
            ],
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
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: child,
    );
  }
}

TextStyle? _sectionStyle(BuildContext context) => Theme.of(context)
    .textTheme
    .titleMedium
    ?.copyWith(color: AppColors.textPrimary, fontWeight: FontWeight.w800);

TextStyle? _titleStyle(BuildContext context) => Theme.of(context)
    .textTheme
    .titleSmall
    ?.copyWith(color: AppColors.textPrimary, fontWeight: FontWeight.w800);

TextStyle? _bodyStyle(BuildContext context) =>
    Theme.of(context).textTheme.bodyMedium?.copyWith(
      color: AppColors.textPrimary,
      fontWeight: FontWeight.w600,
      height: 1.3,
    );

TextStyle? _captionStyle(BuildContext context) =>
    Theme.of(context).textTheme.bodySmall?.copyWith(
      color: AppColors.textSecondary,
      fontWeight: FontWeight.w600,
      height: 1.3,
    );
