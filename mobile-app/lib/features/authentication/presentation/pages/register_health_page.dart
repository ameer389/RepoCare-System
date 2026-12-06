import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_section_header.dart';
import '../../../../core/widgets/app_text_entry_sheet.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../../core/validation/profile_contract_validation.dart';
import '../../../profile/presentation/health_profile_labels.dart';
import '../providers/auth_providers.dart';
import '../widgets/auth_feature_card.dart';
import '../widgets/auth_header.dart';
import '../widgets/auth_inline_error.dart';
import '../widgets/auth_scaffold.dart';
import '../widgets/auth_step_indicator.dart';
import '../widgets/auth_title_block.dart';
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

  String? _conditionError;
  String? _goalError;

  // Default condition options shown before the user adds custom choices
  // (the shared stored values, plus the "Other" action).
  static const _conditions = [
    ...HealthProfileOptions.conditions,
    HealthProfileOptions.conditionOther,
  ];

  // Default health goal options shown before the user adds custom choices.
  static const _goals = HealthProfileOptions.goals;

  // Checks a custom condition typed into the "Other" sheet: same rules as
  // before (1–100 characters, no duplicate of an option or an added value,
  // at most 20 selected).
  String? _customConditionError(String customCondition) {
    final l10n = AppLocalizations.of(context);
    if (customCondition.isEmpty || customCondition.length > 100) {
      return l10n.validationListItem;
    }

    final selectableConditions = _conditions.where(
      (condition) => condition != HealthProfileOptions.conditionOther,
    );
    final normalizedCondition = customCondition.toLowerCase();
    final existingCondition = [
      ...selectableConditions,
      ..._customConditions,
    ].where((condition) => condition.toLowerCase() == normalizedCondition);

    if (customCondition.toLowerCase() == 'other' ||
        existingCondition.isNotEmpty) {
      return l10n.validationListDuplicate;
    }
    if (_selectedConditions.length >= 20) {
      return l10n.validationListLimit;
    }
    return null;
  }

  // Adds an accepted custom condition and selects it.
  void _addCustomCondition(String customCondition) {
    setState(() {
      _customConditions.add(customCondition);
      _selectedConditions = {..._selectedConditions, customCondition};
      _conditionError = null;
    });
  }

  // Checks a custom goal typed into the "Other" sheet (same rules as
  // before).
  String? _customGoalError(String customGoal) {
    final l10n = AppLocalizations.of(context);
    if (customGoal.isEmpty || customGoal.length > 100) {
      return l10n.validationListItem;
    }

    final normalizedGoal = customGoal.toLowerCase();
    final existingGoal = [
      ..._goals,
      ..._customGoals,
    ].where((goal) => goal.toLowerCase() == normalizedGoal);
    if (existingGoal.isNotEmpty) {
      return l10n.validationListDuplicate;
    }
    if (_selectedGoals.length >= 20) {
      return l10n.validationListLimit;
    }
    return null;
  }

  // Adds an accepted custom goal and selects it.
  void _addCustomGoal(String customGoal) {
    setState(() {
      _customGoals.add(customGoal);
      _selectedGoals = {..._selectedGoals, customGoal};
      _goalError = null;
    });
  }

  Future<void> _openCustomConditionSheet() async {
    final l10n = AppLocalizations.of(context);
    final value = await showAppTextEntrySheet(
      context,
      title: l10n.addConditionTooltip,
      hint: l10n.addConditionHint,
      fieldKey: const ValueKey('register-other-condition-field'),
      confirmKey: const ValueKey('register-other-condition-confirm'),
      validate: (_, trimmed) => _customConditionError(trimmed),
    );
    if (value != null && mounted) _addCustomCondition(value);
  }

  Future<void> _openCustomGoalSheet() async {
    final l10n = AppLocalizations.of(context);
    final value = await showAppTextEntrySheet(
      context,
      title: l10n.addGoalTooltip,
      hint: l10n.addGoalHint,
      fieldKey: const ValueKey('register-other-goal-field'),
      confirmKey: const ValueKey('register-other-goal-confirm'),
      validate: (_, trimmed) => _customGoalError(trimmed),
    );
    if (value != null && mounted) _addCustomGoal(value);
  }

  // Message for a list error: a backend rejection names the value.
  String _listErrorText(String error, AppLocalizations l10n) {
    if (error.startsWith('backend:')) {
      return '${error.substring(8)}: ${l10n.validationListItem}';
    }
    return error == 'backend' ? l10n.validationFailed : error;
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

    return AuthScaffold(
      // Header and progress show this is the final registration step.
      header: AuthHeader(
        title: l10n.registerStepLabel(3, 3),
        onBack: () => context.go('/register/personal'),
      ),
      bottom: AppButton(
        key: const ValueKey('register-next-button'),
        label: l10n.continueButton,
        icon: Icons.arrow_forward_rounded,
        iconPosition: AppButtonIconPosition.trailing,
        useGradient: true,
        onPressed: _continueToConsent,
      ),
      children: [
        const AuthStepIndicator(currentStep: 3),
        const SizedBox(height: AppSpacing.lg),
        AuthFeatureCard(
          icon: Icons.favorite_border_rounded,
          title: l10n.insightsCardTitle,
          description: l10n.insightsCardDescription,
        ),
        const SizedBox(height: AppSpacing.lg),
        // Intro copy explains the health preferences step.
        AuthTitleBlock(
          title: l10n.registerHealthTitle,
          subtitle: l10n.registerHealthSubtitle,
        ),
        const SizedBox(height: 20),
        _SectionTitle(
          title: l10n.chronicConditions,
          subtitle: l10n.selectAnyThatApply,
        ),
        const SizedBox(height: 12),
        // Builds condition chips, including the custom "Other" action.
        SelectableChipGroup(
          keyPrefix: 'register-condition',
          options: [
            ..._conditions.where((condition) {
              return condition != HealthProfileOptions.conditionOther;
            }),
            ..._customConditions,
            HealthProfileOptions.conditionOther,
          ],
          selectedOptions: _selectedConditions,
          optionLabels: conditionOptionLabels(l10n),
          actionOptions: const {HealthProfileOptions.conditionOther},
          onActionSelected: (_) => _openCustomConditionSheet(),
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
        if (_conditionError != null) ...[
          const SizedBox(height: AppSpacing.sm),
          AuthInlineError(
            _listErrorText(_conditionError!, l10n),
            key: const ValueKey('register-condition-error'),
          ),
        ],
        const SizedBox(height: AppSpacing.lg),
        _SectionTitle(
          title: l10n.healthGoals,
          subtitle: l10n.healthGoalsSubtitle,
        ),
        const SizedBox(height: 12),
        // Builds health goal chips, including the custom "Other" action.
        SelectableChipGroup(
          keyPrefix: 'register-goal',
          options: [..._goals, ..._customGoals, HealthProfileOptions.goalOther],
          selectedOptions: _selectedGoals,
          optionLabels: goalOptionLabels(l10n),
          actionOptions: const {HealthProfileOptions.goalOther},
          onActionSelected: (_) => _openCustomGoalSheet(),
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
        if (_goalError != null) ...[
          const SizedBox(height: AppSpacing.sm),
          AuthInlineError(
            _listErrorText(_goalError!, l10n),
            key: const ValueKey('register-goal-error'),
          ),
        ],
      ],
    );
  }
}

// Title and one line above a chip group.
class _SectionTitle extends StatelessWidget {
  const _SectionTitle({required this.title, required this.subtitle});

  final String title;
  final String subtitle;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        AppSectionHeader(title: title),
        const SizedBox(height: 2),
        Text(subtitle, style: AppTextStyles.caption),
      ],
    );
  }
}
