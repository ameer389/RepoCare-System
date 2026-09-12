import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';

void main() {
  group('HealthSummaryModel', () {
    test('parses normal response', () {
      final model = HealthSummaryModel.fromJson({
        'healthScore': 82,
        'overallStatus': 'LOOKING_GOOD',
        'latestSummary': 'Summary from backend.',
        'latestReportId': 'report-1',
        'latestReportDate': '2026-09-08T12:00:00Z',
        'latestBiomarkers': [
          {
            'code': 'LDL',
            'displayName': 'LDL',
            'value': 110,
            'valueComparator': '=',
            'unit': 'mg/dL',
            'flag': 'normal',
            'sourceReportId': 'report-1',
            'reportDate': '2026-09-08',
          },
        ],
        'activeAlerts': [
          {
            'alertId': 'alert-1',
            'title': 'Review needed',
            'message': 'Backend alert message.',
            'severity': 'medium',
            'sourceType': 'report',
            'sourceId': 'report-1',
          },
        ],
        'connectedDevices': [
          {
            'deviceId': 'device-1',
            'deviceName': 'Watch',
            'lastSyncAt': '2026-09-08T12:00:00Z',
            'status': 'connected',
          },
        ],
        'lastSensorSync': '2026-09-08T12:00:00Z',
        'lastUpdated': '2026-09-08T12:01:00Z',
      });

      expect(model.healthScore, 82);
      expect(model.overallStatus, 'LOOKING_GOOD');
      expect(model.latestSummary, 'Summary from backend.');
      expect(model.latestReportId, 'report-1');
      expect(model.latestBiomarkers.single.value, '110');
      expect(model.activeAlerts.single.alertId, 'alert-1');
      expect(model.connectedDevices.single.deviceName, 'Watch');
      expect(model.isIncomplete, isFalse);
    });

    test('parses incomplete/null score response', () {
      final model = HealthSummaryModel.fromJson({
        'healthScore': null,
        'overallStatus': 'INCOMPLETE',
        'latestSummary': '',
      });

      expect(model.healthScore, isNull);
      expect(model.isIncomplete, isTrue);
    });

    test('handles empty latestBiomarkers, activeAlerts, connectedDevices', () {
      final model = HealthSummaryModel.fromJson({
        'overallStatus': 'INCOMPLETE',
        'latestSummary': '',
        'latestBiomarkers': [],
        'activeAlerts': [],
        'connectedDevices': [],
      });

      expect(model.latestBiomarkers, isEmpty);
      expect(model.activeAlerts, isEmpty);
      expect(model.connectedDevices, isEmpty);
    });
  });

  group('SensorReadingModel', () {
    test('parses latestReadings', () {
      final response = GetLatestSensorReadingsResponse.fromJson({
        'latestReadings': [
          {
            'readingId': 'reading-1',
            'deviceId': 'device-1',
            'deviceName': 'Watch',
            'readingType': 'heartRate',
            'value': 74,
            'unit': 'bpm',
            'quality': 'good',
            'source': 'device',
            'recordedAt': '2026-09-08T12:00:00Z',
            'receivedAt': '2026-09-08T12:01:00Z',
            'syncBatchId': 'batch-1',
          },
        ],
      });

      expect(response.latestReadings, hasLength(1));
      expect(response.latestReadings.single.readingType, 'heartRate');
      expect(response.latestReadings.single.value, 74);
      expect(response.latestReadings.single.unit, 'bpm');
    });

    test('handles empty latestReadings list', () {
      final response = GetLatestSensorReadingsResponse.fromJson({
        'latestReadings': [],
      });

      expect(response.latestReadings, isEmpty);
    });
  });
}
