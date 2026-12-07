import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_choice_chip.dart';
import '../../../../core/widgets/app_text_field.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../../core/validation/profile_contract_validation.dart';
import '../providers/auth_providers.dart';
import '../widgets/auth_feature_card.dart';
import '../widgets/auth_header.dart';
import '../widgets/auth_scaffold.dart';
import '../widgets/auth_step_indicator.dart';
import '../widgets/auth_title_block.dart';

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

    return AuthScaffold(
      // Header and progress show that account setup is complete.
      header: AuthHeader(
        title: l10n.registerStepLabel(2, 3),
        onBack: () => context.go('/register/account'),
      ),
      bottom: AppButton(
        key: const ValueKey('register-next-button'),
        label: l10n.continueButton,
        icon: Icons.arrow_forward_rounded,
        iconPosition: AppButtonIconPosition.trailing,
        useGradient: true,
        onPressed: _continueToHealth,
      ),
      children: [
        const AuthStepIndicator(currentStep: 2),
        const SizedBox(height: AppSpacing.lg),
        AuthFeatureCard(
          icon: Icons.person_outline_rounded,
          title: l10n.healthProfileTitle,
          description: l10n.healthProfileDescription,
        ),
        const SizedBox(height: AppSpacing.lg),
        // Intro copy explains the personal profile step.
        AuthTitleBlock(
          title: l10n.registerPersonalTitle,
          subtitle: l10n.registerPersonalSubtitle,
        ),
        const SizedBox(height: 20),
        // Asked only when the account has no name yet.
        if (_askName) ...[
          AppTextField(
            key: const ValueKey('register-personal-full-name'),
            controller: _nameController,
            label: l10n.fullName,
            labelPlacement: AppTextFieldLabel.above,
            hint: l10n.fullNameHint,
            prefixIcon: Icons.person_outline_rounded,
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
          const SizedBox(height: 14),
        ],
        // Numeric profile fields collect age, height, and weight.
        AppTextField(
          key: const ValueKey('register-age-field'),
          controller: _ageController,
          label: l10n.age,
          labelPlacement: AppTextFieldLabel.above,
          hint: l10n.ageHint,
          suffixText: l10n.yearsUnit,
          keyboardType: TextInputType.number,
          textInputAction: TextInputAction.next,
          errorText: _ageError == 'age' ? l10n.validationAgeRange : _ageError,
          onChanged: (_) => _clearAgeError(),
        ),
        const SizedBox(height: 14),
        AppTextField(
          key: const ValueKey('register-height-field'),
          controller: _heightController,
          label: l10n.height,
          labelPlacement: AppTextFieldLabel.above,
          hint: l10n.heightHint,
          suffixText: l10n.centimetersUnit,
          keyboardType: TextInputType.number,
          textInputAction: TextInputAction.next,
          errorText: _heightError == 'height'
              ? l10n.validationHeightRange
              : _heightError,
          onChanged: (_) => _clearHeightError(),
        ),
        const SizedBox(height: 14),
        AppTextField(
          key: const ValueKey('register-weight-field'),
          controller: _weightController,
          label: l10n.weight,
          labelPlacement: AppTextFieldLabel.above,
          hint: l10n.weightHint,
          suffixText: l10n.kilogramsUnit,
          keyboardType: TextInputType.number,
          textInputAction: TextInputAction.done,
          errorText: _weightError == 'weight'
              ? l10n.validationWeightRange
              : _weightError,
          onChanged: (_) => _clearWeightError(),
        ),
        const SizedBox(height: 18),
        Text(
          l10n.gender,
          style: AppTextStyles.label.copyWith(fontWeight: FontWeight.w600),
        ),
        const SizedBox(height: AppSpacing.sm),
        // Gender selection is stored locally until registration is submitted.
        _GenderSelector(
          selectedGender: _gender,
          onChanged: (gender) => setState(() => _gender = gender),
        ),
      ],
    );
  }
}

// The two gender cards of this step (a single choice).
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
        Expanded(
          child: _genderCard(
            value: _RegisterPersonalPageState._female,
            label: l10n.female,
            icon: Icons.woman_rounded,
          ),
        ),
        const SizedBox(width: 10),
        Expanded(
          child: _genderCard(
            value: _RegisterPersonalPageState._male,
            label: l10n.male,
            icon: Icons.man_rounded,
          ),
        ),
      ],
    );
  }

  Widget _genderCard({
    required String value,
    required String label,
    required IconData icon,
  }) {
    final selected = selectedGender == value;
    return AppChoiceChip(
      key: ValueKey('register-gender-$value'),
      label: label,
      selected: selected,
      showCheck: true,
      leading: Icon(
        icon,
        color: selected ? AppColors.brand : AppColors.textSecondary,
      ),
      onSelected: () => onChanged(value),
    );
  }
}
