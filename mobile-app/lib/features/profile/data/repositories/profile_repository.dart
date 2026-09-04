import '../datasources/profile_remote_datasource.dart';
import '../models/profile_model.dart';
import '../models/update_profile_request_model.dart';
import '../models/update_profile_response_model.dart';

// Separates profile UI code from backend API details.
class ProfileRepository {
  const ProfileRepository(this._remoteDatasource);

  final ProfileRemoteDatasource _remoteDatasource;

  Future<ProfileModel> getProfile() {
    return _remoteDatasource.getProfile();
  }

  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) {
    return _remoteDatasource.updateProfile(request);
  }
}
