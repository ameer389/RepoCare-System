import 'dart:typed_data';

import 'repocare_band_protocol.dart';

// Byte-for-byte mirror of the firmware encoders in BandPacket.h.
//
// Used only by the emulator demo transport and by tests, so that demo values
// travel through the same decoder as real BLE notifications. Production code
// never encodes measurements.
abstract final class RepoCareBandPacketEncoder {
  static List<int> measurement({
    double? heartRateBpm,
    HrConfidence hrConfidence = HrConfidence.none,
    double? rhythmBpm,
    double? spo2Percent,
    double? skinTempC,
    double? prvRmssdMs,
    bool prvFinal = false,
    bool prvHeld = false,
    int prvCoveragePct = 0,
    int sessionSec = 0,
    bool sessionActive = false,
    bool motion = false,
    bool motionRestarted = false,
    PpgState ppgState = PpgState.noContact,
    PpgReason ppgReason = PpgReason.noContact,
    Spo2Reason spo2Reason = Spo2Reason.needsValidHr,
    int signalQuality = 0,
    bool ppgPresent = true,
    bool tempPresent = true,
    bool imuPresent = true,
    int sequence = 0,
    int version = RepoCareBandProtocol.measurementVersion,
  }) {
    final out = ByteData(RepoCareBandProtocol.measurementSize);
    var flags = 0;
    if (heartRateBpm != null) flags |= 0x01;
    if (spo2Percent != null) flags |= 0x02;
    if (skinTempC != null) flags |= 0x04;
    if (prvRmssdMs != null) flags |= 0x10;
    if (ppgPresent) flags |= 0x20;
    if (tempPresent) flags |= 0x40;
    if (imuPresent) flags |= 0x80;

    var status = ppgState.index & 0x07;
    if (motion) status |= 0x08;
    if (sessionActive) status |= 0x10;
    if (motionRestarted) status |= 0x20;
    if (prvRmssdMs != null && prvFinal) status |= 0x40;
    if (prvRmssdMs != null && prvHeld) status |= 0x80;

    out.setUint8(0, version);
    out.setUint8(1, flags);
    out.setUint8(2, status);
    out.setUint8(3, signalQuality.clamp(0, 255));
    if (heartRateBpm != null) {
      out.setUint16(4, _u16(heartRateBpm * 10), Endian.little);
    }
    if (spo2Percent != null) {
      out.setUint16(6, _u16(spo2Percent * 10), Endian.little);
    }
    if (skinTempC != null) {
      out.setInt16(
        8,
        (skinTempC * 100).round().clamp(-32768, 32767),
        Endian.little,
      );
    }
    out.setUint8(10, hrConfidence.index);
    out.setUint16(11, _u16((rhythmBpm ?? 0) * 10), Endian.little);
    out.setUint8(13, prvCoveragePct.clamp(0, 255));
    if (prvRmssdMs != null) {
      out.setUint16(14, _u16(prvRmssdMs * 10), Endian.little);
    }
    out.setUint8(16, sessionSec > 255 ? 255 : sessionSec);
    out.setUint8(
      17,
      (ppgReason.index & 0x0F) | ((spo2Reason.index & 0x0F) << 4),
    );
    out.setUint16(18, sequence & 0xFFFF, Endian.little);
    return out.buffer.asUint8List();
  }

  static List<int> diagnostics({
    TempState tempState = TempState.stabilizing,
    int uptimeSec = 0,
    int bootId = 0,
    double? spo2Ratio,
    int prvRejectedPct = 0,
    int spo2CleanBeats = 0,
    int irDc = 0,
    double perfusionPct = 0,
    double motionRmsG = 0,
    int spo2CurveVersion = 1,
    double spo2Correlation = 0,
    int version = RepoCareBandProtocol.diagnosticsVersion,
  }) {
    final out = ByteData(RepoCareBandProtocol.diagnosticsSize);
    out.setUint8(0, version);
    out.setUint8(1, tempState.index);
    out.setUint32(2, uptimeSec, Endian.little);
    out.setUint16(6, bootId & 0xFFFF, Endian.little);
    out.setUint16(8, _u16((spo2Ratio ?? 0) * 10000), Endian.little);
    out.setUint8(10, prvRejectedPct.clamp(0, 255));
    out.setUint8(11, spo2CleanBeats.clamp(0, 255));
    final dc = irDc.clamp(0, 0xFFFFFF);
    out.setUint8(12, dc & 0xFF);
    out.setUint8(13, (dc >> 8) & 0xFF);
    out.setUint8(14, (dc >> 16) & 0xFF);
    out.setUint16(15, _u16(perfusionPct * 1000), Endian.little);
    out.setUint8(17, (motionRmsG * 500).round().clamp(0, 255));
    out.setUint8(18, spo2CurveVersion);
    out.setUint8(19, (spo2Correlation * 100).round().clamp(0, 255));
    return out.buffer.asUint8List();
  }

  static List<int> deviceStatus({
    bool sleeping = false,
    bool batteryAvailable = true,
    int batteryPercent = 0,
    int batteryMv = 0,
    bool charging = false,
    bool lastCommandRejected = false,
    int commandCount = 0,
    int version = RepoCareBandProtocol.deviceStatusVersion,
  }) {
    final out = ByteData(RepoCareBandProtocol.deviceStatusSize);
    out.setUint8(0, version);
    out.setUint8(1, sleeping ? 1 : 0);
    var flags = 0;
    if (batteryAvailable) flags |= 0x01;
    if (charging) flags |= 0x02;
    if (lastCommandRejected) flags |= 0x04;
    out.setUint8(2, flags);
    if (batteryAvailable) {
      out.setUint8(3, batteryPercent > 100 ? 100 : batteryPercent);
      out.setUint16(4, batteryMv & 0xFFFF, Endian.little);
    }
    out.setUint8(6, commandCount & 0xFF);
    return out.buffer.asUint8List();
  }

  static List<int> ibis(int batchSequence, List<BandIbi> ibis) {
    final n = ibis.length > RepoCareBandProtocol.maxIbisPerPacket
        ? RepoCareBandProtocol.maxIbisPerPacket
        : ibis.length;
    final out = ByteData(2 + 2 * n);
    out.setUint8(0, batchSequence & 0xFF);
    out.setUint8(1, n);
    for (var i = 0; i < n; i++) {
      var v = _u16(ibis[i].ibiMs * 10);
      if (v > 0x7FFF) v = 0x7FFF;
      if (ibis[i].contiguous) v |= 0x8000;
      out.setUint16(2 + 2 * i, v, Endian.little);
    }
    return out.buffer.asUint8List();
  }

  static int _u16(double value) => value.round().clamp(0, 0xFFFF);
}
