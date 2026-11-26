import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/validation_errors.dart';
import 'package:mobile/core/validation/profile_contract_validation.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';

void main() {
  test('profile bounds are inclusive', () {
    expect(
      ProfileContractValidation.name(List.filled(100, 'a').join()),
      isTrue,
    );
    expect(
      ProfileContractValidation.name(List.filled(101, 'a').join()),
      isFalse,
    );
    expect(ProfileContractValidation.name('   '), isFalse);
    for (final age in [1, 120]) {
      expect(ProfileContractValidation.age(age), isTrue);
    }
    for (final age in [0, 121]) {
      expect(ProfileContractValidation.age(age), isFalse);
    }
    for (final height in [50.0, 250.0]) {
      expect(ProfileContractValidation.height(height), isTrue);
    }
    for (final height in [49.9, 250.1]) {
      expect(ProfileContractValidation.height(height), isFalse);
    }
    for (final weight in [2.0, 400.0]) {
      expect(ProfileContractValidation.weight(weight), isTrue);
    }
    for (final weight in [1.9, 400.1]) {
      expect(ProfileContractValidation.weight(weight), isFalse);
    }
  });

  test('lists follow exact backend duplicate semantics', () {
    expect(
      ProfileContractValidation.list(List.generate(20, (i) => '$i')),
      isTrue,
    );
    expect(
      ProfileContractValidation.list(List.generate(21, (i) => '$i')),
      isFalse,
    );
    expect(
      ProfileContractValidation.list([List.filled(100, 'a').join()]),
      isTrue,
    );
    expect(
      ProfileContractValidation.list([List.filled(101, 'a').join()]),
      isFalse,
    );
    expect(ProfileContractValidation.list(['  ']), isFalse);
    expect(ProfileContractValidation.list(['A', 'A']), isFalse);
    expect(ProfileContractValidation.list(['A', 'a']), isTrue);
  });

  test('onboarding request guard checks all supported fields', () {
    const valid = AuthOnboardingDraft(
      fullName: 'A',
      email: 'a@example.com',
      age: 1,
      gender: 'MALE',
      heightCm: 50,
      weightKg: 2,
      chronicConditions: ['Condition'],
      healthGoals: ['Goal'],
    );
    expect(valid.toCompleteRegistrationRequest(), isNotNull);
    expect(valid.copyWith(age: 121).toCompleteRegistrationRequest(), isNull);
    expect(
      valid.copyWith(heightCm: 251).toCompleteRegistrationRequest(),
      isNull,
    );
    expect(
      valid.copyWith(weightKg: 401).toCompleteRegistrationRequest(),
      isNull,
    );
    expect(
      valid
          .copyWith(chronicConditions: List.generate(21, (i) => '$i'))
          .toCompleteRegistrationRequest(),
      isNull,
    );
  });

  test('structured 422 field paths retain indexed parent and index', () {
    final options = RequestOptions(path: '/profile');
    final error = DioException(
      requestOptions: options,
      response: Response(
        requestOptions: options,
        statusCode: 422,
        data: {
          'errors': [
            {'field': 'allergies[0]', 'message': 'must not be blank'},
            {'field': 'age', 'message': 'out of range'},
            {'field': 'invalid.path', 'message': 'ignored'},
          ],
        },
      ),
    );
    expect(validationFields(error), {'allergies': 0, 'age': null});
  });
}
