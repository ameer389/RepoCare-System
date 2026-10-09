import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../l10n/app_localizations.dart';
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
      chronicConditions: _normalizeList(profile.chronicConditions),
      healthGoals: _normalizeList(profile.healthGoals),
      allergies: _normalizeList(profile.allergies),
      medications: _normalizeList(profile.medications),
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

    if (parsedAge == null || parsedHeight == null || parsedWeight == null) {
      return null;
    }

    return UpdateProfileRequestModel(
      fullName: fullName.trim(),
      age: parsedAge,
      gender: gender,
      heightCm: parsedHeight,
      weightKg: parsedWeight,
      chronicConditions: _normalizeList(chronicConditions),
      healthGoals: _normalizeList(healthGoals),
      allergies: _normalizeList(allergies),
      medications: _normalizeList(medications),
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
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void removeChronicCondition(String value) {
    state = state.copyWith(
      chronicConditions: _removeFromList(state.chronicConditions, value),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void addHealthGoal(String value) {
    state = state.copyWith(
      healthGoals: _addToList(state.healthGoals, value),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void removeHealthGoal(String value) {
    state = state.copyWith(
      healthGoals: _removeFromList(state.healthGoals, value),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void addAllergy(String value) {
    state = state.copyWith(
      allergies: _addToList(state.allergies, value),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void removeAllergy(String value) {
    state = state.copyWith(
      allergies: _removeFromList(state.allergies, value),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void addMedication(String value) {
    state = state.copyWith(
      medications: _addToList(state.medications, value),
      clearSubmitError: true,
      didSubmitSuccessfully: false,
    );
  }

  void removeMedication(String value) {
    state = state.copyWith(
      medications: _removeFromList(state.medications, value),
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
        : null;
    final ageError = parsedAge == null || parsedAge <= 0
        ? l10n.enterValidAge
        : null;
    final genderError = cleanGender != 'MALE' && cleanGender != 'FEMALE'
        ? l10n.selectGender
        : null;
    final heightError = parsedHeight == null || parsedHeight <= 0
        ? l10n.enterValidHeight
        : null;
    final weightError = parsedWeight == null || parsedWeight <= 0
        ? l10n.enterValidWeight
        : null;

    state = state.copyWith(
      gender: cleanGender,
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
        weightError == null;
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
      ref.invalidate(dashboardControllerProvider);
      state = state.copyWith(isSubmitting: false, didSubmitSuccessfully: true);
      return true;
    } on Object {
      state = state.copyWith(
        isSubmitting: false,
        submitError: l10n.unableToUpdateProfile,
      );
      return false;
    }
  }
}

String _normalizeGender(String value) {
  return value.trim().toUpperCase();
}

List<String> _normalizeList(List<String> values) {
  final seen = <String>{};
  final cleaned = <String>[];

  for (final value in values) {
    final trimmed = value.trim();
    final key = trimmed.toLowerCase();
    if (trimmed.isEmpty || seen.contains(key)) {
      continue;
    }

    seen.add(key);
    cleaned.add(trimmed);
  }

  return cleaned;
}

List<String> _addToList(List<String> values, String value) {
  return _normalizeList([...values, value]);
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
