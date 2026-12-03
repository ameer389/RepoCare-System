import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_meal_models.dart';
import '../providers/glucose_meal_providers.dart';
import '../providers/nightscout_providers.dart';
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

    return Scaffold(
      appBar: AppBar(title: Text(l10n.mealsLogMeal)),
      body: SafeArea(
        child: ListView(
          key: const ValueKey('log-meal'),
          padding: const EdgeInsets.all(AppSpacing.md),
          children: [
            if (suggestion != null) ...[
              MealCard(
                child: Text(
                  l10n.mealsRecordedEntry(
                    formatGrams(suggestion.carbsGrams, l10n),
                    formatDateTime(suggestion.eventAt, l10n),
                  ),
                  key: const ValueKey('log-meal-recorded'),
                  style: mealBodyStyle(context),
                ),
              ),
              const SizedBox(height: AppSpacing.md),
            ],
            Text(l10n.mealsWhichMeal, style: mealTitleStyle(context)),
            const SizedBox(height: AppSpacing.xs),
            if (_meal != null)
              InputChip(
                key: const ValueKey('log-meal-selected'),
                label: Text(_meal!.name),
                onDeleted: () => setState(() => _meal = null),
              )
            else ...[
              TextField(
                key: const ValueKey('log-meal-search'),
                controller: _search,
                maxLength: 60,
                decoration: InputDecoration(
                  labelText: l10n.mealsSearchOrCreate,
                  prefixIcon: const Icon(Icons.search_rounded),
                ),
                onChanged: (_) => setState(() {}),
              ),
              if (library.hasError)
                Text(l10n.mealsLibraryFailed, style: mealCaptionStyle(context)),
              Wrap(
                spacing: AppSpacing.sm,
                runSpacing: AppSpacing.xs,
                children: [
                  for (final meal in meals.take(12))
                    ActionChip(
                      key: ValueKey('log-meal-choose-${meal.mealId}'),
                      label: Text(meal.name),
                      onPressed: () => setState(() => _meal = meal),
                    ),
                ],
              ),
              if (query.isNotEmpty && !exact)
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: TextButton.icon(
                    key: const ValueKey('log-meal-create'),
                    onPressed: () => _create(query, l10n),
                    icon: const Icon(Icons.add_rounded),
                    label: Text(l10n.mealsCreateNamed(query)),
                  ),
                ),
            ],
            const SizedBox(height: AppSpacing.md),
            Text(l10n.mealsWhenEaten, style: mealTitleStyle(context)),
            Row(
              children: [
                Expanded(
                  child: Text(
                    formatDateTime(_eatenAt, l10n),
                    key: const ValueKey('log-meal-time'),
                    style: mealBodyStyle(context),
                  ),
                ),
                TextButton(
                  key: const ValueKey('log-meal-change-time'),
                  onPressed: _pickTime,
                  child: Text(l10n.mealsChangeTime),
                ),
              ],
            ),
            const SizedBox(height: AppSpacing.md),
            TextField(
              key: const ValueKey('log-meal-carbs'),
              controller: _carbs,
              keyboardType: const TextInputType.numberWithOptions(
                decimal: true,
              ),
              inputFormatters: [
                FilteringTextInputFormatter.allow(RegExp(r'[0-9.,]')),
              ],
              decoration: InputDecoration(
                labelText: l10n.mealsCarbsOptional,
                suffixText: l10n.mealsGramsUnit,
                helperText: suggestion == null
                    ? l10n.mealsCarbsUnknownHint
                    : carbsRecorded
                    ? l10n.mealsCarbsRecordedHint
                    : l10n.mealsCarbsEditedHint,
              ),
              onChanged: (_) => setState(() {}),
            ),
            if (_error != null) ...[
              const SizedBox(height: AppSpacing.sm),
              Text(
                _error!,
                key: const ValueKey('log-meal-error'),
                style: mealCaptionStyle(
                  context,
                )?.copyWith(color: AppColors.error),
              ),
            ],
            const SizedBox(height: AppSpacing.md),
            FilledButton(
              key: const ValueKey('log-meal-save'),
              onPressed: _meal == null || _saving ? null : () => _save(l10n),
              child: Text(l10n.mealsSave),
            ),
          ],
        ),
      ),
    );
  }
}
