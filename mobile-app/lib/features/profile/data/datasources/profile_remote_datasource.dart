import '../../../../core/network/dio_client.dart';
import '../models/profile_model.dart';
import '../models/update_profile_request_model.dart';
import '../models/update_profile_response_model.dart';

class ProfileRemoteDatasource {
  const ProfileRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  Future<ProfileModel> getProfile() async {
    final response = await _dioClient.dio.get<Map<String, dynamic>>('/profile');
    final data = response.data?['data'] as Map<String, dynamic>;

    return ProfileModel.fromJson(data);
  }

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
