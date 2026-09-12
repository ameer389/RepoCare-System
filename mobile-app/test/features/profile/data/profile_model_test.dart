import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/profile/data/models/profile_model.dart';

void main() {
  group('ProfileModel', () {
    test('parses profile with allergies and medications', () {
      final model = ProfileModel.fromJson({
        'uid': 'uid-1',
        'email': 'ahmed@example.com',
        'fullName': 'Ahmed',
        'age': 32,
        'gender': 'MALE',
        'heightCm': 174,
        'weightKg': 68,
        'chronicConditions': ['Hypertension'],
        'healthGoals': ['Monitor Vital Signs'],
        'allergies': ['Penicillin', 'Pollen'],
        'medications': ['Amlodipine 5 mg daily'],
      });

      expect(model.uid, 'uid-1');
      expect(model.email, 'ahmed@example.com');
      expect(model.fullName, 'Ahmed');
      expect(model.age, 32);
      expect(model.gender, 'MALE');
      expect(model.heightCm, 174);
      expect(model.weightKg, 68);
      expect(model.chronicConditions, ['Hypertension']);
      expect(model.healthGoals, ['Monitor Vital Signs']);
      expect(model.allergies, ['Penicillin', 'Pollen']);
      expect(model.medications, ['Amlodipine 5 mg daily']);
      expect(model.hasMissingOptionalHealthDetails, isFalse);
    });

    test(
      'parses profile when allergies and medications are empty or missing',
      () {
        final model = ProfileModel.fromJson({
          'uid': 'uid-1',
          'email': 'ahmed@example.com',
          'fullName': 'Ahmed',
          'age': 32,
          'gender': 'MALE',
          'heightCm': 174,
          'weightKg': 68,
          'chronicConditions': [],
          'healthGoals': [],
          'allergies': [],
        });

        expect(model.allergies, isEmpty);
        expect(model.medications, isEmpty);
        expect(model.chronicConditions, isEmpty);
        expect(model.healthGoals, isEmpty);
        expect(model.hasMissingOptionalHealthDetails, isTrue);
      },
    );
  });
}
