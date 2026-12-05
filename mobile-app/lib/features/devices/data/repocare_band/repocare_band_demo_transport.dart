import 'dart:async';
import 'dart:math' as math;

import 'repocare_band_packet_encoder.dart';
import 'repocare_band_protocol.dart';
import 'repocare_band_transport.dart';

// EMULATOR / DEVELOPMENT ONLY. Simulates a RepoCare Band so the feature can be
// exercised without hardware (the Android emulator has no BLE radio).
//
// Selected only with --dart-define=REPOCARE_BAND_DEMO=true (see
// repoCareBandTransportProvider). It emits packets produced by
// RepoCareBandPacketEncoder, a mirror of the firmware encoders, so demo values
// pass through the same decoder and state machine as real notifications. The
// UI labels the connection as a demo, and demo values are never uploaded.
//
// Session seconds run [sessionSpeed] times faster than real time so the
// 120 s stress calibration can be seen in about half a minute.
class RepoCareBandDemoTransport implements BandTransport {
  RepoCareBandDemoTransport({
    this.packetInterval = const Duration(seconds: 1),
    this.sessionSpeed = 4,
    this.connectDelay = const Duration(milliseconds: 600),
  });

  final Duration packetInterval;
  final int sessionSpeed;
  final Duration connectDelay;

  static const demoRemoteId = 'DEMO-REPOCARE-BAND';

  RepoCareBandDemoSession? _session;

  // The current simulated session, for the demo-only "simulate signal loss".
  RepoCareBandDemoSession? get session => _session;

  @override
  bool get isDemo => true;

  @override
  Future<String> scan({Duration timeout = const Duration(seconds: 12)}) async {
    await Future<void>.delayed(connectDelay);
    return demoRemoteId;
  }

  @override
  Future<void> stopScan() async {}

  @override
  Future<BandSession> connect(
    String remoteId, {
    Duration timeout = const Duration(seconds: 20),
  }) async {
    await Future<void>.delayed(connectDelay);
    final session = RepoCareBandDemoSession._(this);
    _session = session;
    session._start();
    return session;
  }
}

class RepoCareBandDemoSession implements BandSession {
  RepoCareBandDemoSession._(this._transport);

  final RepoCareBandDemoTransport _transport;
  final _random = math.Random(7);
  final _controllers = {
    for (final channel in BandChannel.values)
      channel: StreamController<List<int>>.broadcast(),
  };
  final _links = StreamController<BandLinkEvent>.broadcast();
  Timer? _timer;
  bool _closed = false;

  // Simulated band state.
  final int _bootId = 0x2C4F;
  bool _sleeping = false;
  int _commandCount = 0;
  int _sequence = 0;
  int _uptime = 0;
  int _awakeTicks = 0;
  int _sessionSec = 0;
  double _batteryMv = 4040;
  List<int> _lastMeasurement = RepoCareBandPacketEncoder.measurement();

  @override
  String get remoteId => RepoCareBandDemoTransport.demoRemoteId;

  @override
  bool get hasControl => true;

  @override
  bool has(BandChannel channel) => true;

  @override
  Stream<List<int>> notifications(BandChannel channel) =>
      _controllers[channel]!.stream;

  @override
  Stream<BandLinkEvent> get linkEvents => _links.stream;

  void _start() {
    _timer = Timer.periodic(_transport.packetInterval, (_) => _tick());
  }

  int get _batteryPct {
    // The firmware's kLipoCurve (power/BatteryCurve.h), linear in between.
    const points = [
      (4200, 100),
      (4150, 95),
      (4100, 90),
      (4050, 85),
      (4000, 79),
      (3950, 72),
      (3900, 64),
      (3850, 55),
      (3800, 45),
      (3750, 33),
      (3700, 22),
      (3650, 14),
      (3600, 8),
      (3500, 4),
      (3400, 1),
      (3300, 0),
    ];
    final mv = _batteryMv.round();
    if (mv >= points.first.$1) return 100;
    for (var i = 1; i < points.length; i++) {
      final (hiV, hiP) = points[i - 1];
      final (loV, loP) = points[i];
      if (mv >= loV) {
        return (loP + (mv - loV) * (hiP - loP) / (hiV - loV)).round();
      }
    }
    return 0;
  }

  List<int> _status() => RepoCareBandPacketEncoder.deviceStatus(
    sleeping: _sleeping,
    batteryPercent: _batteryPct,
    batteryMv: _batteryMv.round(),
    commandCount: _commandCount,
  );

  void _tick() {
    if (_closed) return;
    _uptime += 1;
    _batteryMv -= 0.4;
    if (_uptime % 20 == 0) {
      _controllers[BandChannel.deviceStatus]!.add(_status());
      _controllers[BandChannel.batteryLevel]!.add([_batteryPct]);
    }
    if (_sleeping) return; // standby: no 1 Hz notifications
    _awakeTicks += 1;
    _sequence = (_sequence + 1) & 0xFFFF;

    // NO_CONTACT (2 s) -> SETTLING (4 s) -> MEASURING (3 s) -> VALID.
    final t = _awakeTicks;
    final state = t <= 2
        ? PpgState.noContact
        : t <= 6
        ? PpgState.settling
        : t <= 9
        ? PpgState.measuring
        : PpgState.valid;
    final active = state != PpgState.noContact;
    if (state == PpgState.valid) _sessionSec += _transport.sessionSpeed;
    final hr = 72 + 4 * math.sin(t / 9) + _random.nextDouble();
    final valid = state == PpgState.valid;
    final rmssdAvailable = valid && _sessionSec >= 60;
    final tempValid = t > 20;

    _lastMeasurement = RepoCareBandPacketEncoder.measurement(
      heartRateBpm: valid ? hr : null,
      hrConfidence: valid ? HrConfidence.high : HrConfidence.none,
      rhythmBpm: valid ? hr + 0.3 : null,
      spo2Percent: valid && t > 12 ? 97.6 + _random.nextDouble() : null,
      skinTempC: 31.4 + math.min(t, 40) * 0.02,
      prvRmssdMs: rmssdAvailable
          ? (_sessionSec < 180 ? 44.0 : 37.5) + _random.nextDouble()
          : null,
      prvFinal: rmssdAvailable && _sessionSec >= 120,
      prvCoveragePct: valid ? 98 : 0,
      sessionSec: _sessionSec,
      sessionActive: active,
      ppgState: state,
      ppgReason: switch (state) {
        PpgState.noContact => PpgReason.noContact,
        PpgState.settling => PpgReason.settling,
        PpgState.measuring => PpgReason.insufficientBeats,
        _ => PpgReason.ok,
      },
      spo2Reason: valid && t > 12 ? Spo2Reason.ok : Spo2Reason.needsValidHr,
      signalQuality: valid ? 92 : (state == PpgState.measuring ? 55 : 0),
      sequence: _sequence,
    );
    _controllers[BandChannel.measurement]!.add(_lastMeasurement);
    _controllers[BandChannel.diagnostics]!.add(
      RepoCareBandPacketEncoder.diagnostics(
        tempState: tempValid ? TempState.valid : TempState.stabilizing,
        uptimeSec: _uptime,
        bootId: _bootId,
        spo2Ratio: valid ? 0.48 : null,
        prvRejectedPct: valid ? 2 : 0,
        spo2CleanBeats: valid ? 8 : 0,
        irDc: active ? 118342 : 2100,
        perfusionPct: active ? 0.84 : 0,
        motionRmsG: 0.012,
        spo2Correlation: valid ? 0.94 : 0,
      ),
    );
  }

  @override
  Future<List<int>> read(BandChannel channel) async {
    return switch (channel) {
      BandChannel.measurement => _lastMeasurement,
      BandChannel.deviceStatus => _status(),
      BandChannel.batteryLevel => [_batteryPct],
      BandChannel.diagnostics => RepoCareBandPacketEncoder.diagnostics(
        uptimeSec: _uptime,
        bootId: _bootId,
      ),
      BandChannel.ibi => RepoCareBandPacketEncoder.ibis(0, const []),
    };
  }

  @override
  Future<void> writeControl(List<int> bytes) async {
    if (_closed) {
      throw const BandTransportException(BandTransportErrorKind.writeFailed);
    }
    await Future<void>.delayed(const Duration(milliseconds: 80));
    _commandCount = (_commandCount + 1) & 0xFF;
    final command = bytes.length == 1 ? bytes.first : -1;
    var rejected = false;
    if (command == BandPowerCommand.sleep.code && !_sleeping) {
      _sleeping = true;
      _sessionSec = 0;
      // One all-invalid packet, then the 1 Hz notifications stop.
      _sequence = (_sequence + 1) & 0xFFFF;
      _lastMeasurement = RepoCareBandPacketEncoder.measurement(
        ppgState: PpgState.noContact,
        sequence: _sequence,
      );
      _controllers[BandChannel.measurement]!.add(_lastMeasurement);
      // The firmware publishes one matching diagnostics packet with it
      // (BandApp.cpp, enterStandby): identity and TempState only.
      _controllers[BandChannel.diagnostics]!.add(
        RepoCareBandPacketEncoder.diagnostics(
          uptimeSec: _uptime,
          bootId: _bootId,
        ),
      );
    } else if (command == BandPowerCommand.wake.code && _sleeping) {
      _sleeping = false;
      _awakeTicks = 0; // fresh session: NO_CONTACT -> SETTLING -> ...
    } else if (command != BandPowerCommand.sleep.code &&
        command != BandPowerCommand.wake.code) {
      rejected = true;
    }
    _controllers[BandChannel.deviceStatus]!.add(
      RepoCareBandPacketEncoder.deviceStatus(
        sleeping: _sleeping,
        batteryPercent: _batteryPct,
        batteryMv: _batteryMv.round(),
        commandCount: _commandCount,
        lastCommandRejected: rejected,
      ),
    );
  }

  // Demo only: drops the link as if the band went out of range.
  void simulateConnectionLoss() => _close();

  @override
  Future<void> disconnect() async => _close();

  void _close() {
    if (_closed) return;
    _closed = true;
    _timer?.cancel();
    _links.add(BandLinkEvent.disconnected);
    for (final controller in _controllers.values) {
      unawaited(controller.close());
    }
    unawaited(_links.close());
  }
}
