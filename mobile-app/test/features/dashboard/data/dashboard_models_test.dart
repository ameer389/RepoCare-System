import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';

void main() {
  group('HealthSummaryModel', () {
    test(
      'parses score basis and grouped attention evidence in backend order',
      () {
        final model = HealthSummaryModel.fromJson({
          'healthScore': 100,
          'overallStatus': 'ATTENTION',
          'latestSummary': 'Backend summary.',
          'scoreBasis': [
            {
              'component': 'BMI',
              'status': 'USED',
              'points': 100,
              'sourceType': 'PROFILE',
            },
            {
              'component': 'LIPIDS',
              'status': 'USED',
              'points': 100,
              'sourceType': 'MEDICAL_REPORT',
              'sourceReportId': 'lipid-1',
              'reportDate': '2026-05-15',
            },
            {
              'component': 'GLUCOSE',
              'status': 'USED',
              'points': 100,
              'sourceType': 'MEDICAL_REPORT',
              'sourceReportId': 'glucose-1',
            },
          ],
          'attentionItems': [
            {'type': 'PROFILE_BMI', 'panel': null, 'count': 1},
            {
              'type': 'MEDICAL_REPORT',
              'panel': 'CBC',
              'count': 3,
              'sourceReportId': 'cbc-1',
              'reportDate': '2026-06-20',
            },
          ],
        });
        expect(model.healthScore, 100);
        expect(model.hasIncompleteStatus, isFalse);
        expect(model.hasAttentionEvidence, isTrue);
        expect(model.scoreBasis.map((e) => e.component), [
          'BMI',
          'LIPIDS',
          'GLUCOSE',
        ]);
        expect(model.scoreBasis[1].points, 100);
        expect(model.scoreBasis[1].sourceReportId, 'lipid-1');
        expect(model.attentionItems.map((e) => e.type), [
          'PROFILE_BMI',
          'MEDICAL_REPORT',
        ]);
        expect(model.attentionItems[1].count, 3);
      },
    );

    test('keeps score availability independent from overall status', () {
      for (final (score, status) in <(int?, String)>[
        (100, 'ATTENTION'),
        (100, 'INCOMPLETE'),
        (null, 'GOOD'),
        (null, 'ATTENTION'),
        (null, 'INCOMPLETE'),
        (0, 'GOOD'),
        (87, 'GOOD'),
      ]) {
        final model = HealthSummaryModel.fromJson({
          'healthScore': score,
          'overallStatus': status,
        });
        expect(model.healthScore, score);
        expect(model.overallStatus, status);
        expect(model.hasHealthScore, score != null);
        expect(model.hasIncompleteStatus, status == 'INCOMPLETE');
      }
    });

    test('nullable and unknown optional values remain neutral', () {
      final model = HealthSummaryModel.fromJson({
        'overallStatus': 'NEW_STATUS',
        'scoreBasis': [
          {
            'component': 'NEW_FACTOR',
            'status': 'UNAVAILABLE',
            'points': null,
            'reason': 'NEW_REASON',
            'sourceReportId': null,
          },
        ],
        'attentionItems': [
          {'type': 'NEW_TYPE', 'count': null, 'panel': null},
        ],
      });
      expect(model.healthScore, isNull);
      expect(model.scoreBasis.single.points, isNull);
      expect(model.scoreBasis.single.reason, 'NEW_REASON');
      expect(model.attentionItems.single.count, isNull);
      expect(model.hasIncompleteStatus, isFalse);
    });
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
      expect(model.hasHealthScore, isTrue);
      expect(model.hasIncompleteStatus, isFalse);
    });

    test('parses incomplete/null score response', () {
      final model = HealthSummaryModel.fromJson({
        'healthScore': null,
        'overallStatus': 'INCOMPLETE',
        'latestSummary': '',
      });

      expect(model.healthScore, isNull);
      expect(model.hasHealthScore, isFalse);
      expect(model.hasIncompleteStatus, isTrue);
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
