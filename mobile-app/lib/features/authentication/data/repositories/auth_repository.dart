import '../datasources/auth_remote_datasource.dart';
import '../models/complete_registration_request_model.dart';
import '../models/complete_registration_response_model.dart';
import '../models/current_user_model.dart';

class AuthRepository {
  const AuthRepository(this._remoteDatasource);

  final AuthRemoteDatasource _remoteDatasource;

  Future<CurrentUserModel> getCurrentUser() {
    return _remoteDatasource.getCurrentUser();
  }

  Future<CompleteRegistrationResponseModel> completeRegistration(
    CompleteRegistrationRequestModel request,
  ) {
    return _remoteDatasource.completeRegistration(request);
  }
}
