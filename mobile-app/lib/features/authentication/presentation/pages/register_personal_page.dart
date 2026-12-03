import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../../core/validation/profile_contract_validation.dart';
import '../providers/auth_providers.dart';
import '../widgets/auth_inline_error.dart';

// Register Step 2 collects basic personal health profile details.
class RegisterPersonalPage extends ConsumerStatefulWidget {
  const RegisterPersonalPage({super.key});

  @override
  ConsumerState<RegisterPersonalPage> createState() =>
      _RegisterPersonalPageState();
}

class _RegisterPersonalPageState extends ConsumerState<RegisterPersonalPage> {
  static const _female = 'FEMALE';
  static const _male = 'MALE';

  final TextEditingController _nameController = TextEditingController();
  final TextEditingController _ageController = TextEditingController();
  final TextEditingController _heightController = TextEditingController();
  final TextEditingController _weightController = TextEditingController();
  // Holds the local UI state for the selected gender option.
  String _gender = _female;
  // True when the account has no name yet (e.g. the Firebase display name was
  // never set): the name is then collected here.
  bool _askName = false;
  String? _nameError;
  String? _ageError;
  String? _heightError;
  String? _weightError;

  @override
  void initState() {
    super.initState();
    // Resume with anything already entered for this account.
    final draft = ref.read(authOnboardingDraftProvider);
    final backendFields = ref.read(authOnboardingErrorsProvider);
    _askName =
        draft == null ||
        !ProfileContractValidation.name(draft.fullName) ||
        backendFields.containsKey('fullName');
    if (draft != null) {
      _nameController.text = draft.fullName.trim();
      _ageController.text = draft.age?.toString() ?? '';
      _heightController.text = _formatDecimal(draft.heightCm);
      _weightController.text = _formatDecimal(draft.weightKg);
      _gender = draft.gender ?? _gender;
    }
    _nameError = backendFields.containsKey('fullName') ? 'name' : null;
    _ageError = backendFields.containsKey('age') ? 'age' : null;
    _heightError = backendFields.containsKey('heightCm') ? 'height' : null;
    _weightError = backendFields.containsKey('weightKg') ? 'weight' : null;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) ref.read(authOnboardingErrorsProvider.notifier).clear();
    });
  }

  @override
  void dispose() {
    _nameController.dispose();
    _ageController.dispose();
    _heightController.dispose();
    _weightController.dispose();
    super.dispose();
  }

  static String _formatDecimal(double? value) {
    if (value == null) {
      return '';
    }
    return value == value.roundToDouble()
        ? value.toInt().toString()
        : value.toString();
  }

  bool _validatePersonalInfo(AppLocalizations l10n) {
    final age = int.tryParse(_ageController.text.trim());
    final height = _parseDecimal(_heightController.text);
    final weight = _parseDecimal(_weightController.text);
    final effectiveName = _askName
        ? _nameController.text.trim()
        : ref.read(authOnboardingDraftProvider)?.fullName ?? '';
    final nameError = effectiveName.isEmpty
        ? l10n.validationFullNameRequired
        : !ProfileContractValidation.name(effectiveName)
        ? l10n.validationNameTooLong
        : null;
    String? ageError;
    String? heightError;
    String? weightError;

    if (_ageController.text.trim().isEmpty) {
      ageError = l10n.validationAgeRequired;
    } else if (!ProfileContractValidation.age(age)) {
      ageError = l10n.validationAgeRange;
    }

    if (_heightController.text.trim().isEmpty) {
      heightError = l10n.validationHeightRequired;
    } else if (!ProfileContractValidation.height(height)) {
      heightError = l10n.validationHeightRange;
    }

    if (_weightController.text.trim().isEmpty) {
      weightError = l10n.validationWeightRequired;
    } else if (!ProfileContractValidation.weight(weight)) {
      weightError = l10n.validationWeightRange;
    }

    setState(() {
      _nameError = nameError;
      _ageError = ageError;
      _heightError = heightError;
      _weightError = weightError;
    });

    return nameError == null &&
        ageError == null &&
        heightError == null &&
        weightError == null;
  }

  double? _parseDecimal(String value) {
    return double.tryParse(value.trim().replaceAll(',', '.'));
  }

  void _continueToHealth() {
    final l10n = AppLocalizations.of(context);
    if (!_validatePersonalInfo(l10n)) {
      return;
    }

    ref
        .read(authOnboardingDraftProvider.notifier)
        .savePersonalInfo(
          fullName: _askName ? _nameController.text : null,
          age: int.parse(_ageController.text.trim()),
          gender: _gender,
          heightCm: _parseDecimal(_heightController.text)!,
          weightKg: _parseDecimal(_weightController.text)!,
        );

    context.go('/register/health');
  }

  void _clearAgeError() {
    if (_ageError == null) {
      return;
    }

    setState(() => _ageError = null);
  }

  void _clearHeightError() {
    if (_heightError == null) {
      return;
    }

    setState(() => _heightError = null);
  }

  void _clearWeightError() {
    if (_weightError == null) {
      return;
    }

    setState(() => _weightError = null);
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
                    // Header and progress show that account setup is complete.
                    _RegisterTopBar(
                      onBack: () => context.go('/register/account'),
                    ),
                    SizedBox(height: isCompact ? 20 : 24),
                    const _StepProgress(),
                    SizedBox(height: isCompact ? 20 : 24),
                    const _HealthProfileCard(),
                    SizedBox(height: isCompact ? 22 : 26),
                    // Intro copy explains the personal profile step.
                    Text(
                      l10n.registerPersonalTitle,
                      style: Theme.of(context).textTheme.headlineSmall
                          ?.copyWith(
                            color: AppColors.ink,
                            fontSize: 28,
                            height: 1.1,
                            fontWeight: FontWeight.w700,
                          ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      l10n.registerPersonalSubtitle,
                      style: Theme.of(context).textTheme.bodyLarge?.copyWith(
                        color: AppColors.textSecondary,
                        height: 1.3,
                        fontWeight: FontWeight.w500,
                      ),
                    ),
                    const SizedBox(height: 18),
                    // Asked only when the account has no name yet.
                    if (_askName) ...[
                      _PersonalTextField(
                        key: const ValueKey('register-personal-full-name'),
                        controller: _nameController,
                        label: l10n.fullName,
                        hint: l10n.fullNameHint,
                        unit: '',
                        keyboardType: TextInputType.name,
                        textInputAction: TextInputAction.next,
                        errorText: _nameError == 'name'
                            ? l10n.validationNameTooLong
                            : _nameError,
                        onChanged: (_) {
                          if (_nameError != null) {
                            setState(() => _nameError = null);
                          }
                        },
                      ),
                      const SizedBox(height: 13),
                    ],
                    // Numeric profile fields collect age, height, and weight.
                    _PersonalTextField(
                      controller: _ageController,
                      label: l10n.age,
                      hint: l10n.ageHint,
                      unit: l10n.yearsUnit,
                      keyboardType: TextInputType.number,
                      textInputAction: TextInputAction.next,
                      errorText: _ageError == 'age'
                          ? l10n.validationAgeRange
                          : _ageError,
                      onChanged: (_) => _clearAgeError(),
                    ),
                    const SizedBox(height: 13),
                    _PersonalTextField(
                      controller: _heightController,
                      label: l10n.height,
                      hint: l10n.heightHint,
                      unit: l10n.centimetersUnit,
                      keyboardType: TextInputType.number,
                      textInputAction: TextInputAction.next,
                      errorText: _heightError == 'height'
                          ? l10n.validationHeightRange
                          : _heightError,
                      onChanged: (_) => _clearHeightError(),
                    ),
                    const SizedBox(height: 13),
                    _PersonalTextField(
                      controller: _weightController,
                      label: l10n.weight,
                      hint: l10n.weightHint,
                      unit: l10n.kilogramsUnit,
                      keyboardType: TextInputType.number,
                      textInputAction: TextInputAction.done,
                      errorText: _weightError == 'weight'
                          ? l10n.validationWeightRange
                          : _weightError,
                      onChanged: (_) => _clearWeightError(),
                    ),
                    const SizedBox(height: 15),
                    Text(
                      l10n.gender,
                      style: Theme.of(context).textTheme.labelLarge?.copyWith(
                        color: AppColors.ink,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const SizedBox(height: 9),
                    // Gender selection is stored locally until registration is submitted.
                    _GenderSelector(
                      selectedGender: _gender,
                      onChanged: (gender) => setState(() => _gender = gender),
                    ),
                    SizedBox(height: isCompact ? 24 : 30),
                    AppButton(
                      label: l10n.continueButton,
                      icon: Icons.arrow_forward_rounded,
                      iconPosition: AppButtonIconPosition.trailing,
                      onPressed: _continueToHealth,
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

// Top navigation for the personal profile step.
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
          l10n.registerStepLabel(2, 3),
          style: Theme.of(context).textTheme.labelLarge?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w700,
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

// Shows progress through the three registration steps.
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
            isActive: true,
          ),
        ),
        const _StepLine(isActive: false),
        Expanded(
          child: _StepNode(number: '3', label: l10n.stepHealth),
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
                    fontWeight: FontWeight.w700,
                  ),
                ),
        ),
        const SizedBox(height: 8),
        Text(
          label,
          style: Theme.of(context).textTheme.labelMedium?.copyWith(
            color: highlighted ? AppColors.blue : AppColors.textSecondary,
            fontWeight: FontWeight.w700,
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

// Intro card that explains why personal profile data is collected.
class _HealthProfileCard extends StatelessWidget {
  const _HealthProfileCard();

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
              Icons.person_outline_rounded,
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
                  l10n.healthProfileTitle,
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                    color: AppColors.ink,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 3),
                Text(
                  l10n.healthProfileDescription,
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

// Styled numeric input with a unit label such as years, cm, or kg.
class _PersonalTextField extends StatelessWidget {
  const _PersonalTextField({
    required this.controller,
    required this.label,
    required this.hint,
    required this.unit,
    this.keyboardType,
    this.textInputAction,
    this.errorText,
    this.onChanged,
    super.key,
  });

  final TextEditingController controller;
  final String label;
  final String hint;
  final String unit;
  final TextInputType? keyboardType;
  final TextInputAction? textInputAction;
  final String? errorText;
  final ValueChanged<String>? onChanged;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          label,
          style: Theme.of(context).textTheme.labelLarge?.copyWith(
            color: AppColors.ink,
            fontWeight: FontWeight.w700,
          ),
        ),
        const SizedBox(height: 8),
        SizedBox(
          height: 58,
          child: TextField(
            controller: controller,
            keyboardType: keyboardType,
            textInputAction: textInputAction,
            onChanged: onChanged,
            style: const TextStyle(
              color: AppColors.ink,
              fontSize: 16,
              fontWeight: FontWeight.w500,
            ),
            decoration: InputDecoration(
              hintText: hint,
              hintStyle: TextStyle(
                color: AppColors.ink.withValues(alpha: 0.64),
                fontWeight: FontWeight.w500,
              ),
              suffixText: unit,
              suffixStyle: TextStyle(
                color: AppColors.textSecondary.withValues(alpha: 0.8),
                fontSize: 15,
                fontWeight: FontWeight.w700,
              ),
              filled: true,
              fillColor: AppColors.surface.withValues(alpha: 0.76),
              contentPadding: const EdgeInsets.symmetric(
                horizontal: 20,
                vertical: 16,
              ),
              enabledBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(AppRadius.md),
                borderSide: BorderSide(
                  color: AppColors.textSecondary.withValues(alpha: 0.18),
                ),
              ),
              focusedBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(AppRadius.md),
                borderSide: const BorderSide(color: AppColors.blue, width: 1.4),
              ),
            ),
          ),
        ),
        if (errorText != null) ...[
          const SizedBox(height: 6),
          AuthInlineError(errorText!),
        ],
      ],
    );
  }
}

// Builds the selectable gender options for this step.
class _GenderSelector extends StatelessWidget {
  const _GenderSelector({
    required this.selectedGender,
    required this.onChanged,
  });

  final String selectedGender;
  final ValueChanged<String> onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      children: [
        _GenderOption(
          label: l10n.female,
          icon: Icons.woman_rounded,
          isSelected: selectedGender == _RegisterPersonalPageState._female,
          onTap: () => onChanged(_RegisterPersonalPageState._female),
        ),
        const SizedBox(width: 10),
        _GenderOption(
          label: l10n.male,
          icon: Icons.man_rounded,
          isSelected: selectedGender == _RegisterPersonalPageState._male,
          onTap: () => onChanged(_RegisterPersonalPageState._male),
        ),
      ],
    );
  }
}

class _GenderOption extends StatelessWidget {
  const _GenderOption({
    required this.label,
    required this.icon,
    required this.isSelected,
    required this.onTap,
  });

  final String label;
  final IconData icon;
  final bool isSelected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(AppRadius.md),
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 180),
          height: 58,
          decoration: BoxDecoration(
            color: isSelected
                ? AppColors.sky.withValues(alpha: 0.14)
                : AppColors.surface.withValues(alpha: 0.76),
            borderRadius: BorderRadius.circular(AppRadius.md),
            border: Border.all(
              color: isSelected
                  ? AppColors.sky
                  : AppColors.textSecondary.withValues(alpha: 0.14),
              width: isSelected ? 1.6 : 1,
            ),
          ),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Icon(
                icon,
                color: isSelected ? AppColors.blue : AppColors.textSecondary,
                size: 22,
              ),
              const SizedBox(width: 8),
              Text(
                label,
                style: Theme.of(context).textTheme.labelLarge?.copyWith(
                  color: isSelected ? AppColors.blue : AppColors.ink,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
