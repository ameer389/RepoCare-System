import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../l10n/app_localizations.dart';
import '../../../../core/cache/session_cache.dart';
import '../../../../core/network/validation_errors.dart';
import '../../../../core/validation/profile_contract_validation.dart';
import '../../../dashboard/presentation/providers/dashboard_providers.dart';
import '../../data/models/profile_model.dart';
import '../../data/models/update_profile_request_model.dart';
import '../providers/profile_providers.dart';

class ProfileEditState {
  const ProfileEditState({
    this.originalProfile,
    this.fullName = '',
    this.email = '',
    this.age = '',
    this.gender = '',
    this.heightCm = '',
    this.weightKg = '',
    this.chronicConditions = const [],
    this.healthGoals = const [],
    this.allergies = const [],
    this.medications = const [],
    this.fullNameError,
    this.ageError,
    this.genderError,
    this.heightError,
    this.weightError,
    this.submitError,
    this.listErrors = const {},
    this.isLoading = false,
    this.isSubmitting = false,
    this.didSubmitSuccessfully = false,
  });

  factory ProfileEditState.loading() {
    return const ProfileEditState(isLoading: true);
  }

  factory ProfileEditState.fromProfile(ProfileModel profile) {
    return ProfileEditState(
      originalProfile: profile,
      fullName: profile.fullName,
      email: profile.email,
      age: profile.age?.toString() ?? '',
      gender: _normalizeGender(profile.gender),
      heightCm: _formatNumber(profile.heightCm),
      weightKg: _formatNumber(profile.weightKg),
      chronicConditions: List.of(profile.chronicConditions),
      healthGoals: List.of(profile.healthGoals),
      allergies: List.of(profile.allergies),
      medications: List.of(profile.medications),
    );
  }

  final ProfileModel? originalProfile;
  final String fullName;
  final String email;
  final String age;
  final String gender;
  final String heightCm;
  final String weightKg;
  final List<String> chronicConditions;
  final List<String> healthGoals;
  final List<String> allergies;
  final List<String> medications;
  final String? fullNameError;
  final String? ageError;
  final String? genderError;
  final String? heightError;
  final String? weightError;
  final String? submitError;
  final Map<String, String> listErrors;
  final bool isLoading;
  final bool isSubmitting;
  final bool didSubmitSuccessfully;

  bool get isReady => originalProfile != null && !isLoading;

  bool get hasUnsavedChanges {
    final original = originalProfile;
    if (original == null) {
      return false;
    }

    final initial = ProfileEditState.fromProfile(original);
    return fullName.trim() != initial.fullName.trim() ||
        age.trim() != initial.age ||
        gender != initial.gender ||
        heightCm.trim() != initial.heightCm ||
        weightKg.trim() != initial.weightKg ||
        !_sameList(chronicConditions, initial.chronicConditions) ||
        !_sameList(healthGoals, initial.healthGoals) ||
        !_sameList(allergies, initial.allergies) ||
        !_sameList(medications, initial.medications);
  }

  ProfileEditState copyWith({
    ProfileModel? originalProfile,
    String? fullName,
    String? email,
    String? age,
    String? gender,
    String? heightCm,
    String? weightKg,
    List<String>? chronicConditions,
    List<String>? healthGoals,
    List<String>? allergies,
    List<String>? medications,
    String? fullNameError,
    String? ageError,
    String? genderError,
    String? heightError,
    String? weightError,
    String? submitError,
    Map<String, String>? listErrors,
    bool clearFullNameError = false,
    bool clearAgeError = false,
    bool clearGenderError = false,
    bool clearHeightError = false,
    bool clearWeightError = false,
    bool clearSubmitError = false,
    bool? isLoading,
    bool? isSubmitting,
    bool? didSubmitSuccessfully,
  }) {
    return ProfileEditState(
      originalProfile: originalProfile ?? this.originalProfile,
      fullName: fullName ?? this.fullName,
      email: email ?? this.email,
      age: age ?? this.age,
      gender: gender ?? this.gender,
      heightCm: heightCm ?? this.heightCm,
      weightKg: weightKg ?? this.weightKg,
      chronicConditions: chronicConditions ?? this.chronicConditions,
      healthGoals: healthGoals ?? this.healthGoals,
      allergies: allergies ?? this.allergies,
      medications: medications ?? this.medications,
      fullNameError: clearFullNameError
          ? null
          : fullNameError ?? this.fullNameError,
      ageError: clearAgeError ? null : ageError ?? this.ageError,
      genderError: clearGenderError ? null : genderError ?? this.genderError,
      heightError: clearHeightError ? null : heightError ?? this.heightError,
      weightError: clearWeightError ? null : weightError ?? this.weightError,
      submitError: clearSubmitError ? null : submitError ?? this.submitError,
      listErrors: listErrors ?? this.listErrors,
      isLoading: isLoading ?? this.isLoading,
      isSubmitting: isSubmitting ?? this.isSubmitting,
      didSubmitSuccessfully:
          didSubmitSuccessfully ?? this.didSubmitSuccessfully,
    );
  }

  UpdateProfileRequestModel? toRequest() {
    final parsedAge = int.tryParse(age.trim());
    final parsedHeight = double.tryParse(heightCm.trim());
    final parsedWeight = double.tryParse(weightKg.trim());

    if (!ProfileContractValidation.name(fullName.trim()) ||
        !ProfileContractValidation.age(parsedAge) ||
        !ProfileContractValidation.height(parsedHeight) ||
        !ProfileContractValidation.weight(parsedWeight) ||
        !ProfileContractValidation.list(chronicConditions) ||
        !ProfileContractValidation.list(healthGoals) ||
        !ProfileContractValidation.list(allergies) ||
        !ProfileContractValidation.list(medications)) {
      return null;
    }

    return UpdateProfileRequestModel(
      fullName: fullName.trim(),
      age: parsedAge!,
      gender: gender,
      heightCm: parsedHeight!,
      weightKg: parsedWeight!,
      chronicConditions: chronicConditions,
      healthGoals: healthGoals,
      allergies: allergies,
      medications: medications,
    );
  }

  static String _formatNumber(double? value) {
    if (value == null) {
      return '';
    }

    return value.roundToDouble() == value
        ? value.toInt().toString()
        : value.toString();
  }
}

class ProfileEditController extends Notifier<ProfileEditState> {
  @override
  ProfileEditState build() {
    final profileState = ref.watch(profileControllerProvider);

    return profileState.when(
      data: (state) => ProfileEditState.fromProfile(state.profile),
      error: (_, _) => const ProfileEditState(),
      loading: ProfileEditState.loading,
    );
  }

  void updateFullName(String value) {
    state = state.copyWith(
      fullName: value,
      clearFullNameError: true,
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void updateAge(String value) {
    state = state.copyWith(
      age: value,
      clearAgeError: true,
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void updateGender(String value) {
    state = state.copyWith(
      gender: _normalizeGender(value),
      clearGenderError: true,
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void updateHeight(String value) {
    state = state.copyWith(
      heightCm: value,
      clearHeightError: true,
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void updateWeight(String value) {
    state = state.copyWith(
      weightKg: value,
      clearWeightError: true,
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void addChronicCondition(String value) {
    state = state.copyWith(
      chronicConditions: _addToList(state.chronicConditions, value),
      listErrors: {...state.listErrors}..remove('chronicConditions'),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void removeChronicCondition(String value) {
    state = state.copyWith(
      chronicConditions: _removeFromList(state.chronicConditions, value),
      listErrors: {...state.listErrors}..remove('chronicConditions'),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void addHealthGoal(String value) {
    state = state.copyWith(
      healthGoals: _addToList(state.healthGoals, value),
      listErrors: {...state.listErrors}..remove('healthGoals'),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void removeHealthGoal(String value) {
    state = state.copyWith(
      healthGoals: _removeFromList(state.healthGoals, value),
      listErrors: {...state.listErrors}..remove('healthGoals'),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void addAllergy(String value) {
    state = state.copyWith(
      allergies: _addToList(state.allergies, value),
      listErrors: {...state.listErrors}..remove('allergies'),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void removeAllergy(String value) {
    state = state.copyWith(
      allergies: _removeFromList(state.allergies, value),
      listErrors: {...state.listErrors}..remove('allergies'),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void addMedication(String value) {
    state = state.copyWith(
      medications: _addToList(state.medications, value),
      listErrors: {...state.listErrors}..remove('medications'),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void removeMedication(String value) {
    state = state.copyWith(
      medications: _removeFromList(state.medications, value),
      listErrors: {...state.listErrors}..remove('medications'),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  bool validate(AppLocalizations l10n) {
    final request = state.toRequest();
    final parsedAge = int.tryParse(state.age.trim());
    final parsedHeight = double.tryParse(state.heightCm.trim());
    final parsedWeight = double.tryParse(state.weightKg.trim());
    final cleanGender = _normalizeGender(state.gender);

    final fullNameError = state.fullName.trim().isEmpty
        ? l10n.fullNameRequired
        : !ProfileContractValidation.name(state.fullName.trim())
        ? l10n.validationNameTooLong
        : null;
    final ageError = !ProfileContractValidation.age(parsedAge)
        ? l10n.validationAgeRange
        : null;
    final genderError = cleanGender != 'MALE' && cleanGender != 'FEMALE'
        ? l10n.selectGender
        : null;
    final heightError = !ProfileContractValidation.height(parsedHeight)
        ? l10n.validationHeightRange
        : null;
    final weightError = !ProfileContractValidation.weight(parsedWeight)
        ? l10n.validationWeightRange
        : null;
    final listErrors = <String, String>{};
    for (final entry in <String, List<String>>{
      'chronicConditions': state.chronicConditions,
      'healthGoals': state.healthGoals,
      'allergies': state.allergies,
      'medications': state.medications,
    }.entries) {
      if (!ProfileContractValidation.list(entry.value)) {
        listErrors[entry.key] = entry.value.length > 20
            ? l10n.validationListLimit
            : entry.value.any(
                (value) => value.trim().isEmpty || value.length > 100,
              )
            ? l10n.validationListItem
            : l10n.validationListDuplicate;
      }
    }

    state = state.copyWith(
      gender: cleanGender,
      listErrors: listErrors,
      fullNameError: fullNameError,
      ageError: ageError,
      genderError: genderError,
      heightError: heightError,
      weightError: weightError,
      clearFullNameError: fullNameError == null,
      clearAgeError: ageError == null,
      clearGenderError: genderError == null,
      clearHeightError: heightError == null,
      clearWeightError: weightError == null,
      clearSubmitError: true,
    );

    return request != null &&
        fullNameError == null &&
        ageError == null &&
        genderError == null &&
        heightError == null &&
        weightError == null &&
        listErrors.isEmpty;
  }

  Future<bool> submit(AppLocalizations l10n) async {
    if (state.isSubmitting || !validate(l10n)) {
      return false;
    }

    final request = state.toRequest();
    if (request == null) {
      return false;
    }

    state = state.copyWith(
      isSubmitting: true,
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );

    try {
      // Profile updates go through the backend API only.
      await ref.read(profileRepositoryProvider).updateProfile(request);
      await ref.read(profileControllerProvider.notifier).refresh();
      ref.refreshSessionData(dashboardControllerProvider);
      state = state.copyWith(isSubmitting: false, didSubmitSuccessfully: true);
      return true;
    } on Object catch (error) {
      final fields = validationFields(error);
      final lists = <String, String>{};
      for (final field in <String>[
        'chronicConditions',
        'healthGoals',
        'allergies',
        'medications',
      ]) {
        if (fields.containsKey(field)) {
          final index = fields[field];
          final values = switch (field) {
            'chronicConditions' => state.chronicConditions,
            'healthGoals' => state.healthGoals,
            'allergies' => state.allergies,
            _ => state.medications,
          };
          lists[field] = index != null && index < values.length
              ? '${values[index]}: ${l10n.validationListItem}'
              : l10n.validationFailed;
        }
      }
      state = state.copyWith(
        isSubmitting: false,
        fullNameError: fields.containsKey('fullName')
            ? l10n.validationNameTooLong
            : null,
        ageError: fields.containsKey('age') ? l10n.validationAgeRange : null,
        heightError: fields.containsKey('heightCm')
            ? l10n.validationHeightRange
            : null,
        weightError: fields.containsKey('weightKg')
            ? l10n.validationWeightRange
            : null,
        listErrors: lists,
        submitError: fields.isEmpty
            ? l10n.unableToUpdateProfile
            : l10n.validationFailed,
      );
      return false;
    }
  }
}

String _normalizeGender(String value) {
  return value.trim().toUpperCase();
}

List<String> _addToList(List<String> values, String value) {
  return [...values, value.trim()];
}

List<String> _removeFromList(List<String> values, String value) {
  return values.where((item) => item != value).toList(growable: false);
}

bool _sameList(List<String> a, List<String> b) {
  if (a.length != b.length) {
    return false;
  }

  for (var index = 0; index < a.length; index += 1) {
    if (a[index] != b[index]) {
      return false;
    }
  }

  return true;
}
