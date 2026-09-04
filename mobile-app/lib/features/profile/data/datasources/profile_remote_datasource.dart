import '../../../../core/network/dio_client.dart';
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
    final data = response.data?['data'] as Map<String, dynamic>;

    return ProfileModel.fromJson(data);
  }

  // Sends profile edits to the backend.
  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) async {
    final response = await _dioClient.dio.put<Map<String, dynamic>>(
      '/profile',
      data: request.toJson(),
    );
    final data = response.data?['data'] as Map<String, dynamic>;

    return UpdateProfileResponseModel.fromJson(data);
  }
}
