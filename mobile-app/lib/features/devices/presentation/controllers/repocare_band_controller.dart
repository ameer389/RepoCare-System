import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/models/repocare_band_backend_models.dart';
import '../../data/repocare_band/repocare_band_demo_transport.dart';
import '../../data/repocare_band/repocare_band_protocol.dart';
import '../../data/repocare_band/repocare_band_repository.dart';
import '../../data/repocare_band/repocare_band_transport.dart';
import '../../data/repocare_band/stress_baseline_store.dart';
import '../../data/repositories/repocare_band_backend_repository.dart';
import '../../domain/repocare_band_stress.dart';
import '../../domain/repocare_band_upload_policy.dart';
import '../providers/devices_providers.dart';
import '../providers/repocare_band_providers.dart';

enum BandPhase { disconnected, scanning, connecting, connected, reconnecting }

// Power state as shown in the UI. The band's device-status characteristic
// (c006) is the source of truth; the pending states only last until the band
// acknowledges a command by changing its command counter.
enum BandPower { unknown, awake, sleepPending, sleeping, wakePending, waking }

enum BandIssue {
  bluetoothUnsupported,
  bluetoothOff,
  permissionDenied,
  locationServicesOff,
  deviceNotFound,
  connectionFailed,
  connectionLost,
  protocolUnsupported,
  missingCharacteristics,
  commandFailed,
  commandNotConfirmed,
  commandRejected,
  wakeNoData,
}

enum BandRegistration { idle, registering, registered, failed, demo }

class BandBattery {
  const BandBattery({this.percent, this.volts, this.charging = false});

  // Null means unavailable: never shown as 0 %.
  final int? percent;
  final double? volts;
  final bool charging;
}

class RepoCareBandTimings {
  const RepoCareBandTimings({
    this.scanTimeout = const Duration(seconds: 12),
    this.connectTimeout = const Duration(seconds: 20),
    this.tick = const Duration(seconds: 1),
    this.staleAfter = const Duration(seconds: 5),
    this.statusSync = const Duration(seconds: 3),
    this.wakeTimeout = const Duration(seconds: 8),
    this.temperatureDisplay = const Duration(seconds: 30),
    this.registrationRetry = const Duration(minutes: 1),
    this.reconnectDelays = const [
      Duration(seconds: 2),
      Duration(seconds: 5),
      Duration(seconds: 10),
    ],
  });

  final Duration scanTimeout;
  final Duration connectTimeout;
  final Duration tick;
  final Duration staleAfter;
  final Duration statusSync;
  final Duration wakeTimeout;
  final Duration temperatureDisplay;
  final Duration registrationRetry;
  // Bounded automatic reconnect after an unexpected link loss.
  final List<Duration> reconnectDelays;
}

const _keep = Object();

class RepoCareBandState {
  const RepoCareBandState({
    required this.isDemo,
    this.phase = BandPhase.disconnected,
    this.power = BandPower.unknown,
    this.issue,
    this.remoteId,
    this.hasControl = false,
    this.measurement,
    this.diagnostics,
    this.displayedTempC,
    this.lastPacketAt,
    this.now,
    this.stale = false,
    this.missedPackets = 0,
    this.battery,
    this.stress,
    this.baselinePersisted = true,
    this.registration = BandRegistration.idle,
    this.deviceId,
    this.savedReadings = 0,
    this.lastSavedAt,
    this.uploadFailed = false,
    this.reconnectAttempt = 0,
  });

  final bool isDemo;
  final BandPhase phase;
  final BandPower power;
  final BandIssue? issue;
  final String? remoteId;
  final bool hasControl;
  // Latest live packet. Null while sleeping or not connected.
  final BandMeasurement? measurement;
  final BandDiagnostics? diagnostics;
  // Skin temperature as displayed (refreshed every 30 s, as on the band's
  // own dashboard, or immediately when its state changes).
  final double? displayedTempC;
  final DateTime? lastPacketAt;
  // Last clock tick, for "updated N s ago".
  final DateTime? now;
  final bool stale;
  final int missedPackets;
  final BandBattery? battery;
  final StressView? stress;
  final bool baselinePersisted;
  final BandRegistration registration;
  final String? deviceId;
  final int savedReadings;
  final DateTime? lastSavedAt;
  final bool uploadFailed;
  final int reconnectAttempt;

  bool get isLinkUp => phase == BandPhase.connected;
  bool get isBusy =>
      phase == BandPhase.scanning ||
      phase == BandPhase.connecting ||
      phase == BandPhase.reconnecting;
  bool get isSleeping =>
      power == BandPower.sleeping || power == BandPower.wakePending;
  TempState? get tempState => diagnostics?.tempState;

  RepoCareBandState copyWith({
    BandPhase? phase,
    BandPower? power,
    Object? issue = _keep,
    Object? remoteId = _keep,
    bool? hasControl,
    Object? measurement = _keep,
    Object? diagnostics = _keep,
    Object? displayedTempC = _keep,
    Object? lastPacketAt = _keep,
    Object? now = _keep,
    bool? stale,
    int? missedPackets,
    Object? battery = _keep,
    Object? stress = _keep,
    bool? baselinePersisted,
    BandRegistration? registration,
    Object? deviceId = _keep,
    int? savedReadings,
    Object? lastSavedAt = _keep,
    bool? uploadFailed,
    int? reconnectAttempt,
  }) {
    T pick<T>(Object? value, T current) =>
        identical(value, _keep) ? current : value as T;
    return RepoCareBandState(
      isDemo: isDemo,
      phase: phase ?? this.phase,
      power: power ?? this.power,
      issue: pick(issue, this.issue),
      remoteId: pick(remoteId, this.remoteId),
      hasControl: hasControl ?? this.hasControl,
      measurement: pick(measurement, this.measurement),
      diagnostics: pick(diagnostics, this.diagnostics),
      displayedTempC: pick(displayedTempC, this.displayedTempC),
      lastPacketAt: pick(lastPacketAt, this.lastPacketAt),
      now: pick(now, this.now),
      stale: stale ?? this.stale,
      missedPackets: missedPackets ?? this.missedPackets,
      battery: pick(battery, this.battery),
      stress: pick(stress, this.stress),
      baselinePersisted: baselinePersisted ?? this.baselinePersisted,
      registration: registration ?? this.registration,
      deviceId: pick(deviceId, this.deviceId),
      savedReadings: savedReadings ?? this.savedReadings,
      lastSavedAt: pick(lastSavedAt, this.lastSavedAt),
      uploadFailed: uploadFailed ?? this.uploadFailed,
      reconnectAttempt: reconnectAttempt ?? this.reconnectAttempt,
    );
  }

  // Everything that describes a live link, cleared on disconnect.
  RepoCareBandState cleared({
    required BandPhase phase,
    BandIssue? issue,
    StressView? stress,
  }) => copyWith(
    phase: phase,
    power: BandPower.unknown,
    issue: issue,
    hasControl: false,
    measurement: null,
    diagnostics: null,
    displayedTempC: null,
    lastPacketAt: null,
    stale: false,
    missedPackets: 0,
    battery: null,
    stress: stress,
  );
}

class RepoCareBandController extends Notifier<RepoCareBandState> {
  late RepoCareBandRepository _repository;
  late RepoCareBandBackendRepository _backend;
  late StressBaselineStore _baselineStore;
  late RepoCareBandTimings _timings;
  late DateTime Function() _clock;
  String? _uid;

  RepoCareBandConnection? _connection;
  StreamSubscription<BandEvent>? _events;
  Timer? _ticker;
  Timer? _statusSync;
  Timer? _reconnectTimer;
  StressTracker _tracker = StressTracker();
  final _policy = RepoCareBandUploadPolicy();

  // Incremented whenever a connect attempt must be abandoned (disconnect,
  // dispose, new attempt), so late async results are ignored.
  int _generation = 0;
  bool _userDisconnected = false;
  bool _disposed = false;
  int? _lastSequence;
  int? _lastCommandCount;
  DateTime? _wakingSince;
  DateTime? _tempShownAt;
  TempState? _tempShownState;
  bool _registering = false;
  DateTime? _registrationRetryAt;
  // Incremented on every build (i.e. every account change): async results
  // started for a previous account are dropped.
  int _epoch = 0;
  // While a link is wanted, the controller listens to itself so that a
  // sign-out or account change rebuilds it (and so disconnects the band)
  // immediately, even when the band screen is closed. Riverpod defers the
  // rebuild of a provider without listeners until it is read again.
  ProviderSubscription<RepoCareBandState>? _linkHold;

  @override
  RepoCareBandState build() {
    // Band state belongs to the signed-in account: a different account
    // rebuilds the controller, which disconnects the band.
    _uid = ref.watch(repoCareBandAccountProvider);
    _repository = ref.watch(repoCareBandRepositoryProvider);
    _backend = ref.watch(repoCareBandBackendRepositoryProvider);
    _baselineStore = ref.watch(repoCareBandBaselineStoreProvider);
    _timings = ref.watch(repoCareBandTimingsProvider);
    _clock = ref.watch(repoCareBandClockProvider);
    _disposed = false;
    _epoch++;
    // Nothing from the previous account survives: no baseline, no pending
    // registration.
    _tracker = StressTracker();
    _registering = false;
    _registrationRetryAt = null;
    ref.onDispose(_teardown);
    return RepoCareBandState(
      isDemo: _repository.isDemo,
      stress: _tracker.idleView(StressMessage.disconnected),
    );
  }

  // ---------------------------------------------------------------- connect

  Future<void> connect() async {
    if (state.phase != BandPhase.disconnected) return;
    _userDisconnected = false;
    _reconnectTimer?.cancel();
    _linkHold ??= ref.container.listen(
      repoCareBandControllerProvider,
      (_, _) {},
    );
    state = state.copyWith(reconnectAttempt: 0);
    await _connectOnce(reconnecting: false);
  }

  Future<bool> _connectOnce({required bool reconnecting}) async {
    final generation = ++_generation;
    state = state.copyWith(
      phase: reconnecting ? BandPhase.reconnecting : BandPhase.scanning,
      issue: reconnecting ? state.issue : null,
    );
    RepoCareBandConnection? connection;
    try {
      final remoteId = await _repository.findBand(
        timeout: _timings.scanTimeout,
      );
      if (!_current(generation)) return false;
      if (!reconnecting) state = state.copyWith(phase: BandPhase.connecting);
      connection = await _repository.connect(
        remoteId,
        timeout: _timings.connectTimeout,
      );
      if (!_current(generation)) {
        await connection.disconnect();
        return false;
      }
      await _attach(connection, generation);
      return _current(generation);
    } on BandTransportException catch (error) {
      debugPrint('RepoCare Band: connect failed: $error');
      if (!_current(generation)) return false;
      final issue = _issueFor(error.kind);
      if (!reconnecting || _isTerminal(issue)) {
        state = state.cleared(
          phase: BandPhase.disconnected,
          issue: issue,
          stress: _tracker.idleView(StressMessage.disconnected),
        );
        _userDisconnected = _isTerminal(issue) || _userDisconnected;
      }
      return false;
    } on Object catch (error) {
      debugPrint('RepoCare Band: connect failed: $error');
      if (connection != null && identical(_connection, connection)) _detach();
      await connection?.disconnect();
      if (!_current(generation)) return false;
      if (!reconnecting) {
        state = state.cleared(
          phase: BandPhase.disconnected,
          issue: BandIssue.connectionFailed,
          stress: _tracker.idleView(StressMessage.disconnected),
        );
      }
      return false;
    }
  }

  bool _current(int generation) => !_disposed && generation == _generation;

  Future<void> _attach(
    RepoCareBandConnection connection,
    int generation,
  ) async {
    final uid = _uid;
    final baseline = uid == null ? null : await _baselineStore.load(uid);
    if (!_current(generation)) {
      await connection.disconnect();
      return;
    }
    _connection = connection;
    _tracker = StressTracker(baseline: baseline);
    _policy.reset();
    _lastSequence = null;
    _lastCommandCount = null;
    _wakingSince = null;
    _tempShownAt = null;
    _tempShownState = null;
    _events = connection.events.listen(_onEvent);
    state = state
        .cleared(
          phase: state.phase,
          issue: state.issue,
          stress: _tracker.idleView(StressMessage.placeFingerForCheck),
        )
        .copyWith(
          remoteId: connection.remoteId,
          hasControl: connection.hasControl,
        );

    // Power state first, so a band that is already sleeping is never shown
    // as if its last measurement were live (same order as the band's own
    // dashboard).
    for (final channel in [BandChannel.diagnostics, BandChannel.deviceStatus]) {
      final event = await connection.read(channel);
      if (!_current(generation)) return;
      if (event != null) _onEvent(event);
    }
    if (!connection.hasDeviceStatus && connection.hasBatteryLevel) {
      final event = await connection.read(BandChannel.batteryLevel);
      if (!_current(generation)) return;
      if (event != null) _onEvent(event);
    }
    if (connection.hasControl && state.power == BandPower.unknown) {
      state = state.copyWith(power: BandPower.awake);
    }
    state = state.copyWith(
      phase: BandPhase.connected,
      issue: null,
      reconnectAttempt: 0,
      now: _clock(),
    );
    final first = await connection.read(BandChannel.measurement);
    if (!_current(generation)) return;
    if (first != null) _onEvent(first);
    _ticker?.cancel();
    _ticker = Timer.periodic(_timings.tick, (_) => _onTick());
    unawaited(_ensureRegistered());
  }

  // ------------------------------------------------------------- disconnect

  Future<void> disconnect() async {
    _userDisconnected = true;
    _generation++;
    _reconnectTimer?.cancel();
    _releaseLinkHold();
    final connection = _connection;
    _detach();
    state = state
        .cleared(
          phase: BandPhase.disconnected,
          stress: _tracker.idleView(StressMessage.disconnected),
        )
        .copyWith(reconnectAttempt: 0);
    await _repository.stopScan();
    await connection?.disconnect();
  }

  void _detach() {
    unawaited(_events?.cancel());
    _events = null;
    _ticker?.cancel();
    _ticker = null;
    _statusSync?.cancel();
    _statusSync = null;
    _connection = null;
    if (!_disposed) {
      _tracker.endSession(_clock());
      _uploadStress(_tracker.idleView(StressMessage.disconnected));
    }
    _policy.reset();
  }

  void _onLinkLost() {
    if (_connection == null) return;
    _detach();
    if (_userDisconnected) {
      state = state.cleared(
        phase: BandPhase.disconnected,
        stress: _tracker.idleView(StressMessage.disconnected),
      );
      return;
    }
    state = state.cleared(
      phase: BandPhase.reconnecting,
      issue: BandIssue.connectionLost,
      stress: _tracker.idleView(StressMessage.disconnected),
    );
    _scheduleReconnect(0);
  }

  void _scheduleReconnect(int attempt) {
    final delays = _timings.reconnectDelays;
    if (attempt >= delays.length) {
      state = state.copyWith(
        phase: BandPhase.disconnected,
        issue: BandIssue.connectionLost,
      );
      return;
    }
    state = state.copyWith(reconnectAttempt: attempt + 1);
    _reconnectTimer?.cancel();
    _reconnectTimer = Timer(delays[attempt], () async {
      if (_userDisconnected || _disposed) return;
      final ok = await _connectOnce(reconnecting: true);
      if (_disposed || _userDisconnected) return;
      if (!ok && state.phase == BandPhase.reconnecting) {
        _scheduleReconnect(attempt + 1);
      }
    });
  }

  void _releaseLinkHold() {
    final hold = _linkHold;
    _linkHold = null;
    hold?.close();
  }

  void _teardown() {
    _disposed = true;
    _generation++;
    _reconnectTimer?.cancel();
    _releaseLinkHold();
    final connection = _connection;
    _detach();
    if (connection != null) unawaited(connection.disconnect());
    unawaited(_repository.stopScan());
  }

  // ----------------------------------------------------------------- events

  void _onEvent(BandEvent event) {
    if (_disposed) return;
    switch (event) {
      case BandMeasurementEvent(:final measurement):
        _onMeasurement(measurement);
      case BandDiagnosticsEvent(:final diagnostics):
        state = state.copyWith(diagnostics: diagnostics);
      case BandDeviceStatusEvent(:final status):
        _onDeviceStatus(status);
      case BandBatteryLevelEvent(:final percent):
        if (_connection?.hasDeviceStatus != true) {
          state = state.copyWith(battery: BandBattery(percent: percent));
        }
      case BandProtocolErrorEvent(:final channel, :final error):
        debugPrint('RepoCare Band: ignoring ${channel.name} payload: $error');
        if (channel == BandChannel.measurement &&
            error.kind == BandProtocolErrorKind.unsupportedVersion) {
          _failProtocol();
        }
      case BandLinkLostEvent():
        _onLinkLost();
    }
  }

  // An unsupported measurement version is rejected, never misread.
  void _failProtocol() {
    _userDisconnected = true;
    _generation++;
    final connection = _connection;
    _detach();
    state = state.cleared(
      phase: BandPhase.disconnected,
      issue: BandIssue.protocolUnsupported,
      stress: _tracker.idleView(StressMessage.disconnected),
    );
    if (connection != null) unawaited(connection.disconnect());
  }

  void _onMeasurement(BandMeasurement m) {
    // The initial read and the first notification can carry the same packet.
    if (m.sequence == _lastSequence) return;
    if (state.isSleeping) {
      _lastSequence = m.sequence; // standby: nothing is live
      return;
    }
    final now = _clock();
    var missed = state.missedPackets;
    final last = _lastSequence;
    if (last != null) {
      final gap = (m.sequence - last - 1 + 0x10000) & 0xFFFF;
      if (gap > 0 && gap < 1000) missed += gap;
    }
    _lastSequence = m.sequence;

    final stress = _tracker.update(m, now);
    if (_tracker.baselineChanged) {
      _tracker.baselineChanged = false;
      unawaited(_persistBaseline());
    }

    state = state.copyWith(
      power: state.power == BandPower.waking ? BandPower.awake : state.power,
      issue: state.power == BandPower.waking ? null : state.issue,
      measurement: m,
      displayedTempC: _displayTemp(m, now),
      lastPacketAt: now,
      now: now,
      stale: false,
      missedPackets: missed,
      stress: stress,
    );

    final uploads = _policy.onMeasurement(m, state.diagnostics, now);
    _submitAll(uploads);
    _uploadStress(stress);
  }

  double? _displayTemp(BandMeasurement m, DateTime now) {
    final temp = m.skinTempC;
    final tempState = state.diagnostics?.tempState;
    if (temp == null) {
      _tempShownState = tempState;
      _tempShownAt = null;
      return null;
    }
    final shownAt = _tempShownAt;
    final due =
        shownAt == null ||
        now.difference(shownAt) >= _timings.temperatureDisplay ||
        tempState != _tempShownState ||
        state.displayedTempC == null;
    if (!due) return state.displayedTempC;
    _tempShownAt = now;
    _tempShownState = tempState;
    return temp;
  }

  void _onDeviceStatus(BandDeviceStatus s) {
    final battery = BandBattery(
      percent: s.batteryAvailable ? s.batteryPercent : null,
      volts: s.batteryAvailable ? s.batteryVolts : null,
      charging: s.charging,
    );
    final acked =
        _lastCommandCount != null && s.commandCount != _lastCommandCount;
    _lastCommandCount = s.commandCount;
    var issue = state.issue;
    if (acked) {
      _statusSync?.cancel();
      _statusSync = null;
      if (s.lastCommandRejected) issue = BandIssue.commandRejected;
    }
    state = state.copyWith(battery: battery, issue: issue);

    // A periodic battery update can arrive between a command and its ack:
    // keep the pending state until the command counter changes.
    final power = state.power;
    if (s.sleeping) {
      if (power != BandPower.sleeping &&
          !(power == BandPower.wakePending && !acked)) {
        _enterSleeping();
      }
    } else if (!(power == BandPower.sleepPending && !acked)) {
      if (power == BandPower.sleeping || power == BandPower.wakePending) {
        _wakingSince = _clock();
        state = state.copyWith(power: BandPower.waking); // wait for a packet
      } else if (power != BandPower.waking) {
        state = state.copyWith(power: BandPower.awake);
      }
    }
  }

  void _enterSleeping() {
    final now = _clock();
    _tracker.endSession(now); // the band ended its session too
    final view = _tracker.idleView(StressMessage.bandSleeping);
    _uploadStress(view);
    _policy.reset();
    _tempShownAt = null;
    // Never leave pre-sleep values on screen.
    state = state.copyWith(
      power: BandPower.sleeping,
      measurement: null,
      displayedTempC: null,
      stale: false,
      stress: view,
    );
  }

  void _onTick() {
    if (_disposed || state.phase != BandPhase.connected) return;
    final now = _clock();
    var next = state.copyWith(now: now);
    final wakingSince = _wakingSince;
    if (state.power == BandPower.waking &&
        wakingSince != null &&
        now.difference(wakingSince) >= _timings.wakeTimeout) {
      next = next.copyWith(power: BandPower.awake, issue: BandIssue.wakeNoData);
    }
    final last = state.lastPacketAt;
    final expectsPackets = !state.isSleeping && state.power != BandPower.waking;
    next = next.copyWith(
      stale:
          expectsPackets &&
          last != null &&
          now.difference(last) > _timings.staleAfter,
    );
    state = next;
  }

  // ------------------------------------------------------------ sleep/wake

  Future<void> sleep() => _sendPower(BandPowerCommand.sleep);

  Future<void> wake() => _sendPower(BandPowerCommand.wake);

  Future<void> _sendPower(BandPowerCommand command) async {
    final connection = _connection;
    if (connection == null || !connection.hasControl) return;
    final sleeping = command == BandPowerCommand.sleep;
    final previous = state.power;
    if (sleeping && previous != BandPower.awake) return;
    if (!sleeping && previous != BandPower.sleeping) return;
    final pending = sleeping ? BandPower.sleepPending : BandPower.wakePending;
    state = state.copyWith(power: pending, issue: null);
    try {
      await connection.sendPowerCommand(command);
    } on Object catch (error) {
      debugPrint('RepoCare Band: ${command.name} failed: $error');
      if (state.power == pending) {
        state = state.copyWith(power: previous, issue: BandIssue.commandFailed);
      }
      return;
    }
    if (_connection != connection) return;
    if (!connection.hasDeviceStatus) {
      // No acknowledgement channel on this firmware.
      if (sleeping) {
        _enterSleeping();
      } else {
        _wakingSince = _clock();
        state = state.copyWith(power: BandPower.waking);
      }
      return;
    }
    // The acknowledgement normally arrives as a c006 notification in ~0.1 s.
    if (state.power == pending) {
      _statusSync?.cancel();
      _statusSync = Timer(
        _timings.statusSync,
        () => unawaited(_syncStatus(pending, previous)),
      );
    }
  }

  Future<void> _syncStatus(BandPower pending, BandPower previous) async {
    _statusSync = null;
    final connection = _connection;
    if (connection == null || state.power != pending) return;
    final event = await connection.read(BandChannel.deviceStatus);
    if (_disposed || _connection != connection) return;
    if (event != null) _onEvent(event);
    if (state.power == pending) {
      state = state.copyWith(
        power: previous,
        issue: BandIssue.commandNotConfirmed,
      );
    }
  }

  // ----------------------------------------------------------------- stress

  Future<void> recalibrateStress() async {
    _tracker.recalibrate();
    _tracker.baselineChanged = false;
    await _persistBaseline();
    state = state.copyWith(
      stress: _tracker.idleView(StressMessage.notCalibrated),
    );
  }

  Future<void> _persistBaseline() async {
    final uid = _uid;
    final epoch = _epoch;
    final ok = uid != null && await _baselineStore.save(uid, _tracker.baseline);
    if (!_disposed && epoch == _epoch) {
      state = state.copyWith(baselinePersisted: ok);
    }
  }

  // ------------------------------------------------------------ demo only

  // Simulates the band going out of range. Only available in demo mode.
  void simulateConnectionLoss() {
    final transport = ref.read(repoCareBandTransportProvider);
    if (transport is RepoCareBandDemoTransport) {
      transport.session?.simulateConnectionLoss();
    }
  }

  // --------------------------------------------------------------- backend

  Future<void> _ensureRegistered() async {
    if (_repository.isDemo) {
      state = state.copyWith(registration: BandRegistration.demo);
      return;
    }
    if (_registering || state.deviceId != null || _uid == null) return;
    final epoch = _epoch;
    _registering = true;
    state = state.copyWith(registration: BandRegistration.registering);
    try {
      final device = await _backend.ensureRegistered();
      if (_disposed || epoch != _epoch) return;
      state = state.copyWith(
        registration: BandRegistration.registered,
        deviceId: device.deviceId,
      );
      if (ref.exists(devicesControllerProvider)) {
        unawaited(ref.read(devicesControllerProvider.notifier).refresh());
      }
    } on Object catch (error) {
      debugPrint('RepoCare Band: registration failed: $error');
      if (_disposed || epoch != _epoch) return;
      _registrationRetryAt = _clock().add(_timings.registrationRetry);
      state = state.copyWith(registration: BandRegistration.failed);
    } finally {
      if (epoch == _epoch) _registering = false;
    }
  }

  void _uploadStress(StressView view) {
    final upload = _policy.onStress(view);
    if (upload != null) _submitAll([upload]);
  }

  void _submitAll(List<BandReadingUpload> uploads) {
    if (uploads.isEmpty || _repository.isDemo || _disposed) return;
    final deviceId = state.deviceId;
    if (deviceId == null) {
      // Not registered (yet): these readings are not stored. Retry the
      // registration at most once per registrationRetry.
      final retryAt = _registrationRetryAt;
      if (state.registration == BandRegistration.failed &&
          (retryAt == null || !_clock().isBefore(retryAt))) {
        unawaited(_ensureRegistered());
      }
      return;
    }
    for (final upload in uploads) {
      unawaited(_submit(deviceId, upload));
    }
  }

  // No automatic resend: V1 firmware exposes no stable clientReadingId (see
  // the protocol document), so a retried POST could store a duplicate.
  Future<void> _submit(String deviceId, BandReadingUpload upload) async {
    final epoch = _epoch;
    try {
      await _backend.submitReading(
        SubmitSensorReadingRequest(
          deviceId: deviceId,
          readingType: upload.readingType,
          value: upload.value,
          unit: upload.unit,
          recordedAt: upload.recordedAt,
        ),
      );
      if (_disposed || epoch != _epoch) return;
      state = state.copyWith(
        savedReadings: state.savedReadings + 1,
        lastSavedAt: _clock(),
        uploadFailed: false,
      );
    } on Object catch (error) {
      debugPrint('RepoCare Band: ${upload.readingType} not saved: $error');
      if (!_disposed && epoch == _epoch) {
        state = state.copyWith(uploadFailed: true);
      }
    }
  }

  // ---------------------------------------------------------------- helpers

  static BandIssue _issueFor(BandTransportErrorKind kind) => switch (kind) {
    BandTransportErrorKind.bluetoothUnsupported =>
      BandIssue.bluetoothUnsupported,
    BandTransportErrorKind.bluetoothOff => BandIssue.bluetoothOff,
    BandTransportErrorKind.permissionDenied => BandIssue.permissionDenied,
    BandTransportErrorKind.locationServicesOff => BandIssue.locationServicesOff,
    BandTransportErrorKind.deviceNotFound => BandIssue.deviceNotFound,
    BandTransportErrorKind.missingCharacteristics =>
      BandIssue.missingCharacteristics,
    BandTransportErrorKind.connectionFailed ||
    BandTransportErrorKind.writeFailed ||
    BandTransportErrorKind.readFailed => BandIssue.connectionFailed,
  };

  // Issues automatic reconnects cannot fix.
  static bool _isTerminal(BandIssue issue) =>
      issue == BandIssue.bluetoothUnsupported ||
      issue == BandIssue.bluetoothOff ||
      issue == BandIssue.permissionDenied ||
      issue == BandIssue.locationServicesOff ||
      issue == BandIssue.missingCharacteristics;
}
