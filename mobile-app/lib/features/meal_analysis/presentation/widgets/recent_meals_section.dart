import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/utils/date_grouping.dart';
import '../../../../core/utils/recency_labels.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_empty_state.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_list_group.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import 'recent_meal_row.dart';

/// "Recent meals", grouped Today · Yesterday · Previous 7 days · by month,
/// with its loading, error (retry) and empty states. [history] is null when
/// nobody is signed in.
class RecentMealsSection extends StatelessWidget {
  const RecentMealsSection({
    required this.history,
    required this.onRetry,
    required this.now,
    super.key,
  });

  final AsyncValue<List<MealAnalysis>>? history;
  final VoidCallback onRetry;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = this.history;

    final Widget body;
    if (history == null) {
      body = AppCard(
        child: AppEmptyState(
          dense: true,
          icon: Icons.lock_outline_rounded,
          title: l10n.mealLoginRequired,
        ),
      );
    } else {
      body = history.when(
        // A failed background refresh keeps the meals already shown.
        skipError: true,
        loading: () => const _RecentMealsSkeleton(),
        error: (_, _) => AppErrorState(
          key: const ValueKey('recent-meals-error'),
          title: l10n.mealHistoryError,
          icon: Icons.cloud_off_rounded,
          retryKey: const ValueKey('recent-meals-retry'),
          onRetry: onRetry,
        ),
        data: (meals) => meals.isEmpty
            ? AppCard(
                key: const ValueKey('recent-meals-empty'),
                child: AppEmptyState(
                  dense: true,
                  icon: Icons.restaurant_rounded,
                  iconColor: AppColors.normalText,
                  iconTint: AppColors.normalTint,
                  title: l10n.mealNoHistory,
                  message: l10n.mealNoHistoryHint,
                ),
              )
            : _GroupedMeals(meals: meals, now: now),
      );
    }

    return Column(
      key: const ValueKey('recent-meals-section'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppSectionHeader(title: l10n.mealRecent),
        const SizedBox(height: 8),
        body,
      ],
    );
  }
}

class _GroupedMeals extends StatelessWidget {
  const _GroupedMeals({required this.meals, required this.now});

  final List<MealAnalysis> meals;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final groups = groupByRecency(
      meals,
      (MealAnalysis meal) => meal.createdAt,
      now: now,
    );
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (var i = 0; i < groups.length; i++) ...[
          if (i > 0) const SizedBox(height: 14),
          Semantics(
            header: true,
            child: Text(
              recencyGroupTitle(groups[i], l10n),
              key: ValueKey('recent-meals-group-${recencyGroupId(groups[i])}'),
              style: AppTextStyles.label.copyWith(
                color: AppColors.textSecondary,
              ),
            ),
          ),
          const SizedBox(height: 6),
          AppListGroup(
            children: [
              for (final meal in groups[i].items)
                RecentMealRow(meal: meal, now: now),
            ],
          ),
        ],
      ],
    );
  }
}

class _RecentMealsSkeleton extends StatelessWidget {
  const _RecentMealsSkeleton();

  @override
  Widget build(BuildContext context) {
    return AppListGroup(
      key: const ValueKey('recent-meals-loading'),
      children: [
        for (var i = 0; i < 3; i++)
          const Padding(
            padding: EdgeInsets.symmetric(horizontal: 16, vertical: 12),
            child: Row(
              children: [
                AppSkeleton.box(width: 40, height: 40, radius: AppRadius.sm),
                SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      FractionallySizedBox(
                        widthFactor: 0.5,
                        child: AppSkeleton.line(height: 13),
                      ),
                      SizedBox(height: 8),
                      AppSkeleton.line(width: 60, height: 10),
                    ],
                  ),
                ),
                SizedBox(width: 12),
                AppSkeleton.line(width: 56, height: 12),
              ],
            ),
          ),
      ],
    );
  }
}
