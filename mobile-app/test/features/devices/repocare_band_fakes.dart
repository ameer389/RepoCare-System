import 'dart:async';

import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/models/repocare_band_backend_models.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_packet_encoder.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_protocol.dart';
import 'package:mobile/features/devices/data/repocare_band/repocare_band_transport.dart';
import 'package:mobile/features/devices/data/repocare_band/stress_baseline_store.dart';
import 'package:mobile/features/devices/data/repositories/repocare_band_backend_repository.dart';
import 'package:mobile/features/devices/presentation/controllers/repocare_band_controller.dart';
import 'package:mobile/features/devices/presentation/providers/repocare_band_providers.dart';

// A scriptable band: tests push raw packets exactly as BLE would deliver them.
class FakeBandSession implements BandSession {
  FakeBandSession({
    this.channels = const {
      BandChannel.measurement,
      BandChannel.diagnostics,
      BandChannel.ibi,
      BandChannel.deviceStatus,
      BandChannel.batteryLevel,
    },
    this.control = true,
    this.autoAck = true,
  }) {
    values[BandChannel.measurement] = RepoCareBandPacketEncoder.measurement();
    values[BandChannel.diagnostics] = RepoCareBandPacketEncoder.diagnostics();
    values[BandChannel.deviceStatus] = status();
    values[BandChannel.batteryLevel] = [84];
  }

  final Set<BandChannel> channels;
  final bool control;
  // Acknowledge control writes like the firmware (counter + c006 notify).
  final bool autoAck;
  final values = <BandChannel, List<int>>{};
  final writes = <List<int>>[];
  final _controllers = {
    for (final c in BandChannel.values)
      c: StreamController<List<int>>.broadcast(),
  };
  final _links = StreamController<BandLinkEvent>.broadcast();
  bool sleeping = false;
  int commandCount = 0;
  int disconnectCalls = 0;
  Object? writeError;

  List<int> status({
    bool? sleeping,
    bool batteryAvailable = true,
    int batteryPercent = 84,
    int batteryMv = 4040,
    bool charging = false,
    bool rejected = false,
  }) => RepoCareBandPacketEncoder.deviceStatus(
    sleeping: sleeping ?? this.sleeping,
    batteryAvailable: batteryAvailable,
    batteryPercent: batteryPercent,
    batteryMv: batteryMv,
    charging: charging,
    lastCommandRejected: rejected,
    commandCount: commandCount,
  );

  void emit(BandChannel channel, List<int> bytes) {
    values[channel] = bytes;
    _controllers[channel]!.add(bytes);
  }

  void emitMeasurement(List<int> bytes) => emit(BandChannel.measurement, bytes);

  void dropLink() => _links.add(BandLinkEvent.disconnected);

  @override
  String get remoteId => 'AA:BB:CC:DD:EE:FF';

  @override
  bool get hasControl => control;

  @override
  bool has(BandChannel channel) => channels.contains(channel);

  @override
  Stream<List<int>> notifications(BandChannel channel) =>
      _controllers[channel]!.stream;

  @override
  Stream<BandLinkEvent> get linkEvents => _links.stream;

  @override
  Future<List<int>> read(BandChannel channel) async {
    final value = values[channel];
    if (value == null) {
      throw const BandTransportException(BandTransportErrorKind.readFailed);
    }
    return value;
  }

  @override
  Future<void> writeControl(List<int> bytes) async {
    final error = writeError;
    if (error != null) throw error;
    writes.add(bytes);
    if (!autoAck) return;
    commandCount = (commandCount + 1) & 0xFF;
    if (bytes.length == 1 && bytes.first == BandPowerCommand.sleep.code) {
      sleeping = true;
      emitMeasurement(RepoCareBandPacketEncoder.measurement(sequence: 900));
    } else if (bytes.length == 1 && bytes.first == BandPowerCommand.wake.code) {
      sleeping = false;
    }
    if (channels.contains(BandChannel.deviceStatus)) {
      emit(BandChannel.deviceStatus, status());
    }
  }

  @override
  Future<void> disconnect() async {
    disconnectCalls++;
  }
}

class FakeBandTransport implements BandTransport {
  FakeBandTransport({FakeBandSession? session, this.demo = false})
    : sessions = [session ?? FakeBandSession()];

  final bool demo;
  // Each connect() takes the next session (the last one is reused).
  final List<FakeBandSession> sessions;
  Object? scanError;
  Object? connectError;
  int scanCalls = 0;
  int connectCalls = 0;
  int stopScanCalls = 0;
  Completer<void>? scanGate;

  FakeBandSession get session =>
      sessions[(connectCalls - 1).clamp(0, sessions.length - 1)];

  @override
  bool get isDemo => demo;

  @override
  Future<String> scan({Duration timeout = const Duration(seconds: 12)}) async {
    scanCalls++;
    await scanGate?.future;
    final error = scanError;
    if (error != null) throw error;
    return 'AA:BB:CC:DD:EE:FF';
  }

  @override
  Future<void> stopScan() async => stopScanCalls++;

  @override
  Future<BandSession> connect(
    String remoteId, {
    Duration timeout = const Duration(seconds: 20),
  }) async {
    final error = connectError;
    if (error != null) throw error;
    connectCalls++;
    return session;
  }
}

class FakeBandBackend implements RepoCareBandBackendRepository {
  FakeBandBackend({this.deviceId = 'dev_band_1'});

  final String deviceId;
  final submitted = <SubmitSensorReadingRequest>[];
  int registerCalls = 0;
  Object? registerError;
  Object? submitError;
  // Holds registration open until completed (an in-flight request).
  Completer<void>? registerGate;

  @override
  Future<DeviceModel> ensureRegistered() async {
    registerCalls++;
    await registerGate?.future;
    final error = registerError;
    if (error != null) throw error;
    return DeviceModel(
      deviceId: deviceId,
      deviceName: 'RepoCare Band',
      deviceType: 'REPOCARE_BAND',
      connectionSource: 'FLUTTER_BLE',
      gatewayId: null,
      status: 'CONNECTED',
      batteryLevel: null,
      lastSyncAt: null,
      createdAt: '2026-11-27T10:00:00Z',
      updatedAt: '2026-11-27T10:00:00Z',
    );
  }

  @override
  Future<SubmitReadingOutcome> submitReading(
    SubmitSensorReadingRequest request,
  ) async {
    final error = submitError;
    if (error != null) throw error;
    submitted.add(request);
    return SubmitReadingOutcome.created;
  }
}

class TestClock {
  TestClock([DateTime? start]) : now = start ?? DateTime.utc(2026, 11, 27, 10);

  DateTime now;

  DateTime call() => now;

  void advance(Duration d) => now = now.add(d);
}

List<Override> bandOverrides({
  required FakeBandTransport transport,
  FakeBandBackend? backend,
  StressBaselineStore? baselineStore,
  TestClock? clock,
  String? uid = 'uid-a',
  // Replaces the fixed [uid] (e.g. an account that changes during a test).
  Override? account,
  RepoCareBandTimings timings = const RepoCareBandTimings(),
}) {
  return [
    repoCareBandTransportProvider.overrideWithValue(transport),
    repoCareBandBackendRepositoryProvider.overrideWithValue(
      backend ?? FakeBandBackend(),
    ),
    repoCareBandBaselineStoreProvider.overrideWithValue(
      baselineStore ?? MemoryStressBaselineStore(),
    ),
    account ?? repoCareBandAccountProvider.overrideWithValue(uid),
    repoCareBandClockProvider.overrideWithValue((clock ?? TestClock()).call),
    repoCareBandTimingsProvider.overrideWithValue(timings),
  ];
}

// A valid fingertip packet, as the band sends once HR has settled.
List<int> validPacket({
  required int sequence,
  double hr = 79,
  double spo2 = 99,
  double? temp = 29.0,
  HrConfidence confidence = HrConfidence.high,
  int sessionSec = 30,
  double? rmssd,
  bool prvFinal = false,
  bool motion = false,
}) => RepoCareBandPacketEncoder.measurement(
  heartRateBpm: hr,
  hrConfidence: confidence,
  rhythmBpm: hr,
  spo2Percent: spo2,
  skinTempC: temp,
  prvRmssdMs: rmssd,
  prvFinal: prvFinal,
  prvCoveragePct: 98,
  sessionSec: sessionSec,
  sessionActive: true,
  motion: motion,
  ppgState: PpgState.valid,
  ppgReason: PpgReason.ok,
  spo2Reason: Spo2Reason.ok,
  signalQuality: 92,
  sequence: sequence,
);
