import '../../../../core/network/dio_client.dart';
import '../../../../core/network/models/api_response.dart';
import '../models/profile_model.dart';
import '../models/update_profile_request_model.dart';
import '../models/update_profile_response_model.dart';

// Calls profile-related backend endpoints through Dio.
// Profile data comes from the backend API, not direct Firestore access.
class ProfileRemoteDatasource {
  const ProfileRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  // Loads the current user's profile from the backend.
  Future<ProfileModel> getProfile() async {
    final response = await _dioClient.dio.get<Map<String, dynamic>>('/profile');
    final envelope = ApiResponse<ProfileModel>.fromJson(
      response.data ?? const <String, dynamic>{},
      (json) => ProfileModel.fromJson(_asMap(json)),
    );

    final profile = envelope.data;
    if (profile == null) {
      throw StateError('Profile response did not include profile data.');
    }

    return profile;
  }

  // Sends profile edits to the backend.
  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) async {
    final response = await _dioClient.dio.put<Map<String, dynamic>>(
      '/profile',
      data: request.toJson(),
    );
    final responseData = response.data ?? const <String, dynamic>{};
    final envelope = ApiResponse<UpdateProfileResponseModel>.fromJson(
      responseData,
      (json) => UpdateProfileResponseModel.fromJson({
        ...responseData,
        ..._asMap(json),
      }),
    );

    final updateResponse = envelope.data;
    if (updateResponse == null) {
      throw StateError('Profile response did not include update data.');
    }

    return updateResponse;
  }

  static Map<String, dynamic> _asMap(Object? value) {
    if (value is Map<String, dynamic>) {
      return value;
    }
    if (value is Map) {
      return Map<String, dynamic>.from(value);
    }

    return const <String, dynamic>{};
  }
}
