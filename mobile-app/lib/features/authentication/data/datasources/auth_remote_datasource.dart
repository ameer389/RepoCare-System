import '../../../../core/network/dio_client.dart';
import '../models/complete_registration_request_model.dart';
import '../models/complete_registration_response_model.dart';
import '../models/current_user_model.dart';

// Calls authentication-related backend endpoints through Dio.
// The mobile app uses the backend API instead of reading Firestore directly.
class AuthRemoteDatasource {
  const AuthRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  // Gets the signed-in user's profile state from the backend.
  Future<CurrentUserModel> getCurrentUser() async {
    final response = await _dioClient.dio.get<Map<String, dynamic>>('/auth/me');
    final data = response.data?['data'] as Map<String, dynamic>;

    return CurrentUserModel.fromJson(data);
  }

  // Sends the completed registration payload to the backend.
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
