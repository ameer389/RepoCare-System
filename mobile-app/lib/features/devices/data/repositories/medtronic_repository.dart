import '../datasources/medtronic_remote_datasource.dart';
import '../models/medtronic_models.dart';

// Keeps Medtronic UI code behind a backend API consumer boundary.
class MedtronicRepository {
  const MedtronicRepository(this._remoteDatasource);

  final MedtronicRemoteDatasource _remoteDatasource;

  Future<MedtronicStatus> getStatus() => _remoteDatasource.getStatus();

  Future<MedtronicAuthorization> connect(String careLinkUsername) =>
      _remoteDatasource.connect(careLinkUsername);

  Future<MedtronicStatus> disconnect() => _remoteDatasource.disconnect();

  Future<MedtronicSyncResult> sync() => _remoteDatasource.sync();

  Future<LatestGlucose> getLatestGlucose() =>
      _remoteDatasource.getLatestGlucose();

  Future<GlucoseHistory> getGlucoseHistory(GlucosePeriod period) =>
      _remoteDatasource.getGlucoseHistory(period);
}
