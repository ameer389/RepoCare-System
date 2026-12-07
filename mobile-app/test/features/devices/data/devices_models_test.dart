import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/domain/device_source.dart';
import 'package:mobile/features/devices/presentation/controllers/devices_controller.dart';

void main() {
  test('parses the documented GET /devices DTO', () {
    final response = GetDevicesResponse.fromJson({
      'devices': [
        {
          'deviceId': 'dev_001',
          'deviceName': 'RepoCare Band',
          'deviceType': 'REPOCARE_BAND',
          'connectionSource': 'FLUTTER_BLE',
          'gatewayId': null,
          'status': 'SYNCED',
          'batteryLevel': 82,
          'lastSyncAt': '2026-07-04T12:00:00Z',
          'createdAt': '2026-07-01T10:00:00Z',
          'updatedAt': '2026-07-04T12:00:00Z',
        },
      ],
    });

    final device = response.devices.single;
    expect(device.deviceId, 'dev_001');
    expect(device.deviceType, 'REPOCARE_BAND');
    expect(device.connectionSource, 'FLUTTER_BLE');
    expect(device.gatewayId, isNull);
    expect(device.status, 'SYNCED');
    expect(device.batteryLevel, 82);
    expect(device.lastSyncAt, '2026-07-04T12:00:00Z');
  });

  test('tolerates missing and malformed fields without inventing values', () {
    final response = GetDevicesResponse.fromJson({
      'devices': [
        {'deviceId': 'dev_002'},
        'not-a-device',
      ],
    });

    final device = response.devices.single;
    expect(device.deviceType, isEmpty);
    expect(device.status, isEmpty);
    expect(device.batteryLevel, isNull);
    expect(device.lastSyncAt, isNull);
    expect(GetDevicesResponse.fromJson(const {}).devices, isEmpty);
  });

  test('maps documented device types to sources only', () {
    expect(DeviceSource.repoCareBand.matchesDeviceType('REPOCARE_BAND'), true);
    // The legacy glucose card was removed; no active source claims glucose records.
    for (final source in DeviceSource.values) {
      expect(source.matchesDeviceType('GLUCOSE_API_SOURCE'), false);
    }
    expect(DeviceSource.repoCareBand.matchesDeviceType('OXIMETER'), false);
    for (final type in [
      'REPOCARE_BAND',
      'HEART_RATE_SENSOR',
      'OXIMETER',
      'GSR_STRESS_SENSOR',
      'GLUCOSE_API_SOURCE',
      'UNKNOWN_DEVICE',
    ]) {
      expect(DeviceSource.googleHealth.matchesDeviceType(type), false);
      // Glucose Insights is a provider connection, never a device record.
      expect(DeviceSource.glucoseInsights.matchesDeviceType(type), false);
    }
  });

  test('each source advertises only the data it is designed to provide', () {
    expect(DeviceSource.googleHealth.dataTypes, [
      DeviceDataType.steps,
      DeviceDataType.sleep,
      DeviceDataType.heartRate,
      DeviceDataType.heartRateVariability,
      DeviceDataType.spo2,
    ]);
    // RepoCare Band V1: no steps; stress is the experimental estimate.
    expect(DeviceSource.repoCareBand.dataTypes, [
      DeviceDataType.heartRate,
      DeviceDataType.spo2,
      DeviceDataType.wristTemperature,
      DeviceDataType.stress,
    ]);
    expect(DeviceSource.glucoseInsights.dataTypes, [DeviceDataType.glucose]);
  });

  test('maps statuses and treats missing sources as not connected', () {
    expect(
      DeviceSourceStatus.fromBackendStatus('CONNECTED'),
      DeviceSourceStatus.connected,
    );
    expect(
      DeviceSourceStatus.fromBackendStatus('SYNCED'),
      DeviceSourceStatus.synced,
    );
    expect(
      DeviceSourceStatus.fromBackendStatus('DISCONNECTED'),
      DeviceSourceStatus.disconnected,
    );
    expect(
      DeviceSourceStatus.fromBackendStatus('LOW_BATTERY'),
      DeviceSourceStatus.lowBattery,
    );
    expect(
      DeviceSourceStatus.fromBackendStatus('SOMETHING_NEW'),
      DeviceSourceStatus.unknown,
    );

    const state = DevicesState(devices: []);
    for (final source in DeviceSource.values) {
      expect(state.statusFor(source), DeviceSourceStatus.notConnected);
      expect(state.deviceFor(source), isNull);
    }
  });
}
