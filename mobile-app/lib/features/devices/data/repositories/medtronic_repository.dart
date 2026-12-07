import '../datasources/medtronic_remote_datasource.dart';
import '../models/medtronic_models.dart';

// Keeps Medtronic UI code behind a backend API consumer boundary. Every call
// names the account ([uid]) it is made for; see MedtronicRemoteDatasource.
class MedtronicRepository {
  const MedtronicRepository(this._remoteDatasource);

  final MedtronicRemoteDatasource _remoteDatasource;

  Future<MedtronicStatus> getStatus(String uid) =>
      _remoteDatasource.getStatus(uid);

  Future<MedtronicAuthorization> connect(String uid, String careLinkUsername) =>
      _remoteDatasource.connect(uid, careLinkUsername);

  Future<MedtronicStatus> disconnect(String uid) =>
      _remoteDatasource.disconnect(uid);

  Future<MedtronicSyncResult> sync(String uid) => _remoteDatasource.sync(uid);

  Future<LatestGlucose> getLatestGlucose(String uid) =>
      _remoteDatasource.getLatestGlucose(uid);

  Future<GlucoseHistory> getGlucoseHistory(String uid, GlucosePeriod period) =>
      _remoteDatasource.getGlucoseHistory(uid, period);
}
