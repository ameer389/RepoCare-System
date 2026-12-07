import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_choice_chip.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_text_field.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/glucose_meal_models.dart';
import '../providers/glucose_meal_providers.dart';
import 'meal_formatting.dart';

const mealContextFactors = <String>[
  'ACTIVITY',
  'ADDITIONAL_INSULIN',
  'ILLNESS_STRESS',
  'PUMP_SENSOR_ISSUE',
  'OTHER',
];

// What else happened around a meal: optional, self-reported, never treated as
// proof of a cause. [around] is a time on the meal's day, used to place an
// approximate food time; the time stays unknown unless the user picks one.
Future<void> showMealContextSheet(
  BuildContext context, {
  required String logId,
  required bool viaQuestion,
  DateTime? around,
}) {
  return showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (_) => MealContextSheet(
      logId: logId,
      viaQuestion: viaQuestion,
      around: around,
    ),
  );
}

class MealContextSheet extends ConsumerStatefulWidget {
  const MealContextSheet({
    required this.logId,
    required this.viaQuestion,
    this.around,
    super.key,
  });

  final String logId;
  final bool viaQuestion;
  final DateTime? around;

  @override
  ConsumerState<MealContextSheet> createState() => _MealContextSheetState();
}

class _MealContextSheetState extends ConsumerState<MealContextSheet> {
  String? _answer;
  DateTime? _foodAt;
  final Set<String> _factors = {};
  final _description = TextEditingController();
  final _note = TextEditingController();
  bool _saving = false;
  bool _failed = false;

  @override
  void dispose() {
    _description.dispose();
    _note.dispose();
    super.dispose();
  }

  Future<void> _pickTime() async {
    final base = (widget.around ?? DateTime.now()).toLocal();
    final picked = await showTimePicker(
      context: context,
      initialTime: TimeOfDay.fromDateTime(base),
    );
    if (picked != null) {
      setState(() {
        _foodAt = DateTime(
          base.year,
          base.month,
          base.day,
          picked.hour,
          picked.minute,
        );
      });
    }
  }

  Future<void> _save() async {
    final answer = _answer;
    if (answer == null) {
      return;
    }
    setState(() {
      _saving = true;
      _failed = false;
    });
    try {
      await ref
          .read(glucoseMealsRepositoryProvider)
          .setContext(
            widget.logId,
            answer: answer,
            foodAt: answer == 'ADDITIONAL_FOOD' ? _foodAt : null,
            description: answer == 'ADDITIONAL_FOOD'
                ? _text(_description.text)
                : null,
            factors: answer == 'OTHER_FACTOR' ? _factors.toList() : const [],
            note: answer == 'OTHER_FACTOR' ? _text(_note.text) : null,
            viaQuestion: widget.viaQuestion,
          );
      refreshMealDataFromWidget(ref, logId: widget.logId);
      if (mounted) {
        Navigator.of(context).pop();
      }
    } on MealException {
      if (mounted) {
        setState(() => _failed = true);
      }
    } finally {
      if (mounted) {
        setState(() => _saving = false);
      }
    }
  }

  static String? _text(String value) =>
      value.trim().isEmpty ? null : value.trim();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final answers = <(String, String)>[
      ('ADDITIONAL_FOOD', l10n.mealsAnswerAdditionalFood),
      ('NO_ADDITIONAL_FOOD', l10n.mealsAnswerNoAdditionalFood),
      ('OTHER_FACTOR', l10n.mealsAnswerOtherFactor),
      ('NOT_SURE', l10n.mealsAnswerNotSure),
    ];
    return SafeArea(
      child: Padding(
        padding: EdgeInsets.fromLTRB(
          AppSpacing.screenPadding,
          0,
          AppSpacing.screenPadding,
          MediaQuery.viewInsetsOf(context).bottom + AppSpacing.md,
        ),
        child: SingleChildScrollView(
          child: Column(
            key: const ValueKey('meals-context-sheet'),
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Semantics(
                header: true,
                child: Text(l10n.mealsContextTitle, style: AppTextStyles.title),
              ),
              const SizedBox(height: AppSpacing.xs),
              Text(l10n.mealsContextNote, style: mealCaptionStyle(context)),
              const SizedBox(height: AppSpacing.md),
              Wrap(
                spacing: AppSpacing.sm,
                runSpacing: AppSpacing.sm,
                children: [
                  for (final (value, label) in answers)
                    AppChoiceChip(
                      key: ValueKey('meals-answer-$value'),
                      label: label,
                      selected: _answer == value,
                      showCheck: true,
                      onSelected: () => setState(() => _answer = value),
                    ),
                ],
              ),
              if (_answer == 'ADDITIONAL_FOOD') ...[
                const SizedBox(height: AppSpacing.md),
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        _foodAt == null
                            ? l10n.mealsFoodTimeUnknown
                            : l10n.mealsFoodTimeAbout(
                                formatClock(_foodAt!, l10n),
                              ),
                        style: mealBodyStyle(context),
                      ),
                    ),
                    AppButton(
                      key: const ValueKey('meals-food-time'),
                      label: l10n.mealsFoodTimePick,
                      variant: AppButtonVariant.secondary,
                      dense: true,
                      expand: false,
                      onPressed: _pickTime,
                    ),
                  ],
                ),
                const SizedBox(height: AppSpacing.sm),
                AppTextField(
                  key: const ValueKey('meals-food-description'),
                  controller: _description,
                  maxLength: 120,
                  label: l10n.mealsFoodDescription,
                ),
              ],
              if (_answer == 'OTHER_FACTOR') ...[
                const SizedBox(height: AppSpacing.md),
                Wrap(
                  spacing: AppSpacing.sm,
                  runSpacing: AppSpacing.sm,
                  children: [
                    for (final factor in mealContextFactors)
                      AppChoiceChip(
                        key: ValueKey('meals-factor-$factor'),
                        label: _factorLabel(factor, l10n),
                        selected: _factors.contains(factor),
                        showCheck: true,
                        exclusive: false,
                        dense: true,
                        onSelected: () => setState(() {
                          _factors.contains(factor)
                              ? _factors.remove(factor)
                              : _factors.add(factor);
                        }),
                      ),
                  ],
                ),
                const SizedBox(height: AppSpacing.sm),
                AppTextField(
                  key: const ValueKey('meals-factor-note'),
                  controller: _note,
                  maxLength: 200,
                  maxLines: 3,
                  label: l10n.mealsNoteLabel,
                ),
              ],
              if (_failed) ...[
                const SizedBox(height: AppSpacing.sm),
                AppInfoNote(
                  text: l10n.mealsActionFailed,
                  icon: Icons.error_outline_rounded,
                  tone: AppInfoNoteTone.error,
                  liveRegion: true,
                ),
              ],
              const SizedBox(height: AppSpacing.md),
              AppButton(
                key: const ValueKey('meals-context-save'),
                label: l10n.mealsSave,
                isLoading: _saving,
                onPressed: _answer == null || _saving ? null : _save,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

String _factorLabel(String factor, AppLocalizations l10n) => switch (factor) {
  'ACTIVITY' => l10n.mealsFactorActivity,
  'ADDITIONAL_INSULIN' => l10n.mealsFactorInsulin,
  'ILLNESS_STRESS' => l10n.mealsFactorIllness,
  'PUMP_SENSOR_ISSUE' => l10n.mealsFactorDevice,
  _ => l10n.mealsFactorOther,
};
