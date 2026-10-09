import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/alerts/data/models/alert_response.dart';
import 'package:mobile/features/alerts/data/models/get_alerts_response.dart';
import 'package:mobile/features/alerts/data/models/update_alert_status_request.dart';

void main() {
  group('AlertResponse', () {
    test('parses every contracted field', () {
      final alert = AlertResponse.fromJson(_alertJson());

      expect(alert.alertId, 'alert-1');
      expect(alert.reasonCode, 'ABNORMAL_BIOMARKER');
      expect(alert.title, 'Report results need attention');
      expect(alert.message, 'Review your completed report.');
      expect(alert.severity, AlertSeverity.medium);
      expect(alert.sourceType, AlertSourceType.medicalReport);
      expect(alert.sourceId, 'report-1');
      expect(alert.status, AlertStatus.unread);
      expect(alert.createdAt, DateTime.parse('2026-09-30T12:00:00Z'));
      expect(alert.updatedAt, DateTime.parse('2026-09-30T12:00:00Z'));
      expect(alert.navigableReportId, 'report-1');
    });

    test('preserves nullable source and lifecycle timestamps', () {
      final alert = AlertResponse.fromJson(
        _alertJson(sourceId: null, readAt: null, dismissedAt: null),
      );

      expect(alert.sourceId, isNull);
      expect(alert.readAt, isNull);
      expect(alert.dismissedAt, isNull);
      expect(alert.navigableReportId, isNull);
    });

    test('unknown enum values are represented without throwing', () {
      final alert = AlertResponse.fromJson({
        ..._alertJson(),
        'severity': 'FUTURE_PRIORITY',
        'sourceType': 'FUTURE_SOURCE',
        'status': 'FUTURE_STATUS',
      });

      expect(alert.severity, AlertSeverity.unknown);
      expect(alert.sourceType, AlertSourceType.unknown);
      expect(alert.status, AlertStatus.unknown);
    });
  });

  test('GetAlertsResponse parses alerts in backend order', () {
    final response = GetAlertsResponse.fromJson({
      'alerts': [_alertJson(alertId: 'newest'), _alertJson(alertId: 'older')],
    });

    expect(response.alerts.map((alert) => alert.alertId), ['newest', 'older']);
  });

  test('status request can serialize only READ or DISMISSED', () {
    expect(
      const UpdateAlertStatusRequest(status: AlertStatusUpdate.read).toJson(),
      {'status': 'READ'},
    );
    expect(
      const UpdateAlertStatusRequest(
        status: AlertStatusUpdate.dismissed,
      ).toJson(),
      {'status': 'DISMISSED'},
    );
  });
}

Map<String, dynamic> _alertJson({
  String alertId = 'alert-1',
  Object? sourceId = 'report-1',
  Object? readAt,
  Object? dismissedAt,
}) {
  return {
    'alertId': alertId,
    'reasonCode': 'ABNORMAL_BIOMARKER',
    'title': 'Report results need attention',
    'message': 'Review your completed report.',
    'severity': 'MEDIUM',
    'sourceType': 'MEDICAL_REPORT',
    'sourceId': sourceId,
    'status': 'UNREAD',
    'createdAt': '2026-09-30T12:00:00Z',
    'readAt': readAt,
    'dismissedAt': dismissedAt,
    'updatedAt': '2026-09-30T12:00:00Z',
  };
}
