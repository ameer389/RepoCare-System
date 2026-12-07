import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_list_group.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../providers/glucose_meal_providers.dart';
import 'glucose_meals_section.dart';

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
      return AppInfoNote(
        key: const ValueKey('glucose-meals-unavailable'),
        text: l10n.glucoseMealsUnavailable,
      );
    }
    final logs = ref.watch(mealLogsProvider);
    return Column(
      key: const ValueKey('glucose-meals-tab'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const GlucoseMealsSection(),
        const SizedBox(height: AppSpacing.lg),
        AppSectionHeader(title: l10n.glucoseMealsRecentTitle),
        const SizedBox(height: 10),
        logs.when(
          loading: () =>
              const AppSkeleton.box(width: double.infinity, height: 120),
          error: (_, _) => MealCard(
            key: const ValueKey('glucose-meals-recent-failed'),
            child: AppErrorState(
              title: l10n.mealsHistoryFailed,
              retryLabel: l10n.mealsRetry,
              onRetry: () => ref.invalidate(mealLogsProvider),
              expand: false,
              dense: true,
            ),
          ),
          data: (items) => items.isEmpty
              ? MealCard(
                  key: const ValueKey('glucose-meals-recent'),
                  child: AppEmptyState(
                    title: l10n.mealsHistoryEmpty,
                    icon: Icons.restaurant_outlined,
                    expand: false,
                    dense: true,
                  ),
                )
              : AppListGroup(
                  key: const ValueKey('glucose-meals-recent'),
                  children: [
                    for (final log in items.take(_recentLogs))
                      MealLogRow(
                        key: ValueKey('glucose-meals-recent-${log.logId}'),
                        log: log,
                      ),
                  ],
                ),
        ),
        const SizedBox(height: AppSpacing.sm),
        Align(
          alignment: AlignmentDirectional.centerStart,
          child: AppButton(
            key: const ValueKey('glucose-meals-all'),
            label: l10n.glucoseMealsAllAndSettings,
            icon: Icons.tune_rounded,
            variant: AppButtonVariant.soft,
            dense: true,
            expand: false,
            onPressed: () => context.push(AppRoutes.devicesGlucoseMeals),
          ),
        ),
      ],
    );
  }
}
