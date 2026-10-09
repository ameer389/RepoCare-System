import '../datasources/alerts_remote_datasource.dart';
import '../models/alert_response.dart';
import '../models/get_alerts_response.dart';
import '../models/update_alert_status_request.dart';

class AlertsRepository {
  const AlertsRepository(this._remoteDatasource);

  final AlertsRemoteDatasource _remoteDatasource;

  Future<GetAlertsResponse> getAlerts() {
    return _remoteDatasource.getAlerts();
  }

  Future<AlertResponse> updateAlertStatus(
    String alertId,
    UpdateAlertStatusRequest request,
  ) {
    return _remoteDatasource.updateAlertStatus(alertId, request);
  }
}
