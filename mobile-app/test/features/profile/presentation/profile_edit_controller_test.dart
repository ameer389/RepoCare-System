import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/profile/data/models/profile_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_request_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_response_model.dart';
import 'package:mobile/features/profile/data/repositories/profile_repository.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

void main() {
  test('form initializes from existing ProfileModel', () async {
    final container = await _container(
      _FakeProfileRepository(profile: _profile()),
    );
    addTearDown(container.dispose);

    final state = container.read(profileEditControllerProvider);

    expect(state.fullName, 'Ahmed');
    expect(state.email, 'ahmed@example.com');
    expect(state.age, '32');
    expect(state.gender, 'MALE');
    expect(state.heightCm, '174');
    expect(state.weightKg, '68');
    expect(state.allergies, ['Pollen']);
  });

  test('validation fails for empty fullName', () async {
    final container = await _container(
      _FakeProfileRepository(profile: _profile()),
    );
    addTearDown(container.dispose);

    final controller = container.read(profileEditControllerProvider.notifier);
    controller.updateFullName('');

    expect(controller.validate(AppLocalizationsEn()), isFalse);
    expect(
      container.read(profileEditControllerProvider).fullNameError,
      'Full name is required',
    );
  });

  test('validation fails for invalid age, height, and weight', () async {
    final container = await _container(
      _FakeProfileRepository(profile: _profile()),
    );
    addTearDown(container.dispose);

    final controller = container.read(profileEditControllerProvider.notifier);
    controller.updateAge('0');
    controller.updateHeight('');
    controller.updateWeight('-1');

    expect(controller.validate(AppLocalizationsEn()), isFalse);
    final state = container.read(profileEditControllerProvider);
    expect(state.ageError, 'Enter an age from 1 to 120.');
    expect(state.heightError, 'Enter a height from 50 to 250 cm.');
    expect(state.weightError, 'Enter a weight from 2 to 400 kg.');
  });

  test('validation allows empty allergies and medications', () async {
    final container = await _container(
      _FakeProfileRepository(
        profile: _profile(allergies: const [], medications: const []),
      ),
    );
    addTearDown(container.dispose);

    final controller = container.read(profileEditControllerProvider.notifier);

    expect(controller.validate(AppLocalizationsEn()), isTrue);
  });

  test('update success calls repository with correct request', () async {
    final repository = _FakeProfileRepository(profile: _profile());
    final container = await _container(repository);
    addTearDown(container.dispose);

    final controller = container.read(profileEditControllerProvider.notifier);
    controller.updateFullName('  Ahmed Updated  ');
    controller.addAllergy(' Peanuts ');
    controller.addMedication(' Vitamin D ');

    final success = await controller.submit(AppLocalizationsEn());

    expect(success, isTrue);
    expect(repository.lastRequest?.fullName, 'Ahmed Updated');
    expect(repository.lastRequest?.gender, 'MALE');
    expect(repository.lastRequest?.allergies, ['Pollen', 'Peanuts']);
    expect(repository.lastRequest?.medications, ['Vitamin D']);
  });

  test('update failure shows clean error state', () async {
    final repository = _FakeProfileRepository(
      profile: _profile(),
      failUpdate: true,
    );
    final container = await _container(repository);
    addTearDown(container.dispose);

    final success = await container
        .read(profileEditControllerProvider.notifier)
        .submit(AppLocalizationsEn());

    expect(success, isFalse);
    expect(
      container.read(profileEditControllerProvider).submitError,
      'Unable to update profile',
    );
  });

  test('indexed 422 highlights list item and retains form data', () async {
    final options = RequestOptions(path: '/profile');
    final repository = _FakeProfileRepository(
      profile: _profile(),
      updateError: DioException(
        requestOptions: options,
        response: Response(
          requestOptions: options,
          statusCode: 422,
          data: {
            'errors': [
              {'field': 'allergies[0]', 'message': 'invalid item'},
            ],
          },
        ),
      ),
    );
    final container = await _container(repository);
    addTearDown(container.dispose);
    final controller = container.read(profileEditControllerProvider.notifier);
    controller.updateFullName('Updated name');
    expect(await controller.submit(AppLocalizationsEn()), isFalse);
    final state = container.read(profileEditControllerProvider);
    expect(state.fullName, 'Updated name');
    expect(state.allergies, ['Pollen']);
    expect(state.listErrors['allergies'], contains('Pollen'));
    expect(state.submitError, AppLocalizationsEn().validationFailed);
  });
}

Future<ProviderContainer> _container(ProfileRepository repository) async {
  final container = ProviderContainer(
    overrides: [profileRepositoryProvider.overrideWith((ref) => repository)],
  );

  await container.read(profileControllerProvider.future);
  await container.pump();
  return container;
}

ProfileModel _profile({
  List<String> allergies = const ['Pollen'],
  List<String> medications = const [],
}) {
  return ProfileModel(
    uid: 'uid-1',
    email: 'ahmed@example.com',
    fullName: 'Ahmed',
    age: 32,
    gender: 'MALE',
    heightCm: 174,
    weightKg: 68,
    chronicConditions: const ['Hypertension'],
    healthGoals: const ['Monitor Vital Signs'],
    allergies: allergies,
    medications: medications,
  );
}

class _FakeProfileRepository implements ProfileRepository {
  _FakeProfileRepository({
    required this.profile,
    this.failUpdate = false,
    this.updateError,
  });

  ProfileModel profile;
  final bool failUpdate;
  final Object? updateError;
  UpdateProfileRequestModel? lastRequest;

  @override
  Future<ProfileModel> getProfile() async {
    return profile;
  }

  @override
  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) async {
    if (failUpdate) {
      throw Exception('update failed');
    }
    if (updateError != null) throw updateError!;

    lastRequest = request;
    profile = ProfileModel(
      uid: profile.uid,
      email: profile.email,
      fullName: request.fullName,
      age: request.age,
      gender: request.gender,
      heightCm: request.heightCm,
      weightKg: request.weightKg,
      chronicConditions: request.chronicConditions,
      healthGoals: request.healthGoals,
      allergies: request.allergies,
      medications: request.medications,
    );
    return const UpdateProfileResponseModel(
      success: true,
      message: 'Updated',
      updatedAt: '2026-09-13T12:00:00Z',
    );
  }
}
