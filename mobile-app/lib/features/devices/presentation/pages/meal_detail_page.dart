import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_confirm_dialog.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_skeleton.dart';
import '../../../../core/widgets/app_text_field.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_meal_models.dart';
import '../providers/glucose_meal_providers.dart';
import '../widgets/device_detail_frame.dart';
import '../widgets/glucose_meals_section.dart' show MealCard, MealQuestionCard;
import '../widgets/meal_context_sheet.dart';
import '../widgets/meal_curve_chart.dart';
import '../widgets/meal_formatting.dart';

// One meal occurrence: what was recorded, what was observed in the four
// hours after it (with gaps, pending values and overlaps shown as such), the
// user's context, and a comparison with similar occurrences of the same meal.
class MealDetailPage extends ConsumerWidget {
  const MealDetailPage({required this.logId, super.key});

  final String logId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final async = ref.watch(mealResponseProvider(logId));
    final response = async.asData?.value;

    return DeviceDetailFrame(
      title: response?.log.mealName ?? l10n.mealsDetailTitle,
      fallbackRoute: AppRoutes.devicesGlucoseMeals,
      headerTrailing: response == null
          ? null
          : PopupMenuButton<String>(
              key: const ValueKey('meal-detail-menu'),
              tooltip: MaterialLocalizations.of(context).showMenuTooltip,
              onSelected: (value) =>
                  unawaited(_menu(context, ref, value, response.log, l10n)),
              itemBuilder: (_) => [
                PopupMenuItem(value: 'edit', child: Text(l10n.mealsEditLog)),
                PopupMenuItem(
                  value: 'rename',
                  child: Text(l10n.mealsRenameMeal),
                ),
                PopupMenuItem(
                  value: 'delete',
                  child: Text(l10n.mealsDeleteLog),
                ),
              ],
              child: const _HeaderMenuIcon(),
            ),
      onRefresh: () async {
        refreshMealDataFromWidget(ref, logId: logId);
        await ref
            .read(mealResponseProvider(logId).future)
            .catchError((Object _) => response!);
      },
      children: [
        async.when(
          loading: () => const Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              AppSkeleton.box(width: double.infinity, height: 120),
              SizedBox(height: AppSpacing.md),
              AppSkeleton.box(width: double.infinity, height: 200),
            ],
          ),
          error: (error, _) => MealCard(
            child: AppErrorState(
              key: const ValueKey('meal-detail-failed'),
              title:
                  error is MealException && error.kind == MealErrorKind.notFound
                  ? l10n.mealsLogNotFound
                  : l10n.mealsResponseFailed,
              retryLabel: l10n.mealsRetry,
              onRetry: () => ref.invalidate(mealResponseProvider(logId)),
              expand: false,
              dense: true,
            ),
          ),
          data: (data) => _Detail(response: data),
        ),
      ],
    );
  }

  Future<void> _menu(
    BuildContext context,
    WidgetRef ref,
    String action,
    MealLogItem log,
    AppLocalizations l10n,
  ) async {
    final repository = ref.read(glucoseMealsRepositoryProvider);
    final messenger = ScaffoldMessenger.of(context);
    try {
      switch (action) {
        case 'delete':
          final confirmed = await showAppConfirmDialog(
            context,
            title: l10n.mealsDeleteLog,
            message: l10n.mealsDeleteConfirm,
            confirmLabel: l10n.mealsDeleteLog,
            cancelLabel: l10n.mealsCancel,
            icon: Icons.delete_outline_rounded,
            destructive: true,
            confirmKey: const ValueKey('meal-delete-confirm'),
          );
          if (confirmed) {
            await repository.deleteLog(log.logId);
            refreshMealDataFromWidget(ref);
            if (context.mounted) {
              context.pop();
            }
          }
        case 'rename':
          final name = await _askText(
            context,
            l10n.mealsRenameMeal,
            log.mealName ?? '',
            60,
            l10n,
          );
          if (name != null && name.trim().isNotEmpty) {
            await repository.updateMeal(log.mealId, name: name.trim());
            refreshMealDataFromWidget(ref, logId: log.logId);
          }
        case 'edit':
          final carbs = await _askText(
            context,
            l10n.mealsCarbsOptional,
            log.carbsGrams == null ? '' : formatMgDl(log.carbsGrams!, l10n),
            6,
            l10n,
            numeric: true,
          );
          if (carbs != null) {
            final value = double.tryParse(carbs.trim().replaceAll(',', '.'));
            await repository.updateLog(
              log.logId,
              carbsGrams: value,
              clearCarbs: carbs.trim().isEmpty,
            );
            refreshMealDataFromWidget(ref, logId: log.logId);
          }
      }
    } on MealException catch (error) {
      messenger.showSnackBar(
        SnackBar(
          content: Text(
            error.kind == MealErrorKind.nameExists
                ? l10n.mealsNameExists
                : l10n.mealsActionFailed,
          ),
        ),
      );
    }
  }

  static Future<String?> _askText(
    BuildContext context,
    String title,
    String initial,
    int maxLength,
    AppLocalizations l10n, {
    bool numeric = false,
  }) {
    final controller = TextEditingController(text: initial);
    return showDialog<String>(
      context: context,
      builder: (dialog) => AlertDialog(
        title: Text(title, style: AppTextStyles.title),
        content: AppTextField(
          key: const ValueKey('meal-edit-field'),
          controller: controller,
          maxLength: maxLength,
          autofocus: true,
          suffixText: numeric ? l10n.mealsGramsUnit : null,
          keyboardType: numeric
              ? const TextInputType.numberWithOptions(decimal: true)
              : TextInputType.text,
          inputFormatters: numeric
              ? [FilteringTextInputFormatter.allow(RegExp(r'[0-9.,]'))]
              : null,
        ),
        actionsPadding: const EdgeInsets.fromLTRB(
          AppSpacing.md,
          0,
          AppSpacing.md,
          AppSpacing.md,
        ),
        actions: [
          Row(
            children: [
              Expanded(
                child: AppButton(
                  label: l10n.mealsCancel,
                  variant: AppButtonVariant.secondary,
                  onPressed: () => Navigator.of(dialog).pop(),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: AppButton(
                  key: const ValueKey('meal-edit-save'),
                  label: l10n.mealsSave,
                  onPressed: () => Navigator.of(dialog).pop(controller.text),
                ),
              ),
            ],
          ),
        ],
      ),
    ).whenComplete(controller.dispose);
  }
}

class _Detail extends ConsumerWidget {
  const _Detail({required this.response});

  final MealResponse response;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final log = response.log;
    final usable = response.usable;
    final full = response.full;
    final contextLine = contextSentence(response, l10n);

    return Column(
      key: const ValueKey('meal-detail'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        MealCard(
          key: const ValueKey('meal-detail-summary'),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                l10n.mealsEatenAt(formatDateTime(log.eatenAt, l10n)),
                style: mealBodyStyle(context),
              ),
              if (log.sourceEventAt != null)
                Text(
                  l10n.mealsRecordedAt(
                    formatDateTime(log.sourceEventAt!, l10n),
                  ),
                  style: mealCaptionStyle(context),
                ),
              Text(
                log.carbsGrams == null
                    ? l10n.mealsCarbsNotRecorded
                    : log.carbsRecorded
                    ? l10n.mealsCarbsRecorded(
                        formatGrams(log.carbsGrams!, l10n),
                      )
                    : l10n.mealsCarbsEntered(
                        formatGrams(log.carbsGrams!, l10n),
                      ),
                key: const ValueKey('meal-detail-carbs'),
                style: mealCaptionStyle(context),
              ),
              const SizedBox(height: AppSpacing.xs),
              Text(
                measurementLabel(response.measurement, l10n),
                key: ValueKey('meal-detail-${response.measurement}'),
                style: mealBodyStyle(context),
              ),
              if (response.provider != null)
                Text(
                  response.provider == 'CARELINK_CSV'
                      ? l10n.mealsSourceImported(
                          providerName(response.provider, l10n),
                        )
                      : l10n.mealsSource(providerName(response.provider, l10n)),
                  key: const ValueKey('meal-detail-source'),
                  style: mealCaptionStyle(context),
                ),
              if (response.excludedSources > 0)
                Text(
                  l10n.mealsOtherSourceNote,
                  style: mealCaptionStyle(context),
                ),
              if (response.sourceEvidence == 'INVALIDATED' ||
                  response.sourceEvidence == 'NOT_FOUND')
                Text(
                  l10n.mealsSourceEvidenceChanged,
                  key: const ValueKey('meal-detail-evidence-changed'),
                  style: mealCaptionStyle(
                    context,
                  )?.copyWith(color: AppColors.error),
                ),
            ],
          ),
        ),
        if (response.curve.length >= 2) ...[
          const SizedBox(height: AppSpacing.md),
          MealCard(
            child: MealCurveChart(
              points: response.curve,
              baseline: response.baseline?.mgDl,
              overlapFromMinutes: response.nextIntakeAt == null
                  ? null
                  : response.nextIntakeAt!.difference(log.eatenAt).inSeconds /
                        60,
              semanticsLabel: l10n.mealsChartLabel,
            ),
          ),
        ],
        const SizedBox(height: AppSpacing.md),
        MealCard(
          key: const ValueKey('meal-detail-insight'),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              for (final sentence in insightSentences(response, l10n))
                Padding(
                  padding: const EdgeInsets.only(bottom: AppSpacing.xs),
                  child: Text(sentence, style: mealBodyStyle(context)),
                ),
              if (contextLine != null)
                Text(
                  contextLine,
                  key: const ValueKey('meal-detail-context'),
                  style: mealCaptionStyle(context),
                ),
            ],
          ),
        ),
        if (response.question != null) ...[
          const SizedBox(height: AppSpacing.md),
          MealQuestionCard(question: response.question!),
        ],
        const SizedBox(height: AppSpacing.md),
        MealCard(
          key: const ValueKey('meal-detail-milestones'),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(l10n.mealsObservedTitle, style: mealTitleStyle(context)),
              if (response.baseline != null)
                Text(
                  l10n.mealsBaseline(
                    formatMgDl(response.baseline!.mgDl, l10n),
                    formatClock(response.baseline!.at, l10n),
                  ),
                  style: mealBodyStyle(context),
                )
              else
                Text(l10n.mealsNoBaseline, style: mealBodyStyle(context)),
              for (final milestone in response.milestones)
                Padding(
                  key: ValueKey('meal-milestone-${milestone.hour}'),
                  padding: const EdgeInsets.only(top: AppSpacing.xs),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      SizedBox(
                        width: 48,
                        child: Text(
                          l10n.mealsHourLabel(milestone.hour),
                          style: mealBodyStyle(context),
                        ),
                      ),
                      Expanded(
                        child: Text(
                          milestone.sample == null
                              ? exclusionLabel(milestone.exclusion, l10n)
                              : '${l10n.mealsMilestoneValue(formatMgDl(milestone.sample!.mgDl, l10n), milestone.deltaMgDl == null ? '—' : formatSigned(milestone.deltaMgDl!, l10n), formatClock(milestone.sample!.at, l10n))}\n${exclusionLabel(milestone.exclusion, l10n)}',
                          style: mealCaptionStyle(context),
                        ),
                      ),
                    ],
                  ),
                ),
              if (usable != null && usable.peak != null) ...[
                const SizedBox(height: AppSpacing.sm),
                Text(
                  l10n.mealsUsablePeak(
                    usable.minutes.round(),
                    formatMgDl(usable.peak!.mgDl, l10n),
                  ),
                  key: const ValueKey('meal-detail-usable-peak'),
                  style: mealBodyStyle(context),
                ),
              ],
              if (full?.peak != null)
                Text(
                  usable != null
                      ? l10n.mealsFullPeakOverlapping(
                          formatMgDl(full!.peak!.mgDl, l10n),
                        )
                      : l10n.mealsFullPeak(
                          formatMgDl(full!.peak!.mgDl, l10n),
                          full.minutes.round(),
                        ),
                  key: const ValueKey('meal-detail-full-peak'),
                  style: mealCaptionStyle(context),
                ),
            ],
          ),
        ),
        if (response.insulin.isNotEmpty) ...[
          const SizedBox(height: AppSpacing.sm),
          MealCard(
            key: const ValueKey('meal-detail-insulin'),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(l10n.mealsInsulinTitle, style: mealTitleStyle(context)),
                for (final insulin in response.insulin)
                  Text(
                    l10n.mealsInsulinRow(
                      providerName(insulin.provider, l10n),
                      insulin.mealLinkedBoluses,
                      formatUnits(insulin.mealLinkedUnits, l10n),
                      insulin.otherBoluses,
                      formatUnits(insulin.otherUnits, l10n),
                    ),
                    style: mealBodyStyle(context),
                  ),
                Text(l10n.mealsInsulinNote, style: mealCaptionStyle(context)),
              ],
            ),
          ),
        ],
        const SizedBox(height: AppSpacing.md),
        AppButton(
          key: const ValueKey('meal-detail-add-context'),
          label: log.context == null
              ? l10n.mealsAddContext
              : l10n.mealsChangeContext,
          icon: Icons.edit_note_rounded,
          variant: AppButtonVariant.secondary,
          onPressed: () => unawaited(
            showMealContextSheet(
              context,
              logId: log.logId,
              viaQuestion: false,
              around: log.eatenAt,
            ),
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        _Comparison(mealId: log.mealId, logId: log.logId),
        const SizedBox(height: AppSpacing.md),
        AppInfoNote(
          key: const ValueKey('meal-detail-safety'),
          icon: Icons.health_and_safety_outlined,
          text: l10n.mealsSafetyNote,
        ),
      ],
    );
  }
}

class _Comparison extends ConsumerWidget {
  const _Comparison({required this.mealId, required this.logId});

  final String mealId;
  final String logId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final async = ref.watch(mealComparisonProvider((mealId, logId)));
    return MealCard(
      key: const ValueKey('meal-comparison'),
      child: async.when(
        loading: () =>
            const AppSkeleton.box(width: double.infinity, height: 48),
        error: (_, _) =>
            Text(l10n.mealsComparisonFailed, style: mealCaptionStyle(context)),
        data: (comparison) => comparison.outsideHorizon
            ? Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    l10n.mealsComparisonTitle,
                    style: mealTitleStyle(context),
                  ),
                  Text(
                    l10n.mealsComparisonOutsideHorizon,
                    key: const ValueKey('meal-comparison-outside-horizon'),
                    style: mealBodyStyle(context),
                  ),
                ],
              )
            : Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    l10n.mealsComparisonTitle,
                    style: mealTitleStyle(context),
                  ),
                  Text(
                    comparison.similarCarbs &&
                            comparison.carbsFrom != null &&
                            comparison.carbsTo != null
                        ? l10n.mealsComparisonSimilarCarbs(
                            formatMgDl(comparison.carbsFrom!, l10n),
                            formatMgDl(comparison.carbsTo!, l10n),
                            comparison.groupSize,
                          )
                        : l10n.mealsComparisonUnknownCarbs(
                            comparison.groupSize,
                          ),
                    style: mealCaptionStyle(context),
                  ),
                  const SizedBox(height: AppSpacing.xs),
                  if (comparison.status != 'COMPARED')
                    Text(
                      l10n.mealsComparisonInsufficient,
                      key: const ValueKey('meal-comparison-insufficient'),
                      style: mealBodyStyle(context),
                    )
                  else
                    for (final hour in comparison.hours)
                      Text(
                        hour.meanMgDl == null
                            ? l10n.mealsComparisonHourFew(hour.hour, hour.n)
                            : l10n.mealsComparisonHour(
                                hour.hour,
                                formatMgDl(hour.meanMgDl!, l10n),
                                hour.n,
                                hour.excluded,
                              ),
                        key: ValueKey('meal-comparison-hour-${hour.hour}'),
                        style: mealBodyStyle(context),
                      ),
                  const SizedBox(height: AppSpacing.xs),
                  for (final recurrence in comparison.recurrence)
                    if (recurrence.high || recurrence.status == 'RECURRING')
                      Text(
                        recurrenceSentence(recurrence, l10n),
                        key: ValueKey(
                          'meal-recurrence-${recurrence.high ? 'high' : 'low'}',
                        ),
                        style: mealBodyStyle(context),
                      ),
                  Text(
                    l10n.mealsComparisonNote,
                    style: mealCaptionStyle(context),
                  ),
                ],
              ),
      ),
    );
  }
}

// The menu trigger, drawn like the shared square header buttons
// (AppHeaderButton); the PopupMenuButton around it handles the tap.
class _HeaderMenuIcon extends StatelessWidget {
  const _HeaderMenuIcon();

  @override
  Widget build(BuildContext context) {
    return SizedBox.square(
      dimension: AppHeaderButton.size,
      child: DecoratedBox(
        decoration: BoxDecoration(
          color: AppColors.surface,
          borderRadius: BorderRadius.circular(AppHeaderButton.radius),
          border: Border.all(color: AppColors.border),
        ),
        child: const Icon(
          Icons.more_horiz_rounded,
          size: 20,
          color: AppColors.ink,
        ),
      ),
    );
  }
}
