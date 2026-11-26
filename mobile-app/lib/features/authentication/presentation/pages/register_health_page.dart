import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../../core/validation/profile_contract_validation.dart';
import '../providers/auth_providers.dart';
import '../widgets/registration_notice.dart';
import '../widgets/selectable_chip_group.dart';

// Register Step 3 collects health conditions and goals.
class RegisterHealthPage extends ConsumerStatefulWidget {
  const RegisterHealthPage({super.key});

  @override
  ConsumerState<RegisterHealthPage> createState() => _RegisterHealthPageState();
}

class _RegisterHealthPageState extends ConsumerState<RegisterHealthPage> {
  @override
  void initState() {
    super.initState();
    final draft = ref.read(authOnboardingDraftProvider);
    _selectedConditions = draft?.chronicConditions.toSet() ?? {};
    _selectedGoals = draft?.healthGoals.toSet() ?? {};
    _customConditions.addAll(
      _selectedConditions.where((value) => !_conditions.contains(value)),
    );
    _customGoals.addAll(
      _selectedGoals.where((value) => !_goals.contains(value)),
    );
    final fields = ref.read(authOnboardingErrorsProvider);
    if (fields.containsKey('chronicConditions')) {
      final index = fields['chronicConditions'];
      final values = draft?.chronicConditions ?? const <String>[];
      _conditionError = index != null && index < values.length
          ? 'backend:${values[index]}'
          : 'backend';
    }
    if (fields.containsKey('healthGoals')) {
      final index = fields['healthGoals'];
      final values = draft?.healthGoals ?? const <String>[];
      _goalError = index != null && index < values.length
          ? 'backend:${values[index]}'
          : 'backend';
    }
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) ref.read(authOnboardingErrorsProvider.notifier).clear();
    });
  }

  // Holds the selected chip values for the current screen.
  Set<String> _selectedConditions = {};
  Set<String> _selectedGoals = {};

  // Stores custom options added through the "Other" inputs.
  final Set<String> _customConditions = {};
  final Set<String> _customGoals = {};

  // Controllers hold text typed into custom "Other" fields.
  final TextEditingController _customConditionController =
      TextEditingController();
  final TextEditingController _customGoalController = TextEditingController();

  // Shows or hides the custom input rows below each chip group.
  bool _showCustomConditionField = false;
  bool _showCustomGoalField = false;
  String? _conditionError;
  String? _goalError;

  // Default condition options shown before the user adds custom choices.
  static const _conditions = [
    'Diabetes',
    'Hypertension',
    'Heart Disease',
    'Kidney Disease',
    'Thyroid Disorder',
    'Other',
  ];

  // Default health goal options shown before the user adds custom choices.
  static const _goals = [
    'Control Blood Sugar',
    'Improve Heart Health',
    'Monitor Vital Signs',
    'Understand Medical Reports',
  ];

  // Maps stable option values to localized labels for display.
  Map<String, String> _conditionLabels(AppLocalizations l10n) {
    return {
      'Diabetes': l10n.conditionDiabetes,
      'Hypertension': l10n.conditionHypertension,
      'Heart Disease': l10n.conditionHeartDisease,
      'Kidney Disease': l10n.conditionKidneyDisease,
      'Thyroid Disorder': l10n.conditionThyroidDisorder,
      'Other': l10n.conditionOther,
    };
  }

  // Maps stable goal values to localized labels for display.
  Map<String, String> _goalLabels(AppLocalizations l10n) {
    return {
      'Control Blood Sugar': l10n.goalControlBloodSugar,
      'Improve Heart Health': l10n.goalImproveHeartHealth,
      'Monitor Vital Signs': l10n.goalMonitorVitalSigns,
      'Understand Medical Reports': l10n.goalUnderstandMedicalReports,
      '+ Other': l10n.goalAddOther,
    };
  }

  @override
  void dispose() {
    _customConditionController.dispose();
    _customGoalController.dispose();
    super.dispose();
  }

  // Adds a custom condition and avoids duplicate chip values.
  void _addCustomCondition() {
    final customCondition = _customConditionController.text.trim();
    final l10n = AppLocalizations.of(context);
    if (customCondition.isEmpty || customCondition.length > 100) {
      setState(() => _conditionError = l10n.validationListItem);
      return;
    }

    final selectableConditions = _conditions.where(
      (condition) => condition != 'Other',
    );
    final normalizedCondition = customCondition.toLowerCase();
    final existingCondition = [
      ...selectableConditions,
      ..._customConditions,
    ].where((condition) => condition.toLowerCase() == normalizedCondition);

    if (customCondition.toLowerCase() == 'other' ||
        existingCondition.isNotEmpty) {
      setState(() => _conditionError = l10n.validationListDuplicate);
      return;
    }
    if (_selectedConditions.length >= 20) {
      setState(() => _conditionError = l10n.validationListLimit);
      return;
    }

    final conditionToSelect = existingCondition.isEmpty
        ? customCondition
        : existingCondition.first;

    setState(() {
      if (existingCondition.isEmpty) {
        _customConditions.add(customCondition);
      }
      _selectedConditions.add(conditionToSelect);
      _customConditionController.clear();
      _showCustomConditionField = false;
      _conditionError = null;
    });
  }

  // Adds a custom goal and avoids duplicate chip values.
  void _addCustomGoal() {
    final customGoal = _customGoalController.text.trim();
    final l10n = AppLocalizations.of(context);
    if (customGoal.isEmpty || customGoal.length > 100) {
      setState(() => _goalError = l10n.validationListItem);
      return;
    }

    final normalizedGoal = customGoal.toLowerCase();
    final existingGoal = [
      ..._goals,
      ..._customGoals,
    ].where((goal) => goal.toLowerCase() == normalizedGoal);
    if (existingGoal.isNotEmpty) {
      setState(() => _goalError = l10n.validationListDuplicate);
      return;
    }
    if (_selectedGoals.length >= 20) {
      setState(() => _goalError = l10n.validationListLimit);
      return;
    }
    final goalToSelect = existingGoal.isEmpty ? customGoal : existingGoal.first;

    setState(() {
      if (existingGoal.isEmpty) {
        _customGoals.add(customGoal);
      }
      _selectedGoals.add(goalToSelect);
      _customGoalController.clear();
      _showCustomGoalField = false;
      _goalError = null;
    });
  }

  void _continueToConsent() {
    final l10n = AppLocalizations.of(context);
    final conditionsValid = ProfileContractValidation.list(
      _selectedConditions.toList(),
    );
    final goalsValid = ProfileContractValidation.list(_selectedGoals.toList());
    if (!conditionsValid || !goalsValid) {
      setState(() {
        _conditionError = conditionsValid ? null : l10n.validationFailed;
        _goalError = goalsValid ? null : l10n.validationFailed;
      });
      return;
    }
    ref
        .read(authOnboardingDraftProvider.notifier)
        .saveHealthInfo(
          chronicConditions: _selectedConditions.toList(),
          healthGoals: _selectedGoals.toList(),
        );

    // Required details are checked before Privacy Consent, so consent is
    // never reached with an incomplete registration.
    if (ref.read(authOnboardingDraftProvider)?.isComplete != true) {
      showIncompleteRegistrationNotice(context);
      context.go('/register/personal');
      return;
    }

    context.go('/consent');
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: LayoutBuilder(
          builder: (context, constraints) {
            final isCompact = constraints.maxHeight < 720;

            return SingleChildScrollView(
              padding: EdgeInsets.fromLTRB(24, isCompact ? 12 : 22, 24, 24),
              child: ConstrainedBox(
                constraints: BoxConstraints(
                  minHeight: constraints.maxHeight - (isCompact ? 12 : 22) - 24,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // Header and progress show this is the final registration step.
                    _RegisterTopBar(
                      onBack: () => context.go('/register/personal'),
                    ),
                    SizedBox(height: isCompact ? 20 : 24),
                    const _StepProgress(),
                    SizedBox(height: isCompact ? 18 : 24),
                    const _InsightsCard(),
                    SizedBox(height: isCompact ? 22 : 26),
                    // Intro copy explains the health preferences step.
                    Text(
                      l10n.registerHealthTitle,
                      style: Theme.of(context).textTheme.headlineSmall
                          ?.copyWith(
                            color: AppColors.ink,
                            fontSize: 28,
                            height: 1.1,
                            fontWeight: FontWeight.w800,
                          ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      l10n.registerHealthSubtitle,
                      style: Theme.of(context).textTheme.bodyLarge?.copyWith(
                        color: AppColors.textSecondary,
                        height: 1.3,
                        fontWeight: FontWeight.w500,
                      ),
                    ),
                    const SizedBox(height: 20),
                    _SectionTitle(
                      title: l10n.chronicConditions,
                      subtitle: l10n.selectAnyThatApply,
                    ),
                    const SizedBox(height: 12),
                    // Builds condition chips, including the custom "Other" action.
                    SelectableChipGroup(
                      options: [
                        ..._conditions.where((condition) {
                          return condition != 'Other';
                        }),
                        ..._customConditions,
                        'Other',
                      ],
                      selectedOptions: _selectedConditions,
                      optionLabels: _conditionLabels(l10n),
                      actionOptions: const {'Other'},
                      onActionSelected: (_) {
                        setState(() => _showCustomConditionField = true);
                      },
                      onChanged: (values) {
                        setState(() {
                          if (values.length <= 20) {
                            _selectedConditions = values;
                            _conditionError = null;
                          } else {
                            _conditionError = l10n.validationListLimit;
                          }
                        });
                      },
                    ),
                    if (_conditionError != null)
                      Text(
                        _conditionError!.startsWith('backend:')
                            ? '${_conditionError!.substring(8)}: ${l10n.validationListItem}'
                            : _conditionError == 'backend'
                            ? l10n.validationFailed
                            : _conditionError!,
                        style: const TextStyle(color: AppColors.error),
                      ),
                    if (_showCustomConditionField) ...[
                      const SizedBox(height: 12),
                      _CustomConditionInput(
                        controller: _customConditionController,
                        hintText: l10n.addConditionHint,
                        tooltip: l10n.addConditionTooltip,
                        onAdd: _addCustomCondition,
                      ),
                    ],
                    const SizedBox(height: 22),
                    _SectionTitle(
                      title: l10n.healthGoals,
                      subtitle: l10n.healthGoalsSubtitle,
                    ),
                    const SizedBox(height: 12),
                    // Builds health goal chips, including the custom "+ Other" action.
                    SelectableChipGroup(
                      options: [..._goals, ..._customGoals, '+ Other'],
                      selectedOptions: _selectedGoals,
                      optionLabels: _goalLabels(l10n),
                      actionOptions: const {'+ Other'},
                      onActionSelected: (_) {
                        setState(() => _showCustomGoalField = true);
                      },
                      onChanged: (values) {
                        setState(() {
                          if (values.length <= 20) {
                            _selectedGoals = values;
                            _goalError = null;
                          } else {
                            _goalError = l10n.validationListLimit;
                          }
                        });
                      },
                    ),
                    if (_goalError != null)
                      Text(
                        _goalError!.startsWith('backend:')
                            ? '${_goalError!.substring(8)}: ${l10n.validationListItem}'
                            : _goalError == 'backend'
                            ? l10n.validationFailed
                            : _goalError!,
                        style: const TextStyle(color: AppColors.error),
                      ),
                    if (_showCustomGoalField) ...[
                      const SizedBox(height: 12),
                      _CustomGoalInput(
                        controller: _customGoalController,
                        hintText: l10n.addGoalHint,
                        tooltip: l10n.addGoalTooltip,
                        onAdd: _addCustomGoal,
                      ),
                    ],
                    SizedBox(height: isCompact ? 24 : 30),
                    AppButton(
                      label: l10n.continueButton,
                      icon: Icons.arrow_forward_rounded,
                      iconPosition: AppButtonIconPosition.trailing,
                      onPressed: _continueToConsent,
                    ),
                  ],
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}

// Input row used when the user adds a custom condition.
class _CustomConditionInput extends StatelessWidget {
  const _CustomConditionInput({
    required this.controller,
    required this.hintText,
    required this.tooltip,
    required this.onAdd,
  });

  final TextEditingController controller;
  final String hintText;
  final String tooltip;
  final VoidCallback onAdd;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Expanded(
          child: SizedBox(
            height: 48,
            child: TextField(
              controller: controller,
              textInputAction: TextInputAction.done,
              onSubmitted: (_) => onAdd(),
              style: const TextStyle(
                color: AppColors.ink,
                fontSize: 15,
                fontWeight: FontWeight.w500,
              ),
              decoration: InputDecoration(
                hintText: hintText,
                hintStyle: TextStyle(
                  color: AppColors.ink.withValues(alpha: 0.46),
                  fontWeight: FontWeight.w500,
                ),
                filled: true,
                fillColor: AppColors.surface.withValues(alpha: 0.78),
                contentPadding: const EdgeInsets.symmetric(
                  horizontal: 16,
                  vertical: 12,
                ),
                enabledBorder: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(AppRadius.md),
                  borderSide: BorderSide(
                    color: AppColors.textSecondary.withValues(alpha: 0.16),
                  ),
                ),
                focusedBorder: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(AppRadius.md),
                  borderSide: const BorderSide(
                    color: AppColors.blue,
                    width: 1.4,
                  ),
                ),
              ),
            ),
          ),
        ),
        const SizedBox(width: 10),
        SizedBox(
          width: 48,
          height: 48,
          child: IconButton.filled(
            tooltip: tooltip,
            onPressed: onAdd,
            style: IconButton.styleFrom(
              backgroundColor: AppColors.blue,
              foregroundColor: Colors.white,
              shape: RoundedRectangleBorder(
                borderRadius: BorderRadius.circular(AppRadius.md),
              ),
            ),
            icon: const Icon(Icons.add_rounded),
          ),
        ),
      ],
    );
  }
}

// Input row used when the user adds a custom health goal.
class _CustomGoalInput extends StatelessWidget {
  const _CustomGoalInput({
    required this.controller,
    required this.hintText,
    required this.tooltip,
    required this.onAdd,
  });

  final TextEditingController controller;
  final String hintText;
  final String tooltip;
  final VoidCallback onAdd;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Expanded(
          child: SizedBox(
            height: 48,
            child: TextField(
              controller: controller,
              textInputAction: TextInputAction.done,
              onSubmitted: (_) => onAdd(),
              style: const TextStyle(
                color: AppColors.ink,
                fontSize: 15,
                fontWeight: FontWeight.w500,
              ),
              decoration: InputDecoration(
                hintText: hintText,
                hintStyle: TextStyle(
                  color: AppColors.ink.withValues(alpha: 0.46),
                  fontWeight: FontWeight.w500,
                ),
                filled: true,
                fillColor: AppColors.surface.withValues(alpha: 0.78),
                contentPadding: const EdgeInsets.symmetric(
                  horizontal: 16,
                  vertical: 12,
                ),
                enabledBorder: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(AppRadius.md),
                  borderSide: BorderSide(
                    color: AppColors.textSecondary.withValues(alpha: 0.16),
                  ),
                ),
                focusedBorder: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(AppRadius.md),
                  borderSide: const BorderSide(
                    color: AppColors.blue,
                    width: 1.4,
                  ),
                ),
              ),
            ),
          ),
        ),
        const SizedBox(width: 10),
        SizedBox(
          width: 48,
          height: 48,
          child: IconButton.filled(
            tooltip: tooltip,
            onPressed: onAdd,
            style: IconButton.styleFrom(
              backgroundColor: AppColors.blue,
              foregroundColor: Colors.white,
              shape: RoundedRectangleBorder(
                borderRadius: BorderRadius.circular(AppRadius.md),
              ),
            ),
            icon: const Icon(Icons.add_rounded),
          ),
        ),
      ],
    );
  }
}

// Top navigation for the health details step.
class _RegisterTopBar extends StatelessWidget {
  const _RegisterTopBar({required this.onBack});

  final VoidCallback onBack;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      children: [
        IconButton(
          tooltip: l10n.backTooltip,
          onPressed: onBack,
          icon: Icon(
            Directionality.of(context) == TextDirection.rtl
                ? Icons.arrow_forward_ios_rounded
                : Icons.arrow_back_ios_new_rounded,
          ),
          color: AppColors.ink,
          iconSize: 20,
          padding: EdgeInsets.zero,
          constraints: const BoxConstraints.tightFor(width: 40, height: 40),
        ),
        const SizedBox(width: 4),
        Text(
          l10n.registerStepLabel(3, 3),
          style: Theme.of(context).textTheme.labelLarge?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w800,
            letterSpacing: 0,
          ),
        ),
        const Spacer(),
        Image.asset(
          'assets/images/repocare_app_icon.png',
          width: 34,
          height: 34,
          fit: BoxFit.contain,
        ),
      ],
    );
  }
}

// Shows all registration steps as completed or active.
class _StepProgress extends StatelessWidget {
  const _StepProgress();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      children: [
        Expanded(
          child: _StepNode(
            number: '1',
            label: l10n.stepAccount,
            isCompleted: true,
          ),
        ),
        const _StepLine(isActive: true),
        Expanded(
          child: _StepNode(
            number: '2',
            label: l10n.stepProfile,
            isCompleted: true,
          ),
        ),
        const _StepLine(isActive: true),
        Expanded(
          child: _StepNode(number: '3', label: l10n.stepHealth, isActive: true),
        ),
      ],
    );
  }
}

class _StepNode extends StatelessWidget {
  const _StepNode({
    required this.number,
    required this.label,
    this.isActive = false,
    this.isCompleted = false,
  });

  final String number;
  final String label;
  final bool isActive;
  final bool isCompleted;

  @override
  Widget build(BuildContext context) {
    final highlighted = isActive || isCompleted;

    return Column(
      children: [
        Container(
          width: 40,
          height: 40,
          decoration: BoxDecoration(
            color: highlighted ? AppColors.blue : AppColors.surface,
            shape: BoxShape.circle,
            border: Border.all(
              color: highlighted
                  ? AppColors.blue.withValues(alpha: 0.22)
                  : AppColors.textSecondary.withValues(alpha: 0.16),
              width: isActive ? 5 : 2,
            ),
          ),
          alignment: Alignment.center,
          child: isCompleted
              ? const Icon(Icons.check_rounded, color: Colors.white, size: 20)
              : Text(
                  number,
                  style: TextStyle(
                    color: highlighted ? Colors.white : AppColors.textSecondary,
                    fontSize: 15,
                    fontWeight: FontWeight.w800,
                  ),
                ),
        ),
        const SizedBox(height: 8),
        Text(
          label,
          style: Theme.of(context).textTheme.labelMedium?.copyWith(
            color: highlighted ? AppColors.blue : AppColors.textSecondary,
            fontWeight: FontWeight.w800,
          ),
        ),
      ],
    );
  }
}

class _StepLine extends StatelessWidget {
  const _StepLine({required this.isActive});

  final bool isActive;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Padding(
        padding: const EdgeInsets.only(bottom: 24),
        child: Container(
          height: 3,
          decoration: BoxDecoration(
            color: isActive
                ? AppColors.blue
                : AppColors.textSecondary.withValues(alpha: 0.14),
            borderRadius: BorderRadius.circular(999),
          ),
        ),
      ),
    );
  }
}

// Intro card that explains the purpose of health goal selection.
class _InsightsCard extends StatelessWidget {
  const _InsightsCard();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      padding: const EdgeInsets.all(18),
      decoration: BoxDecoration(
        color: AppColors.surface.withValues(alpha: 0.82),
        borderRadius: BorderRadius.circular(AppRadius.lg),
        border: Border.all(color: AppColors.sky.withValues(alpha: 0.12)),
        boxShadow: [
          BoxShadow(
            color: AppColors.deep.withValues(alpha: 0.05),
            blurRadius: 26,
            offset: const Offset(0, 14),
          ),
        ],
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.center,
        children: [
          Container(
            width: 54,
            height: 54,
            decoration: BoxDecoration(
              color: Colors.white,
              borderRadius: BorderRadius.circular(AppRadius.md),
            ),
            child: const Icon(
              Icons.favorite_border_rounded,
              color: AppColors.blue,
              size: 28,
            ),
          ),
          const SizedBox(width: 16),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.insightsCardTitle,
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    color: AppColors.ink,
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: 3),
                Text(
                  l10n.insightsCardDescription,
                  style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                    color: AppColors.textSecondary,
                    height: 1.25,
                    fontWeight: FontWeight.w500,
                  ),
                ),
              ],
            ),
          ),
          Icon(
            Icons.auto_awesome_rounded,
            color: AppColors.sky.withValues(alpha: 0.76),
            size: 18,
          ),
        ],
      ),
    );
  }
}

// Small heading and helper text for each chip section.
class _SectionTitle extends StatelessWidget {
  const _SectionTitle({required this.title, required this.subtitle});

  final String title;
  final String subtitle;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          title,
          style: Theme.of(context).textTheme.titleSmall?.copyWith(
            color: AppColors.ink,
            fontSize: 16,
            fontWeight: FontWeight.w800,
          ),
        ),
        const SizedBox(height: 4),
        Text(
          subtitle,
          style: Theme.of(context).textTheme.bodyMedium?.copyWith(
            color: AppColors.textSecondary.withValues(alpha: 0.76),
            fontWeight: FontWeight.w600,
          ),
        ),
      ],
    );
  }
}
