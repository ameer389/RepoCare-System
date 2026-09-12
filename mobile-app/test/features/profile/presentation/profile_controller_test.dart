import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/profile/data/models/profile_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_request_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_response_model.dart';
import 'package:mobile/features/profile/data/repositories/profile_repository.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';

void main() {
  test('Profile controller loads profile successfully', () async {
    final container = _container(_FakeProfileRepository(profile: _profile()));
    addTearDown(container.dispose);

    final state = await container.read(profileControllerProvider.future);

    expect(state.profile.fullName, 'Ahmed');
    expect(state.hasMissingOptionalHealthDetails, isFalse);
  });

  test('Profile controller exposes error state', () async {
    final container = _container(_FakeProfileRepository(shouldFail: true));
    addTearDown(container.dispose);

    container.read(profileControllerProvider);
    await container.pump();

    expect(container.read(profileControllerProvider).hasError, isTrue);
  });
}

ProviderContainer _container(ProfileRepository repository) {
  return ProviderContainer(
    overrides: [profileRepositoryProvider.overrideWith((ref) => repository)],
  );
}

ProfileModel _profile() {
  return const ProfileModel(
    uid: 'uid-1',
    email: 'ahmed@example.com',
    fullName: 'Ahmed',
    age: 32,
    gender: 'MALE',
    heightCm: 174,
    weightKg: 68,
    chronicConditions: ['Hypertension'],
    healthGoals: ['Monitor Vital Signs'],
    allergies: ['Penicillin'],
    medications: ['Amlodipine'],
  );
}

class _FakeProfileRepository implements ProfileRepository {
  _FakeProfileRepository({ProfileModel? profile, this.shouldFail = false})
    : profile = profile ?? _profile();

  final ProfileModel profile;
  final bool shouldFail;

  @override
  Future<ProfileModel> getProfile() async {
    if (shouldFail) {
      throw Exception('profile failed');
    }

    return profile;
  }

  @override
  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) {
    throw UnimplementedError();
  }
}
