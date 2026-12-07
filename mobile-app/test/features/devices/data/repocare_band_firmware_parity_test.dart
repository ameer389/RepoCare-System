import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_protocol.dart';

// The band firmware lives in this repository (hardware/repocare-band). These
// checks read its headers so the app's identifiers and payload framing cannot
// drift from what the firmware actually sends. When mobile-app is built on its
// own (without the hardware/ folder) the checks are skipped.

const _firmwareSrc = '../hardware/repocare-band/firmware/RepoCareBand/src';

String? _read(String relative) {
  final file = File('$_firmwareSrc/$relative');
  return file.existsSync() ? file.readAsStringSync() : null;
}

String _string(String source, String name) {
  final match = RegExp(
    'constexpr const char\\* $name\\s*=\\s*"([^"]+)"',
  ).firstMatch(source);
  expect(match, isNotNull, reason: '$name not found in firmware');
  return match!.group(1)!;
}

int _int(String source, String name) {
  final match = RegExp(
    'constexpr (?:uint8_t|size_t)\\s+$name\\s*=\\s*(\\d+)',
  ).firstMatch(source);
  expect(match, isNotNull, reason: '$name not found in firmware');
  return int.parse(match!.group(1)!);
}

int _enumValue(String source, String enumName, String member) {
  final body = RegExp(
    'enum class $enumName[^{]*\\{([^}]*)\\}',
  ).firstMatch(source);
  expect(body, isNotNull, reason: 'enum $enumName not found in firmware');
  final value = RegExp('\\b$member\\s*=\\s*(\\d+)').firstMatch(body!.group(1)!);
  expect(value, isNotNull, reason: '$enumName::$member not found');
  return int.parse(value!.group(1)!);
}

void main() {
  final config = _read('BandConfig.h');
  final packet = _read('ble/BandPacket.h');
  final power = _read('power/PowerManager.h');
  final skip = config == null || packet == null || power == null
      ? 'hardware/repocare-band is not available next to mobile-app'
      : null;

  test('BLE identifiers match the firmware', () {
    expect(_string(config!, 'kDeviceName'), RepoCareBandUuids.deviceName);
    expect(_string(config, 'kServiceUuid'), RepoCareBandUuids.service);
    expect(_string(config, 'kMeasurementUuid'), RepoCareBandUuids.measurement);
    expect(_string(config, 'kDiagnosticsUuid'), RepoCareBandUuids.diagnostics);
    expect(_string(config, 'kIbiUuid'), RepoCareBandUuids.ibi);
    expect(_string(config, 'kControlUuid'), RepoCareBandUuids.control);
    expect(
      _string(config, 'kDeviceStatusUuid'),
      RepoCareBandUuids.deviceStatus,
    );
    expect(
      _string(config, 'kBatteryServiceUuid').toLowerCase(),
      RepoCareBandUuids.batteryService,
    );
    expect(
      _string(config, 'kBatteryLevelUuid').toLowerCase(),
      RepoCareBandUuids.batteryLevel,
    );
  }, skip: skip);

  test('payload versions and sizes match the firmware', () {
    expect(
      _int(packet!, 'kMeasurementVersion'),
      RepoCareBandProtocol.measurementVersion,
    );
    expect(
      _int(packet, 'kMeasurementSize'),
      RepoCareBandProtocol.measurementSize,
    );
    expect(
      _int(packet, 'kDiagnosticsVersion'),
      RepoCareBandProtocol.diagnosticsVersion,
    );
    expect(
      _int(packet, 'kDiagnosticsSize'),
      RepoCareBandProtocol.diagnosticsSize,
    );
    expect(
      _int(packet, 'kDeviceStatusVersion'),
      RepoCareBandProtocol.deviceStatusVersion,
    );
    expect(
      _int(packet, 'kDeviceStatusSize'),
      RepoCareBandProtocol.deviceStatusSize,
    );
    expect(
      _int(packet, 'kMaxIbisPerPacket'),
      RepoCareBandProtocol.maxIbisPerPacket,
    );
  }, skip: skip);

  test('Sleep / Wake command bytes match the firmware', () {
    expect(
      _enumValue(power!, 'PowerCommand', 'Sleep'),
      BandPowerCommand.sleep.code,
    );
    expect(
      _enumValue(power, 'PowerCommand', 'Wake'),
      BandPowerCommand.wake.code,
    );
  }, skip: skip);
}
