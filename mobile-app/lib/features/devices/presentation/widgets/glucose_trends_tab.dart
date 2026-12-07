import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../l10n/app_localizations.dart';
import '../providers/glucose_data_providers.dart';
import 'glucose_analytics_section.dart';
import 'glucose_meals_section.dart' show MealCard;
import 'meal_formatting.dart';

// Trends: the deterministic analytics of 7, 14 or 30 days (metrics, ranges,
// daily and hourly summaries, patterns, the previous period and treatment
// context) and the way to a focused comparison of two periods.
class GlucoseTrendsTab extends ConsumerWidget {
  const GlucoseTrendsTab({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final sources = ref.watch(glucoseSourcesProvider).asData?.value;
    if (sources != null && !sources.hasData) {
      return AppInfoNote(
        key: const ValueKey('glucose-trends-no-data'),
        text: l10n.glucoseTrendsNoData,
        icon: Icons.insights_rounded,
      );
    }
    return Column(
      key: const ValueKey('glucose-trends'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        MealCard(
          key: const ValueKey('glucose-compare-entry'),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                l10n.glucoseCompareActionBody,
                style: mealBodyStyle(context),
              ),
              const SizedBox(height: AppSpacing.md),
              AppButton(
                key: const ValueKey('glucose-compare-open'),
                label: l10n.glucoseCompareTitle,
                icon: Icons.compare_arrows_rounded,
                variant: AppButtonVariant.secondary,
                onPressed: () {
                  // Keep the period length and source chosen on Trends.
                  final trends = ref
                      .read(glucoseAnalyticsControllerProvider)
                      .asData
                      ?.value;
                  ref
                      .read(comparisonSelectionProvider.notifier)
                      .useContext(
                        days: trends?.days ?? 7,
                        source: trends?.source ?? 'AUTO',
                      );
                  context.push(AppRoutes.devicesGlucoseInsightsCompare);
                },
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        const GlucoseAnalyticsSection(),
      ],
    );
  }
}
