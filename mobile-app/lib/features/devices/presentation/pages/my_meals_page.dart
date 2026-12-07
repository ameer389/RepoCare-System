import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_list_group.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../providers/glucose_meal_providers.dart';
import '../widgets/device_detail_frame.dart';
import '../widgets/glucose_meals_section.dart' show MealCard, MealLogRow;
import '../widgets/meal_formatting.dart';

// Personal meal history (last 30 days) and the meal prompt setting.
class MyMealsPage extends ConsumerWidget {
  const MyMealsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final logs = ref.watch(mealLogsProvider);
    final prompts = ref.watch(mealPromptsProvider).asData?.value;
    final enabled = prompts?.prompts?.enabled ?? true;

    return DeviceDetailFrame(
      title: l10n.mealsMyMeals,
      listKey: const ValueKey('my-meals'),
      fallbackRoute: AppRoutes.devicesGlucoseInsights,
      onRefresh: () async {
        refreshMealDataFromWidget(ref);
        await ref.read(mealLogsProvider.future).catchError((Object _) {
          return const <Never>[];
        });
      },
      actionBar: DeviceActionBar(
        children: [
          AppButton(
            key: const ValueKey('my-meals-log'),
            label: l10n.mealsLogMeal,
            icon: Icons.add_rounded,
            useGradient: true,
            onPressed: () => context.push(AppRoutes.devicesGlucoseMealsLog),
          ),
        ],
      ),
      children: [
        if (prompts?.available ?? false) ...[
          MealCard(
            // Own Material: the tile's ink must not be hidden by the card
            // colour.
            child: Material(
              type: MaterialType.transparency,
              child: SwitchListTile(
                key: const ValueKey('my-meals-prompts'),
                contentPadding: EdgeInsets.zero,
                activeTrackColor: AppColors.brand,
                value: enabled,
                title: Text(
                  l10n.mealsPromptsSetting,
                  style: mealTitleStyle(context),
                ),
                subtitle: Text(
                  l10n.mealsPromptsSettingNote,
                  style: mealCaptionStyle(context),
                ),
                onChanged: (value) => unawaited(
                  ref
                      .read(mealPromptsProvider.notifier)
                      .setEnabled(value)
                      .catchError((Object _) {}),
                ),
              ),
            ),
          ),
          const SizedBox(height: AppSpacing.lg),
        ],
        logs.when(
          loading: () =>
              const AppSkeleton.box(width: double.infinity, height: 160),
          error: (_, _) => MealCard(
            key: const ValueKey('my-meals-failed'),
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
                  key: const ValueKey('my-meals-empty'),
                  child: AppEmptyState(
                    title: l10n.mealsHistoryEmpty,
                    icon: Icons.restaurant_outlined,
                    expand: false,
                    dense: true,
                  ),
                )
              : AppListGroup(
                  children: [
                    for (final log in items)
                      MealLogRow(
                        key: ValueKey('my-meals-log-${log.logId}'),
                        log: log,
                      ),
                  ],
                ),
        ),
      ],
    );
  }
}
