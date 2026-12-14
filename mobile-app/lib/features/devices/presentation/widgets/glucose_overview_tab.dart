import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_analytics_models.dart';
import '../../data/models/glucose_comparison_models.dart';
import '../../data/models/glucose_data_models.dart';
import '../../data/nightscout_exception.dart';
import '../controllers/glucose_comparison_controller.dart';
import '../providers/glucose_data_providers.dart';
import '../providers/glucose_meal_providers.dart';
import '../providers/nightscout_providers.dart';
import 'glucose_comparison_formatting.dart';
import 'glucose_formatting.dart';
import 'glucose_history_section.dart';
import 'glucose_meals_section.dart';
import 'meal_formatting.dart' hide formatMgDl;
import 'nightscout_connected_view.dart';
import 'nightscout_formatting.dart';

// Overview: where the data comes from and how fresh it is, the latest
// recorded value, the history chart, at most one meal suggestion and one
// question, and up to three highlights the stored data supports.
class GlucoseOverviewTab extends ConsumerWidget {
  const GlucoseOverviewTab({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final nightscout = ref.watch(nightscoutControllerProvider);
    final status = nightscout.asData?.value.status;
    final linked = status?.state.isLinked ?? false;
    final sources = ref.watch(glucoseSourcesProvider);
    final hasData = sources.asData?.value.hasData ?? false;
    final noData = !linked && sources.hasValue && !hasData;
    final now = ref.watch(nightscoutClockProvider)();

    return Column(
      key: const ValueKey('glucose-overview'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const _SourceStatusCard(),
        const SizedBox(height: AppSpacing.md),
        if (noData)
          const _NoDataCard()
        else if (linked && status != null)
          NightscoutLatestReadingCard(
            key: const ValueKey('glucose-overview-latest'),
            status: status,
            now: now,
          )
        else if (hasData)
          const _StoredLatestCard(),
        if (linked || hasData) ...[
          const SizedBox(height: AppSpacing.lg),
          // The one source-aware history (also after a disconnect, and for
          // imported data only).
          const GlucoseHistorySection(),
        ],
        const _OverviewPrompts(),
        if (linked || hasData) ...[
          const SizedBox(height: AppSpacing.lg),
          const GlucoseHighlights(),
        ],
      ],
    );
  }
}

// Compact status: the Nightscout connection (when there is one) and the way
// to Data Sources. Per-source freshness is shown with the history.
class _SourceStatusCard extends ConsumerWidget {
  const _SourceStatusCard();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final nightscout = ref.watch(nightscoutControllerProvider);
    final status = nightscout.asData?.value.status;
    final error = nightscout.asError?.error;
    final featureOff =
        error is NightscoutException &&
        error.kind == NightscoutErrorKind.notAvailable;
    final lastSync = status?.lastSyncAt;

    final lines = <Widget>[
      if (status != null && status.state.isLinked) ...[
        Text(
          l10n.glucoseOverviewNightscoutStatus(
            nightscoutStateLabel(status.state, l10n),
          ),
          key: ValueKey('glucose-overview-nightscout-${status.state.name}'),
          style: mealBodyStyle(context),
        ),
        Text(
          lastSync == null
              ? l10n.nightscoutNeverSynced
              : l10n.nightscoutLastSuccessfulSync(
                  intl.DateFormat.yMMMd(
                    l10n.localeName,
                  ).add_jm().format(lastSync.toLocal()),
                ),
          style: mealCaptionStyle(context),
        ),
      ] else if (error != null && !featureOff)
        Text(
          l10n.glucoseOverviewNightscoutUnknown,
          key: const ValueKey('glucose-overview-nightscout-unknown'),
          style: mealCaptionStyle(context),
        ),
    ];

    return MealCard(
      key: const ValueKey('glucose-overview-sources'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          ...lines,
          if (lines.isNotEmpty) const SizedBox(height: AppSpacing.xs),
          Text(l10n.glucoseOverviewNotLive, style: mealCaptionStyle(context)),
          const SizedBox(height: AppSpacing.sm),
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: AppButton(
              key: const ValueKey('glucose-overview-manage-sources'),
              label: l10n.glucoseDataSourcesManage,
              icon: Icons.sensors_rounded,
              variant: AppButtonVariant.soft,
              dense: true,
              expand: false,
              onPressed: () =>
                  context.push(AppRoutes.devicesGlucoseInsightsSources),
            ),
          ),
        ],
      ),
    );
  }
}

// A new user: both ways to add data, one tap away.
class _NoDataCard extends StatelessWidget {
  const _NoDataCard();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return MealCard(
      key: const ValueKey('glucose-overview-no-data'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const Align(
            alignment: AlignmentDirectional.centerStart,
            child: AppIconTile(
              icon: Icons.water_drop_outlined,
              color: AppColors.fluctuating,
              tint: AppColors.fluctuatingTint,
            ),
          ),
          const SizedBox(height: AppSpacing.md),
          Text(l10n.glucoseOverviewNoDataTitle, style: AppTextStyles.title),
          const SizedBox(height: AppSpacing.xs),
          Text(
            l10n.glucoseOverviewNoDataBody,
            style: AppTextStyles.bodySecondary,
          ),
          const SizedBox(height: AppSpacing.md),
          AppButton(
            key: const ValueKey('glucose-overview-import'),
            label: l10n.glucoseOverviewImportCsv,
            icon: Icons.upload_file_rounded,
            useGradient: true,
            onPressed: () =>
                context.push(AppRoutes.devicesGlucoseInsightsImport),
          ),
          const SizedBox(height: AppSpacing.sm),
          AppButton(
            key: const ValueKey('glucose-overview-connect'),
            label: l10n.glucoseOverviewConnectNightscout,
            icon: Icons.link_rounded,
            variant: AppButtonVariant.secondary,
            onPressed: () =>
                context.push(AppRoutes.devicesGlucoseInsightsSources),
          ),
        ],
      ),
    );
  }
}

// The newest stored CGM value when no Nightscout connection is active (an
// import, or data kept after a disconnect). Never presented as live.
class _StoredLatestCard extends ConsumerWidget {
  const _StoredLatestCard();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final history = ref.watch(glucoseHistoryControllerProvider).asData?.value;
    final latest = history?.latest;
    if (latest == null) {
      return const SizedBox.shrink();
    }
    final provider = history!.latestProvider ?? GlucoseDataProvider.other;
    return MealCard(
      key: const ValueKey('glucose-overview-latest'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.glucoseOverviewLatestTitle, style: mealTitleStyle(context)),
          const SizedBox(height: AppSpacing.xs),
          Text(
            l10n.glucoseValueMgDl(formatMgDl(latest.value, l10n.localeName)),
            key: const ValueKey('glucose-overview-latest-value'),
            // Muted: a stored value, never presented as live.
            style: AppTextStyles.metricL.copyWith(
              color: AppColors.textSecondary,
            ),
          ),
          Text(
            l10n.glucoseOverviewLatestMeasured(
              intl.DateFormat.yMMMd(
                l10n.localeName,
              ).add_jm().format(latest.recordedAt.toLocal()),
            ),
            key: const ValueKey('glucose-overview-latest-time'),
            style: mealBodyStyle(context),
          ),
          Text(
            l10n.glucoseOverviewLatestSource(providerLabel(provider, l10n)),
            style: mealCaptionStyle(context),
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(
            l10n.glucoseOverviewLatestStored,
            key: const ValueKey('glucose-overview-latest-stored'),
            style: mealCaptionStyle(context),
          ),
        ],
      ),
    );
  }
}

// The same suggestion and question as on Meals (one shared state), at most
// one of each.
class _OverviewPrompts extends ConsumerWidget {
  const _OverviewPrompts();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final state = ref.watch(mealPromptsProvider).asData?.value;
    final prompts = state?.prompts;
    if (state == null || !state.available || prompts == null) {
      return const SizedBox.shrink();
    }
    final suggestion = prompts.suggestions.isEmpty
        ? null
        : prompts.suggestions.first;
    final question = prompts.question;
    if (suggestion == null && question == null) {
      return const SizedBox.shrink();
    }
    return Column(
      key: const ValueKey('glucose-overview-prompts'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const SizedBox(height: AppSpacing.lg),
        AppSectionHeader(title: l10n.glucoseOverviewMealsTitle),
        if (suggestion != null) ...[
          const SizedBox(height: AppSpacing.sm),
          MealSuggestionCard(
            suggestion: suggestion,
            more: prompts.suggestions.length - 1,
          ),
        ],
        if (question != null) ...[
          const SizedBox(height: AppSpacing.sm),
          MealQuestionCard(question: question),
        ],
        const SizedBox(height: AppSpacing.sm),
        Align(
          alignment: AlignmentDirectional.centerStart,
          child: AppButton(
            key: const ValueKey('glucose-overview-open-meals'),
            label: l10n.glucoseOverviewOpenMeals,
            icon: Icons.restaurant_outlined,
            variant: AppButtonVariant.soft,
            dense: true,
            expand: false,
            onPressed: () => ref
                .read(glucoseInsightsTabProvider.notifier)
                .select(GlucoseInsightsTab.meals),
          ),
        ),
      ],
    );
  }
}

// At most three findings, each with its period and evidence, each opening
// its supporting details. Uses the same typed results as Trends and the
// comparison screen; nothing is computed here. A meal highlight is not shown
// on Overview: finding one would need a comparison per meal (see Meals).
class GlucoseHighlights extends ConsumerWidget {
  const GlucoseHighlights({super.key});

  // The automatic comparison the change highlight uses.
  static GlucoseComparisonRequest request(String zone) =>
      GlucoseComparisonRequest(days: comparisonDefaultDays, timeZone: zone);

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final zone = ref.watch(glucoseZoneProvider).asData?.value;
    final comparison = zone == null
        ? null
        : ref.watch(glucoseComparisonProvider(request(zone)));
    final analytics = ref.watch(glucoseAnalyticsControllerProvider);
    final trends = analytics.asData?.value;
    final pattern = trends?.data?.patterns.firstOrNull;
    // A recompute (or a failed one) keeps the change already shown.
    final change = comparison?.value;
    final showChange = change != null && change.compared && _notable(change);
    final loading =
        (comparison == null ||
            (comparison.isLoading && !comparison.hasValue)) ||
        analytics.isLoading ||
        (trends?.loading ?? false);

    final cards = <Widget>[
      if (pattern != null && pattern.low)
        _PatternHighlight(pattern: pattern, data: trends!.data!),
      if (showChange) _ChangeHighlight(comparison: change),
      if (pattern != null && !pattern.low)
        _PatternHighlight(pattern: pattern, data: trends!.data!),
    ].take(3).toList();

    return Column(
      key: const ValueKey('glucose-highlights'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(title: l10n.glucoseHighlightsTitle),
        const SizedBox(height: 10),
        if (cards.isEmpty)
          MealCard(
            key: ValueKey(
              loading
                  ? 'glucose-highlights-loading'
                  : 'glucose-highlights-empty',
            ),
            child: loading
                ? const AppSkeleton.line(width: double.infinity)
                : Text(
                    l10n.glucoseHighlightsEmpty,
                    style: mealBodyStyle(context),
                  ),
          )
        else
          for (final (index, card) in cards.indexed) ...[
            if (index > 0) const SizedBox(height: AppSpacing.sm),
            card,
          ],
      ],
    );
  }

  // A period change is a highlight when time in range moved, or lows rose.
  static bool _notable(GlucoseComparison comparison) => comparison.notes.any(
    (n) =>
        n.code == 'TIR_ROSE' ||
        n.code == 'TIR_FELL' ||
        n.code == 'TBR_ROSE' ||
        n.code == 'VERY_LOW_ROSE',
  );
}

class _ChangeHighlight extends ConsumerWidget {
  const _ChangeHighlight({required this.comparison});

  final GlucoseComparison comparison;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final f = ComparisonFormat(l10n);
    final sentences = [
      for (final note in comparison.changes)
        if (note.code != 'TIR_SIMILAR' && note.code != 'TBR_FELL')
          ?comparisonNoteText(note, f),
    ];
    final sources = ref.watch(glucoseSourcesProvider).asData?.value.sources;
    return _HighlightCard(
      key: const ValueKey('glucose-highlight-change'),
      icon: Icons.compare_arrows_rounded,
      title: l10n.glucoseHighlightChangeTitle(comparison.days),
      lines: sentences,
      captions: [
        l10n.glucoseHighlightPeriods(
          f.range(comparison.a.startDate, comparison.a.endDate),
          f.range(comparison.b.startDate, comparison.b.endDate),
        ),
        if (comparison.provider case final provider?)
          l10n.glucoseOverviewLatestSource(
            comparisonSourceLabel(
              provider,
              comparison.sourceId,
              sources ?? const [],
              l10n,
            ),
          ),
        if (comparison.limited) l10n.glucoseHighlightLimited,
      ],
      onTap: () {
        ref
            .read(comparisonSelectionProvider.notifier)
            .useContext(days: comparison.days, source: 'AUTO');
        context.push(AppRoutes.devicesGlucoseInsightsCompare);
      },
    );
  }
}

class _PatternHighlight extends ConsumerWidget {
  const _PatternHighlight({required this.pattern, required this.data});

  final GlucosePatternFinding pattern;
  final GlucoseAnalytics data;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final f = ComparisonFormat(l10n);
    final start = hourLabel(pattern.startHour);
    final end = hourLabel(pattern.endHour);
    return _HighlightCard(
      key: ValueKey(
        'glucose-highlight-pattern-${pattern.low ? 'low' : 'high'}',
      ),
      icon: Icons.schedule_rounded,
      title: l10n.glucoseHighlightPatternTitle,
      lines: [
        pattern.low
            ? l10n.glucoseAnalyticsPatternLow(
                start,
                end,
                pattern.affectedDays,
                pattern.eligibleDays,
              )
            : l10n.glucoseAnalyticsPatternHigh(
                start,
                end,
                pattern.affectedDays,
                pattern.eligibleDays,
              ),
      ],
      captions: [
        l10n.glucoseHighlightPatternPeriod(
          f.range(data.startDate, data.endDate),
        ),
        if (data.provider case final provider?)
          l10n.glucoseOverviewLatestSource(providerLabel(provider, l10n)),
      ],
      onTap: () => ref
          .read(glucoseInsightsTabProvider.notifier)
          .select(GlucoseInsightsTab.trends),
    );
  }
}

class _HighlightCard extends StatelessWidget {
  const _HighlightCard({
    required this.icon,
    required this.title,
    required this.lines,
    required this.captions,
    required this.onTap,
    super.key,
  });

  final IconData icon;
  final String title;
  final List<String> lines;
  final List<String> captions;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return SizedBox(
      width: double.infinity,
      child: AppCard(
        onTap: onTap,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                AppIconTile(icon: icon, size: 36, iconSize: 18),
                const SizedBox(width: AppSpacing.sm),
                Expanded(child: Text(title, style: AppTextStyles.itemTitle)),
              ],
            ),
            const SizedBox(height: AppSpacing.sm),
            for (final line in lines) Text(line, style: AppTextStyles.body),
            const SizedBox(height: AppSpacing.xs),
            for (final caption in captions)
              Text(caption, style: AppTextStyles.caption),
            Align(
              alignment: AlignmentDirectional.centerEnd,
              child: Padding(
                padding: const EdgeInsets.only(top: AppSpacing.xs),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      l10n.glucoseHighlightDetails,
                      style: AppTextStyles.label.copyWith(
                        color: AppColors.brand,
                      ),
                    ),
                    const Icon(
                      Icons.chevron_right_rounded,
                      size: 18,
                      color: AppColors.brand,
                    ),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
