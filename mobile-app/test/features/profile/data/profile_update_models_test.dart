import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/profile/data/models/update_profile_request_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_response_model.dart';

void main() {
  group('UpdateProfileRequestModel', () {
    test('serializes correct camelCase fields', () {
      final request = const UpdateProfileRequestModel(
        fullName: 'Ahmed',
        age: 32,
        gender: 'MALE',
        heightCm: 174,
        weightKg: 68,
        chronicConditions: ['Hypertension'],
        healthGoals: ['Monitor Vital Signs'],
        allergies: ['Pollen'],
        medications: ['Vitamin D'],
      );

      expect(request.toJson(), {
        'fullName': 'Ahmed',
        'age': 32,
        'gender': 'MALE',
        'heightCm': 174.0,
        'weightKg': 68.0,
        'chronicConditions': ['Hypertension'],
        'healthGoals': ['Monitor Vital Signs'],
        'allergies': ['Pollen'],
        'medications': ['Vitamin D'],
      });
      expect(request.toJson().containsKey('uid'), isFalse);
      expect(request.toJson().containsKey('email'), isFalse);
      expect(request.toJson().containsKey('profileCompleted'), isFalse);
    });

    test('serializes list fields as empty lists when empty', () {
      final request = const UpdateProfileRequestModel(
        fullName: 'Ahmed',
        age: 32,
        gender: 'MALE',
        heightCm: 174,
        weightKg: 68,
        chronicConditions: [],
        healthGoals: [],
        allergies: [],
        medications: [],
      );

      expect(request.toJson()['chronicConditions'], isEmpty);
      expect(request.toJson()['healthGoals'], isEmpty);
      expect(request.toJson()['allergies'], isEmpty);
      expect(request.toJson()['medications'], isEmpty);
    });
  });

  group('UpdateProfileResponseModel', () {
    test('parses success response', () {
      final response = UpdateProfileResponseModel.fromJson({
        'success': true,
        'message': 'Updated',
        'updatedAt': '2026-09-13T12:00:00Z',
      });

      expect(response.success, isTrue);
      expect(response.message, 'Updated');
      expect(response.updatedAt, '2026-09-13T12:00:00Z');
    });
  });
}
