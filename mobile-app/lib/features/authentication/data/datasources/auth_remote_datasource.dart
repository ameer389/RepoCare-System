import '../../../../core/network/dio_client.dart';
import '../models/complete_registration_request_model.dart';
import '../models/complete_registration_response_model.dart';
import '../models/current_user_model.dart';

class AuthRemoteDatasource {
  const AuthRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  Future<CurrentUserModel> getCurrentUser() async {
    final response = await _dioClient.dio.get<Map<String, dynamic>>('/auth/me');
    final data = response.data?['data'] as Map<String, dynamic>;

    return CurrentUserModel.fromJson(data);
  }

  Future<CompleteRegistrationResponseModel> completeRegistration(
    CompleteRegistrationRequestModel request,
  ) async {
    final response = await _dioClient.dio.post<Map<String, dynamic>>(
      '/auth/complete-registration',
      data: request.toJson(),
    );
    final data = response.data?['data'] as Map<String, dynamic>;

    return CompleteRegistrationResponseModel.fromJson(data);
  }
}
