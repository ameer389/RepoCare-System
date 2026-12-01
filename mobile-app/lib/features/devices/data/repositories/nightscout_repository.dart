import '../datasources/nightscout_remote_datasource.dart';
import '../models/glucose_models.dart';
import '../models/nightscout_models.dart';

// Keeps Glucose Insights UI code behind a backend API consumer boundary.
class NightscoutRepository {
  const NightscoutRepository(this._remoteDatasource);

  final NightscoutRemoteDatasource _remoteDatasource;

  Future<NightscoutStatus> getStatus() => _remoteDatasource.getStatus();

  Future<NightscoutStatus> connect({
    required String siteUrl,
    required String accessKey,
  }) => _remoteDatasource.connect(siteUrl: siteUrl, accessKey: accessKey);

  Future<NightscoutSyncOutcome> sync() => _remoteDatasource.sync();

  Future<NightscoutStatus> disconnect() => _remoteDatasource.disconnect();

  Future<NightscoutGlucoseData> getGlucose({
    required DateTime from,
    required DateTime to,
    required GlucosePeriod period,
  }) => _remoteDatasource.getGlucose(from: from, to: to, period: period);

  Future<NightscoutCoverage> getCoverage() => _remoteDatasource.getCoverage();
}
