import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_meal_models.dart';
import '../providers/glucose_meal_providers.dart';
import '../providers/nightscout_providers.dart';
import 'meal_context_sheet.dart';
import 'meal_formatting.dart';

// The meal entry point on Glucose Insights: Log Meal and My Meals, at most one
// suggestion from a recent recorded carbohydrate entry, and at most one
// retrospective question. Prompts are shown only inside the app; nothing is
// delivered while the app is closed. Hidden when the feature is off.
class GlucoseMealsSection extends ConsumerWidget {
  const GlucoseMealsSection({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final async = ref.watch(mealPromptsProvider);
    final state = async.asData?.value;
    if (state != null && !state.available) {
      return const SizedBox.shrink();
    }
    final prompts = state?.prompts;
    final suggestion = prompts?.suggestions.isNotEmpty ?? false
        ? prompts!.suggestions.first
        : null;
    final question = prompts?.question;

    return Column(
      key: const ValueKey('glucose-meals'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          l10n.mealsTitle,
          style: Theme.of(context).textTheme.titleMedium?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        Row(
          children: [
            Expanded(
              child: FilledButton.icon(
                key: const ValueKey('meals-log'),
                onPressed: () => context.push(AppRoutes.devicesGlucoseMealsLog),
                icon: const Icon(Icons.add_rounded),
                label: Text(l10n.mealsLogMeal),
              ),
            ),
            const SizedBox(width: AppSpacing.sm),
            Expanded(
              child: OutlinedButton.icon(
                key: const ValueKey('meals-my-meals'),
                onPressed: () => context.push(AppRoutes.devicesGlucoseMeals),
                icon: const Icon(Icons.restaurant_menu_rounded),
                label: Text(l10n.mealsMyMeals),
              ),
            ),
          ],
        ),
        if (async.hasError) ...[
          const SizedBox(height: AppSpacing.sm),
          Text(
            l10n.mealsPromptsFailed,
            key: const ValueKey('meals-prompts-failed'),
            style: mealCaptionStyle(context),
          ),
        ],
        if (suggestion != null) ...[
          const SizedBox(height: AppSpacing.sm),
          MealSuggestionCard(
            suggestion: suggestion,
            more: prompts!.suggestions.length - 1,
          ),
        ],
        if (question != null) ...[
          const SizedBox(height: AppSpacing.sm),
          MealQuestionCard(question: question),
        ],
      ],
    );
  }
}

class MealSuggestionCard extends ConsumerStatefulWidget {
  const MealSuggestionCard({
    required this.suggestion,
    this.more = 0,
    super.key,
  });

  final MealSuggestion suggestion;
  final int more;

  @override
  ConsumerState<MealSuggestionCard> createState() => _MealSuggestionCardState();
}

class _MealSuggestionCardState extends ConsumerState<MealSuggestionCard> {
  bool _busy = false;
  bool _failed = false;

  Future<void> _run(Future<void> Function() action) async {
    setState(() {
      _busy = true;
      _failed = false;
    });
    try {
      await action();
    } on MealException {
      if (mounted) {
        setState(() => _failed = true);
      }
    } finally {
      if (mounted) {
        setState(() => _busy = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final suggestion = widget.suggestion;
    final controller = ref.read(mealPromptsProvider.notifier);
    final now = ref.read(nightscoutClockProvider)().toUtc();
    final candidate = suggestion.linkCandidate;
    return MealCard(
      key: const ValueKey('meals-suggestion'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.mealsSuggestionTitle(
              formatGrams(suggestion.carbsGrams, l10n),
              formatAgo(suggestion.eventAt, now, l10n),
            ),
            style: mealBodyStyle(context),
          ),
          const SizedBox(height: AppSpacing.xs),
          Text(l10n.mealsSuggestionNote, style: mealCaptionStyle(context)),
          if (candidate != null) ...[
            const SizedBox(height: AppSpacing.sm),
            Text(
              l10n.mealsSuggestionLinkQuestion(
                candidate.mealName ?? l10n.mealsUnnamed,
                formatClock(candidate.eatenAt, l10n),
              ),
              style: mealBodyStyle(context),
            ),
            const SizedBox(height: AppSpacing.xs),
            OutlinedButton(
              key: const ValueKey('meals-suggestion-link'),
              onPressed: _busy
                  ? null
                  : () => _run(
                      () => controller.link(suggestion, candidate.logId),
                    ),
              child: Text(l10n.mealsSuggestionLink),
            ),
          ],
          const SizedBox(height: AppSpacing.sm),
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.xs,
            children: [
              FilledButton(
                key: const ValueKey('meals-suggestion-confirm'),
                onPressed: _busy
                    ? null
                    : () => context.push(
                        AppRoutes.devicesGlucoseMealsLog,
                        extra: suggestion,
                      ),
                child: Text(l10n.mealsSuggestionWhatDidYouEat),
              ),
              TextButton(
                key: const ValueKey('meals-suggestion-not-meal'),
                onPressed: _busy
                    ? null
                    : () => _run(
                        () => controller.decide(suggestion, 'NOT_A_MEAL'),
                      ),
                child: Text(l10n.mealsSuggestionNotAMeal),
              ),
              TextButton(
                key: const ValueKey('meals-suggestion-skip'),
                onPressed: _busy
                    ? null
                    : () =>
                          _run(() => controller.decide(suggestion, 'SKIPPED')),
                child: Text(l10n.mealsSkip),
              ),
            ],
          ),
          if (widget.more > 0)
            Text(
              l10n.mealsSuggestionMore(widget.more),
              style: mealCaptionStyle(context),
            ),
          if (_failed)
            Text(
              l10n.mealsActionFailed,
              key: const ValueKey('meals-suggestion-failed'),
              style: mealCaptionStyle(
                context,
              )?.copyWith(color: AppColors.error),
            ),
        ],
      ),
    );
  }
}

class MealQuestionCard extends ConsumerWidget {
  const MealQuestionCard({required this.question, super.key});

  final MealQuestion question;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final name = question.mealName ?? l10n.mealsUnnamed;
    final from = formatClock(question.from, l10n);
    final to = formatClock(question.to, l10n);
    return MealCard(
      key: const ValueKey('meals-question'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            question.high
                ? l10n.mealsQuestionHigh(name, from, to)
                : l10n.mealsQuestionLow(name, from, to),
            style: mealBodyStyle(context),
          ),
          const SizedBox(height: AppSpacing.sm),
          Wrap(
            spacing: AppSpacing.sm,
            children: [
              FilledButton(
                key: const ValueKey('meals-question-answer'),
                onPressed: () => unawaited(
                  showMealContextSheet(
                    context,
                    logId: question.logId,
                    viaQuestion: true,
                  ),
                ),
                child: Text(l10n.mealsQuestionAnswer),
              ),
              TextButton(
                key: const ValueKey('meals-question-skip'),
                onPressed: () => unawaited(
                  ref
                      .read(mealPromptsProvider.notifier)
                      .skipQuestion(question.logId)
                      .catchError((Object _) {}),
                ),
                child: Text(l10n.mealsSkip),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class MealCard extends StatelessWidget {
  const MealCard({required this.child, super.key});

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
