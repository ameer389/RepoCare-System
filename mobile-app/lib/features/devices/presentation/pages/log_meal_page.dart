import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_choice_chip.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../core/widgets/app_text_field.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_meal_models.dart';
import '../providers/glucose_meal_providers.dart';
import '../providers/nightscout_providers.dart';
import '../widgets/device_detail_frame.dart';
import '../widgets/glucose_meals_section.dart' show MealCard;
import '../widgets/meal_formatting.dart';

// Log a meal: choose or create a saved meal, the actual eating time (now by
// default, or the recorded time of a suggestion), and an optional
// carbohydrate amount. Missing carbohydrate stays unknown, never zero.
class LogMealPage extends ConsumerStatefulWidget {
  const LogMealPage({this.suggestion, super.key});

  // A recent recorded carbohydrate entry being confirmed, or null.
  final MealSuggestion? suggestion;

  @override
  ConsumerState<LogMealPage> createState() => _LogMealPageState();
}

class _LogMealPageState extends ConsumerState<LogMealPage> {
  final _search = TextEditingController();
  final _carbs = TextEditingController();
  MealItem? _meal;
  late DateTime _eatenAt;
  // One id per attempt: a retry after a lost response never logs twice.
  late final String _requestId;
  bool _saving = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _requestId = ref.read(mealRequestIdProvider)();
    final suggestion = widget.suggestion;
    _eatenAt =
        suggestion?.eventAt ?? ref.read(nightscoutClockProvider)().toUtc();
    if (suggestion != null) {
      _carbs.text = suggestion.carbsGrams.round() == suggestion.carbsGrams
          ? suggestion.carbsGrams.round().toString()
          : suggestion.carbsGrams.toString();
    }
  }

  @override
  void dispose() {
    _search.dispose();
    _carbs.dispose();
    super.dispose();
  }

  Future<void> _pickTime() async {
    final local = _eatenAt.toLocal();
    final now = ref.read(nightscoutClockProvider)();
    final date = await showDatePicker(
      context: context,
      initialDate: local,
      firstDate: now.subtract(const Duration(days: 365)),
      lastDate: now,
    );
    if (date == null || !mounted) {
      return;
    }
    final time = await showTimePicker(
      context: context,
      initialTime: TimeOfDay.fromDateTime(local),
    );
    if (time == null) {
      return;
    }
    setState(() {
      _eatenAt = DateTime(
        date.year,
        date.month,
        date.day,
        time.hour,
        time.minute,
      ).toUtc();
    });
  }

  Future<void> _create(String name, AppLocalizations l10n) async {
    setState(() => _error = null);
    try {
      final meal = await ref
          .read(glucoseMealsRepositoryProvider)
          .createMeal(name);
      ref.invalidate(mealLibraryProvider);
      setState(() => _meal = meal);
    } on MealException catch (error) {
      if (error.kind == MealErrorKind.nameExists && error.existingId != null) {
        final meals = await ref.read(mealLibraryProvider.future);
        final existing = meals.where((m) => m.mealId == error.existingId);
        setState(() {
          _meal = existing.isEmpty ? null : existing.first;
          _error = existing.isEmpty ? l10n.mealsActionFailed : null;
        });
      } else {
        setState(() => _error = l10n.mealsActionFailed);
      }
    }
  }

  double? _carbsValue() {
    final text = _carbs.text.trim().replaceAll(',', '.');
    return text.isEmpty ? null : double.tryParse(text);
  }

  Future<void> _save(AppLocalizations l10n) async {
    final meal = _meal;
    if (meal == null) {
      return;
    }
    final carbs = _carbsValue();
    if (_carbs.text.trim().isNotEmpty &&
        (carbs == null || carbs < 0 || carbs > 500)) {
      setState(() => _error = l10n.mealsCarbsInvalid);
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final log = await ref
          .read(glucoseMealsRepositoryProvider)
          .createLog(
            requestId: _requestId,
            mealId: meal.mealId,
            eatenAt: _eatenAt,
            carbsGrams: carbs,
            suggestionToken: widget.suggestion?.token,
          );
      refreshMealDataFromWidget(ref);
      if (mounted) {
        context.pushReplacement(AppRoutes.devicesGlucoseMealDetail(log.logId));
      }
    } on MealException catch (error) {
      setState(() {
        _error = switch (error.kind) {
          MealErrorKind.eventAlreadyDecided => l10n.mealsAlreadyLogged,
          MealErrorKind.suggestionExpired => l10n.mealsSuggestionExpired,
          MealErrorKind.invalidInput => l10n.mealsTimeInvalid,
          _ => l10n.mealsActionFailed,
        };
      });
    } finally {
      if (mounted) {
        setState(() => _saving = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final library = ref.watch(mealLibraryProvider);
    final suggestion = widget.suggestion;
    final query = _search.text.trim();
    final meals = (library.asData?.value ?? const <MealItem>[])
        .where((m) => !m.archived)
        .where(
          (m) =>
              query.isEmpty ||
              m.name.toLowerCase().contains(query.toLowerCase()),
        )
        .toList();
    final exact = meals.any(
      (m) => m.name.trim().toLowerCase() == query.toLowerCase(),
    );
    final carbs = _carbsValue();
    final carbsRecorded =
        suggestion != null && carbs != null && carbs == suggestion.carbsGrams;

    return DeviceDetailFrame(
      title: l10n.mealsLogMeal,
      listKey: const ValueKey('log-meal'),
      fallbackRoute: AppRoutes.devicesGlucoseInsights,
      hideNavigationWhileTyping: true,
      actionBar: DeviceActionBar(
        children: [
          AppButton(
            key: const ValueKey('log-meal-save'),
            label: l10n.mealsSave,
            icon: Icons.check_rounded,
            useGradient: true,
            isLoading: _saving,
            onPressed: _meal == null || _saving ? null : () => _save(l10n),
          ),
        ],
      ),
      children: [
        if (suggestion != null) ...[
          AppInfoNote(
            key: const ValueKey('log-meal-recorded'),
            icon: Icons.receipt_long_outlined,
            text: l10n.mealsRecordedEntry(
              formatGrams(suggestion.carbsGrams, l10n),
              formatDateTime(suggestion.eventAt, l10n),
            ),
          ),
          const SizedBox(height: AppSpacing.md),
        ],
        AppSectionHeader(title: l10n.mealsWhichMeal),
        const SizedBox(height: 10),
        MealCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              if (_meal != null)
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: AppChoiceChip.readOnly(
                    key: const ValueKey('log-meal-selected'),
                    label: _meal!.name,
                    dense: false,
                    tone: AppStatusTone.info,
                    leading: const Icon(Icons.restaurant_rounded, size: 18),
                    trailing: IconButton(
                      visualDensity: VisualDensity.compact,
                      tooltip: MaterialLocalizations.of(
                        context,
                      ).deleteButtonTooltip,
                      icon: const Icon(Icons.close_rounded, size: 18),
                      onPressed: () => setState(() => _meal = null),
                    ),
                  ),
                )
              else ...[
                AppTextField(
                  key: const ValueKey('log-meal-search'),
                  controller: _search,
                  maxLength: 60,
                  label: l10n.mealsSearchOrCreate,
                  prefixIcon: Icons.search_rounded,
                  textInputAction: TextInputAction.search,
                  onChanged: (_) => setState(() {}),
                ),
                if (library.hasError) ...[
                  const SizedBox(height: AppSpacing.xs),
                  Text(
                    l10n.mealsLibraryFailed,
                    style: mealCaptionStyle(context),
                  ),
                ],
                if (meals.isNotEmpty) ...[
                  const SizedBox(height: AppSpacing.sm),
                  Wrap(
                    spacing: AppSpacing.sm,
                    runSpacing: AppSpacing.sm,
                    children: [
                      for (final meal in meals.take(12))
                        AppChoiceChip(
                          key: ValueKey('log-meal-choose-${meal.mealId}'),
                          label: meal.name,
                          selected: false,
                          onSelected: () => setState(() => _meal = meal),
                        ),
                    ],
                  ),
                ],
                if (query.isNotEmpty && !exact) ...[
                  const SizedBox(height: AppSpacing.sm),
                  Align(
                    alignment: AlignmentDirectional.centerStart,
                    child: AppButton(
                      key: const ValueKey('log-meal-create'),
                      label: l10n.mealsCreateNamed(query),
                      icon: Icons.add_rounded,
                      variant: AppButtonVariant.soft,
                      dense: true,
                      expand: false,
                      onPressed: () => _create(query, l10n),
                    ),
                  ),
                ],
              ],
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        AppSectionHeader(title: l10n.mealsWhenEaten),
        const SizedBox(height: 10),
        MealCard(
          child: Row(
            children: [
              const Icon(
                Icons.schedule_rounded,
                size: 20,
                color: AppColors.textSecondary,
              ),
              const SizedBox(width: AppSpacing.sm),
              Expanded(
                child: Text(
                  formatDateTime(_eatenAt, l10n),
                  key: const ValueKey('log-meal-time'),
                  style: mealBodyStyle(context),
                ),
              ),
              AppButton(
                key: const ValueKey('log-meal-change-time'),
                label: l10n.mealsChangeTime,
                variant: AppButtonVariant.secondary,
                dense: true,
                expand: false,
                onPressed: _pickTime,
              ),
            ],
          ),
        ),
        const SizedBox(height: AppSpacing.lg),
        AppTextField(
          key: const ValueKey('log-meal-carbs'),
          controller: _carbs,
          label: l10n.mealsCarbsOptional,
          suffixText: l10n.mealsGramsUnit,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          inputFormatters: [
            FilteringTextInputFormatter.allow(RegExp(r'[0-9.,]')),
          ],
          onChanged: (_) => setState(() {}),
        ),
        const SizedBox(height: AppSpacing.xs),
        Padding(
          padding: const EdgeInsetsDirectional.only(start: AppSpacing.xs),
          child: Text(
            suggestion == null
                ? l10n.mealsCarbsUnknownHint
                : carbsRecorded
                ? l10n.mealsCarbsRecordedHint
                : l10n.mealsCarbsEditedHint,
            style: mealCaptionStyle(context),
          ),
        ),
        if (_error != null) ...[
          const SizedBox(height: AppSpacing.md),
          AppInfoNote(
            key: const ValueKey('log-meal-error'),
            text: _error!,
            icon: Icons.error_outline_rounded,
            tone: AppInfoNoteTone.error,
            liveRegion: true,
          ),
        ],
      ],
    );
  }
}
