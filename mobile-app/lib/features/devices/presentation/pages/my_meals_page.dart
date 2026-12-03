import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../providers/glucose_meal_providers.dart';
import '../widgets/glucose_meals_section.dart' show MealCard;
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

    return Scaffold(
      appBar: AppBar(title: Text(l10n.mealsMyMeals)),
      floatingActionButton: FloatingActionButton.extended(
        key: const ValueKey('my-meals-log'),
        onPressed: () => context.push(AppRoutes.devicesGlucoseMealsLog),
        icon: const Icon(Icons.add_rounded),
        label: Text(l10n.mealsLogMeal),
      ),
      body: SafeArea(
        child: RefreshIndicator(
          onRefresh: () async {
            refreshMealDataFromWidget(ref);
            await ref.read(mealLogsProvider.future).catchError((Object _) {
              return const <Never>[];
            });
          },
          child: ListView(
            key: const ValueKey('my-meals'),
            padding: const EdgeInsets.all(AppSpacing.md),
            children: [
              if (prompts?.available ?? false)
                MealCard(
                  // Own Material: the tile's ink must not be hidden by the
                  // card colour.
                  child: Material(
                    type: MaterialType.transparency,
                    child: SwitchListTile(
                      key: const ValueKey('my-meals-prompts'),
                      contentPadding: EdgeInsets.zero,
                      value: enabled,
                      title: Text(
                        l10n.mealsPromptsSetting,
                        style: mealBodyStyle(context),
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
              const SizedBox(height: AppSpacing.md),
              ...logs.when(
                loading: () => [
                  const Padding(
                    padding: EdgeInsets.all(AppSpacing.lg),
                    child: Center(child: CircularProgressIndicator()),
                  ),
                ],
                error: (_, _) => [
                  Text(
                    l10n.mealsHistoryFailed,
                    key: const ValueKey('my-meals-failed'),
                    style: mealBodyStyle(context),
                  ),
                  TextButton(
                    onPressed: () => ref.invalidate(mealLogsProvider),
                    child: Text(l10n.mealsRetry),
                  ),
                ],
                data: (items) => items.isEmpty
                    ? [
                        Text(
                          l10n.mealsHistoryEmpty,
                          key: const ValueKey('my-meals-empty'),
                          style: mealBodyStyle(context),
                        ),
                      ]
                    : [
                        for (final log in items)
                          Card(
                            key: ValueKey('my-meals-log-${log.logId}'),
                            child: ListTile(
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
                          ),
                      ],
              ),
              const SizedBox(height: 80),
            ],
          ),
        ),
      ),
    );
  }
}
