import 'dart:typed_data';

// RepoCare Band V1 BLE protocol: identifiers and pure payload decoders.
//
// Source of truth: the RepoCare Band firmware repository (PROTOCOL.md,
// firmware/RepoCareBand/src/ble/BandPacket.h, dashboard/js/packet.js). The
// integration contract for this repository is
// hardware/protocols/REPOCARE_BAND_BLE_PROTOCOL.md. Nothing here depends on a
// BLE library, so every decoder is unit-testable with plain bytes.
//
// All multi-byte values are little-endian. A field whose flag bit is 0 is sent
// as 0 by the band and is decoded as null, never as a number.
abstract final class RepoCareBandUuids {
  static const deviceName = 'RepoCare Band';
  static const service = 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c001';
  static const measurement = 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c002';
  static const diagnostics = 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c003';
  static const ibi = 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c004';
  static const control = 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c005';
  static const deviceStatus = 'de0cb4d0-0e8f-4bc7-91ad-7ff07c46c006';
  // Standard Battery Service / Battery Level (16-bit SIG UUIDs).
  static const batteryService = '180f';
  static const batteryLevel = '2a19';
}

abstract final class RepoCareBandProtocol {
  static const measurementVersion = 2;
  static const measurementSize = 20;
  static const diagnosticsVersion = 1;
  static const diagnosticsSize = 20;
  static const deviceStatusVersion = 1;
  static const deviceStatusSize = 8;
  static const maxIbisPerPacket = 9;
}

// Control characteristic (c005) commands, written as one byte.
enum BandPowerCommand {
  sleep(0x01),
  wake(0x02);

  const BandPowerCommand(this.code);

  final int code;

  List<int> encode() => [code];
}

enum BandProtocolErrorKind { tooShort, unsupportedVersion, truncated }

class BandProtocolException implements Exception {
  const BandProtocolException(
    this.kind,
    this.payload, {
    this.version,
    this.expectedVersion,
    this.length,
  });

  final BandProtocolErrorKind kind;
  // Which payload failed: measurement, diagnostics, deviceStatus, ibi, battery.
  final String payload;
  final int? version;
  final int? expectedVersion;
  final int? length;

  @override
  String toString() => switch (kind) {
    BandProtocolErrorKind.tooShort =>
      'BandProtocolException: $payload too short ($length bytes)',
    BandProtocolErrorKind.unsupportedVersion =>
      'BandProtocolException: unsupported $payload version $version '
          '(expected $expectedVersion)',
    BandProtocolErrorKind.truncated =>
      'BandProtocolException: $payload truncated ($length bytes)',
  };
}

enum PpgState { sensorMissing, noContact, settling, measuring, valid }

enum PpgReason {
  ok,
  sensorMissing,
  noContact,
  settling,
  sampleLoss,
  motion,
  saturated,
  lowPerfusion,
  insufficientBeats,
  poorCoverage,
  rhythmMismatch,
  unknown,
}

enum Spo2Reason {
  ok,
  needsValidHr,
  insufficientBeats,
  lowCorrelation,
  unstableRatio,
  outOfCurveRange,
  unknown,
}

enum HrConfidence { none, low, medium, high }

enum TempState { sensorMissing, outOfRange, stabilizing, valid, deviceHeat }

T _at<T>(List<T> values, int index, T fallback) =>
    index >= 0 && index < values.length ? values[index] : fallback;

ByteData _view(List<int> bytes) =>
    ByteData.sublistView(Uint8List.fromList(bytes));

void _checkHeader(
  List<int> bytes,
  int size,
  int expectedVersion,
  String payload,
) {
  if (bytes.length < size) {
    throw BandProtocolException(
      BandProtocolErrorKind.tooShort,
      payload,
      length: bytes.length,
    );
  }
  if (bytes[0] != expectedVersion) {
    throw BandProtocolException(
      BandProtocolErrorKind.unsupportedVersion,
      payload,
      version: bytes[0],
      expectedVersion: expectedVersion,
    );
  }
}

// Measurement characteristic (c002), version 2, 20 bytes, 1 Hz.
class BandMeasurement {
  const BandMeasurement({
    required this.version,
    required this.heartRateBpm,
    required this.hrConfidence,
    required this.rhythmBpm,
    required this.spo2Percent,
    required this.prvRmssdMs,
    required this.prvFinal,
    required this.prvHeld,
    required this.prvCoveragePct,
    required this.sessionSec,
    required this.sessionActive,
    required this.motionRestarted,
    required this.ppgState,
    required this.ppgReason,
    required this.spo2Reason,
    required this.signalQuality,
    required this.skinTempC,
    required this.motion,
    required this.ppgPresent,
    required this.tempPresent,
    required this.imuPresent,
    required this.sequence,
  });

  static const _flagHr = 0x01;
  static const _flagSpo2 = 0x02;
  static const _flagTemp = 0x04;
  static const _flagPrv = 0x10;
  static const _flagPpgPresent = 0x20;
  static const _flagTempPresent = 0x40;
  static const _flagImuPresent = 0x80;
  static const _statusMotion = 0x08;
  static const _statusSessionActive = 0x10;
  static const _statusMotionRestarted = 0x20;
  static const _statusPrvFinal = 0x40;
  static const _statusPrvHeld = 0x80;

  factory BandMeasurement.decode(List<int> bytes) {
    _checkHeader(
      bytes,
      RepoCareBandProtocol.measurementSize,
      RepoCareBandProtocol.measurementVersion,
      'measurement',
    );
    final v = _view(bytes);
    final flags = v.getUint8(1);
    final status = v.getUint8(2);
    final reasons = v.getUint8(17);
    bool has(int bit) => flags & bit != 0;
    final prvValid = has(_flagPrv);
    final rhythm = v.getUint16(11, Endian.little);

    return BandMeasurement(
      version: v.getUint8(0),
      heartRateBpm: has(_flagHr) ? v.getUint16(4, Endian.little) / 10 : null,
      hrConfidence: _at(HrConfidence.values, v.getUint8(10), HrConfidence.none),
      rhythmBpm: rhythm == 0 ? null : rhythm / 10,
      spo2Percent: has(_flagSpo2) ? v.getUint16(6, Endian.little) / 10 : null,
      prvRmssdMs: prvValid ? v.getUint16(14, Endian.little) / 10 : null,
      prvFinal: prvValid && status & _statusPrvFinal != 0,
      prvHeld: prvValid && status & _statusPrvHeld != 0,
      prvCoveragePct: v.getUint8(13),
      sessionSec: v.getUint8(16),
      sessionActive: status & _statusSessionActive != 0,
      motionRestarted: status & _statusMotionRestarted != 0,
      ppgState: _at(PpgState.values, status & 0x07, PpgState.sensorMissing),
      ppgReason: _at(PpgReason.values, reasons & 0x0F, PpgReason.unknown),
      spo2Reason: _at(Spo2Reason.values, reasons >> 4, Spo2Reason.unknown),
      signalQuality: v.getUint8(3),
      skinTempC: has(_flagTemp) ? v.getInt16(8, Endian.little) / 100 : null,
      motion: status & _statusMotion != 0,
      ppgPresent: has(_flagPpgPresent),
      tempPresent: has(_flagTempPresent),
      imuPresent: has(_flagImuPresent),
      sequence: v.getUint16(18, Endian.little),
    );
  }

  final int version;
  final double? heartRateBpm;
  final HrConfidence hrConfidence;
  // Autocorrelation rhythm: diagnostic only, never a user metric.
  final double? rhythmBpm;
  final double? spo2Percent;
  final double? prvRmssdMs;
  final bool prvFinal;
  final bool prvHeld;
  final int prvCoveragePct;
  final int sessionSec;
  final bool sessionActive;
  final bool motionRestarted;
  final PpgState ppgState;
  final PpgReason ppgReason;
  final Spo2Reason spo2Reason;
  final int signalQuality;
  final double? skinTempC;
  final bool motion;
  final bool ppgPresent;
  final bool tempPresent;
  final bool imuPresent;
  final int sequence;

  // The single all-invalid packet the band publishes on entering standby.
  bool get hasAnyValue =>
      heartRateBpm != null ||
      spo2Percent != null ||
      skinTempC != null ||
      prvRmssdMs != null;
}

// Diagnostics characteristic (c003), version 1, 20 bytes, 1 Hz.
class BandDiagnostics {
  const BandDiagnostics({
    required this.version,
    required this.tempState,
    required this.uptimeSec,
    required this.bootId,
    required this.spo2Ratio,
    required this.prvRejectedPct,
    required this.spo2CleanBeats,
    required this.irDc,
    required this.perfusionPct,
    required this.motionRmsG,
    required this.spo2CurveVersion,
    required this.spo2Correlation,
  });

  factory BandDiagnostics.decode(List<int> bytes) {
    _checkHeader(
      bytes,
      RepoCareBandProtocol.diagnosticsSize,
      RepoCareBandProtocol.diagnosticsVersion,
      'diagnostics',
    );
    final v = _view(bytes);
    final ratio = v.getUint16(8, Endian.little);
    return BandDiagnostics(
      version: v.getUint8(0),
      tempState: _at(TempState.values, v.getUint8(1), TempState.sensorMissing),
      uptimeSec: v.getUint32(2, Endian.little),
      bootId: v.getUint16(6, Endian.little),
      spo2Ratio: ratio == 0 ? null : ratio / 10000,
      prvRejectedPct: v.getUint8(10),
      spo2CleanBeats: v.getUint8(11),
      irDc: v.getUint8(12) | (v.getUint8(13) << 8) | (v.getUint8(14) << 16),
      perfusionPct: v.getUint16(15, Endian.little) / 1000,
      motionRmsG: v.getUint8(17) / 500,
      spo2CurveVersion: v.getUint8(18),
      spo2Correlation: v.getUint8(19) / 100,
    );
  }

  final int version;
  final TempState tempState;
  final int uptimeSec;
  // Random per boot (u16 in V1).
  final int bootId;
  final double? spo2Ratio;
  final int prvRejectedPct;
  final int spo2CleanBeats;
  final int irDc;
  final double perfusionPct;
  final double motionRmsG;
  final int spo2CurveVersion;
  final double spo2Correlation;
}

class BandIbi {
  const BandIbi({required this.ibiMs, required this.contiguous});

  final double ibiMs;
  final bool contiguous;
}

// Accepted IBI stream (c004): [u8 batch seq][u8 n][n x u16].
class BandIbiBatch {
  const BandIbiBatch({required this.batchSequence, required this.ibis});

  factory BandIbiBatch.decode(List<int> bytes) {
    if (bytes.length < 2) {
      throw BandProtocolException(
        BandProtocolErrorKind.tooShort,
        'ibi',
        length: bytes.length,
      );
    }
    final n = bytes[1];
    if (bytes.length < 2 + 2 * n) {
      throw BandProtocolException(
        BandProtocolErrorKind.truncated,
        'ibi',
        length: bytes.length,
      );
    }
    final v = _view(bytes);
    return BandIbiBatch(
      batchSequence: bytes[0],
      ibis: [
        for (var i = 0; i < n; i++)
          BandIbi(
            ibiMs: (v.getUint16(2 + 2 * i, Endian.little) & 0x7FFF) / 10,
            contiguous: v.getUint16(2 + 2 * i, Endian.little) & 0x8000 != 0,
          ),
      ],
    );
  }

  final int batchSequence;
  final List<BandIbi> ibis;
}

// Device status characteristic (c006), version 1, 8 bytes. The battery
// percentage is an estimate from LiPo terminal voltage, not a fuel gauge.
class BandDeviceStatus {
  const BandDeviceStatus({
    required this.version,
    required this.sleeping,
    required this.batteryAvailable,
    required this.batteryPercent,
    required this.batteryVolts,
    required this.charging,
    required this.lastCommandRejected,
    required this.commandCount,
  });

  factory BandDeviceStatus.decode(List<int> bytes) {
    _checkHeader(
      bytes,
      RepoCareBandProtocol.deviceStatusSize,
      RepoCareBandProtocol.deviceStatusVersion,
      'deviceStatus',
    );
    final v = _view(bytes);
    final flags = v.getUint8(2);
    final available = flags & 0x01 != 0;
    final percent = v.getUint8(3);
    return BandDeviceStatus(
      version: v.getUint8(0),
      sleeping: v.getUint8(1) == 1,
      batteryAvailable: available,
      batteryPercent: available ? (percent > 100 ? 100 : percent) : null,
      batteryVolts: available ? v.getUint16(4, Endian.little) / 1000 : null,
      charging: flags & 0x02 != 0,
      lastCommandRejected: flags & 0x04 != 0,
      commandCount: v.getUint8(6),
    );
  }

  final int version;
  final bool sleeping;
  final bool batteryAvailable;
  final int? batteryPercent;
  final double? batteryVolts;
  final bool charging;
  final bool lastCommandRejected;
  final int commandCount;
}

// Standard Battery Level (0x2A19): one byte, 0-100 %.
int decodeBatteryLevel(List<int> bytes) {
  if (bytes.isEmpty) {
    throw const BandProtocolException(
      BandProtocolErrorKind.tooShort,
      'battery',
      length: 0,
    );
  }
  return bytes[0] > 100 ? 100 : bytes[0];
}
