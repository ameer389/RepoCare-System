import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../providers/glucose_meal_providers.dart';
import 'glucose_meals_section.dart';
import 'meal_formatting.dart';

// How many recent logs the Meals view lists; My meals has the full history.
const _recentLogs = 5;

// Meals: Log meal (works without Nightscout or CGM data), the shared
// suggestion and question, recent logs opening their detail, and the way to
// the full history and the prompt setting.
class GlucoseMealsTab extends ConsumerWidget {
  const GlucoseMealsTab({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final prompts = ref.watch(mealPromptsProvider);
    final state = prompts.asData?.value;
    if (state != null && !state.available) {
      return MealCard(
        key: const ValueKey('glucose-meals-unavailable'),
        child: Text(
          l10n.glucoseMealsUnavailable,
          style: mealBodyStyle(context),
        ),
      );
    }
    final logs = ref.watch(mealLogsProvider);
    return Column(
      key: const ValueKey('glucose-meals-tab'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const GlucoseMealsSection(),
        const SizedBox(height: AppSpacing.lg),
        Text(
          l10n.glucoseMealsRecentTitle,
          style: Theme.of(context).textTheme.titleMedium?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        logs.when(
          loading: () =>
              const MealCard(child: Center(child: CircularProgressIndicator())),
          error: (_, _) => MealCard(
            key: const ValueKey('glucose-meals-recent-failed'),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(l10n.mealsHistoryFailed, style: mealBodyStyle(context)),
                TextButton(
                  onPressed: () => ref.invalidate(mealLogsProvider),
                  child: Text(l10n.mealsRetry),
                ),
              ],
            ),
          ),
          data: (items) => MealCard(
            key: const ValueKey('glucose-meals-recent'),
            child: items.isEmpty
                ? Text(l10n.mealsHistoryEmpty, style: mealBodyStyle(context))
                : Material(
                    type: MaterialType.transparency,
                    child: Column(
                      children: [
                        for (final log in items.take(_recentLogs))
                          ListTile(
                            key: ValueKey('glucose-meals-recent-${log.logId}'),
                            contentPadding: EdgeInsets.zero,
                            title: Text(
                              log.mealName ?? l10n.mealsUnnamed,
                              style: mealBodyStyle(context),
                            ),
                            subtitle: Text(
                              [
                                formatDateTime(log.eatenAt, l10n),
                                log.carbsGrams == null
                                    ? l10n.mealsCarbsNotRecorded
                                    : formatGrams(log.carbsGrams!, l10n),
                              ].join(' · '),
                              style: mealCaptionStyle(context),
                            ),
                            trailing: const Icon(Icons.chevron_right_rounded),
                            onTap: () => context.push(
                              AppRoutes.devicesGlucoseMealDetail(log.logId),
                            ),
                          ),
                      ],
                    ),
                  ),
          ),
        ),
        Align(
          alignment: AlignmentDirectional.centerStart,
          child: TextButton.icon(
            key: const ValueKey('glucose-meals-all'),
            onPressed: () => context.push(AppRoutes.devicesGlucoseMeals),
            icon: const Icon(Icons.tune_rounded),
            label: Text(l10n.glucoseMealsAllAndSettings),
          ),
        ),
      ],
    );
  }
}
