import 'dart:async';

import 'repocare_band_protocol.dart';
import 'repocare_band_transport.dart';

// Domain-friendly view of the band: decoded events in, power commands out.
// All byte layouts live in repocare_band_protocol.dart; the transport only
// moves bytes.

sealed class BandEvent {
  const BandEvent();
}

class BandMeasurementEvent extends BandEvent {
  const BandMeasurementEvent(this.measurement);
  final BandMeasurement measurement;
}

class BandDiagnosticsEvent extends BandEvent {
  const BandDiagnosticsEvent(this.diagnostics);
  final BandDiagnostics diagnostics;
}

class BandDeviceStatusEvent extends BandEvent {
  const BandDeviceStatusEvent(this.status);
  final BandDeviceStatus status;
}

class BandBatteryLevelEvent extends BandEvent {
  const BandBatteryLevelEvent(this.percent);
  final int percent;
}

// A payload that could not be decoded (wrong version or length). It is
// reported, never guessed at.
class BandProtocolErrorEvent extends BandEvent {
  const BandProtocolErrorEvent(this.channel, this.error);
  final BandChannel channel;
  final BandProtocolException error;
}

class BandLinkLostEvent extends BandEvent {
  const BandLinkLostEvent();
}

class RepoCareBandConnection {
  RepoCareBandConnection._(this._session) {
    for (final channel in [
      BandChannel.measurement,
      BandChannel.diagnostics,
      BandChannel.deviceStatus,
      BandChannel.batteryLevel,
    ]) {
      if (!_session.has(channel)) continue;
      _subscriptions.add(
        _session.notifications(channel).listen((bytes) {
          final event = decode(channel, bytes);
          if (event != null && !_events.isClosed) _events.add(event);
        }),
      );
    }
    _subscriptions.add(
      _session.linkEvents.listen((event) {
        if (event == BandLinkEvent.disconnected) _closeWith(true);
      }),
    );
  }

  final BandSession _session;
  final _events = StreamController<BandEvent>.broadcast();
  final _subscriptions = <StreamSubscription<Object?>>[];

  String get remoteId => _session.remoteId;
  bool get hasControl => _session.hasControl;
  bool get hasDeviceStatus => _session.has(BandChannel.deviceStatus);
  bool get hasBatteryLevel => _session.has(BandChannel.batteryLevel);
  bool get hasDiagnostics => _session.has(BandChannel.diagnostics);

  Stream<BandEvent> get events => _events.stream;

  // Decodes one characteristic payload. IBI batches are not surfaced (PRV is
  // computed on the band), so they return null.
  static BandEvent? decode(BandChannel channel, List<int> bytes) {
    try {
      return switch (channel) {
        BandChannel.measurement => BandMeasurementEvent(
          BandMeasurement.decode(bytes),
        ),
        BandChannel.diagnostics => BandDiagnosticsEvent(
          BandDiagnostics.decode(bytes),
        ),
        BandChannel.deviceStatus => BandDeviceStatusEvent(
          BandDeviceStatus.decode(bytes),
        ),
        BandChannel.batteryLevel => BandBatteryLevelEvent(
          decodeBatteryLevel(bytes),
        ),
        BandChannel.ibi => null,
      };
    } on BandProtocolException catch (error) {
      return BandProtocolErrorEvent(channel, error);
    }
  }

  // Reads the current value of [channel] and returns its decoded event, or
  // null when the characteristic is absent or the read failed.
  Future<BandEvent?> read(BandChannel channel) async {
    if (!_session.has(channel)) return null;
    try {
      return decode(channel, await _session.read(channel));
    } on BandTransportException {
      return null;
    }
  }

  Future<void> sendPowerCommand(BandPowerCommand command) =>
      _session.writeControl(command.encode());

  Future<void> disconnect() async {
    _closeWith(false);
    await _session.disconnect();
  }

  void _closeWith(bool linkLost) {
    if (_events.isClosed) return;
    if (linkLost) _events.add(const BandLinkLostEvent());
    for (final subscription in _subscriptions) {
      unawaited(subscription.cancel());
    }
    unawaited(_events.close());
  }
}

class RepoCareBandRepository {
  const RepoCareBandRepository(this._transport);

  final BandTransport _transport;

  bool get isDemo => _transport.isDemo;

  Future<String> findBand({Duration timeout = const Duration(seconds: 12)}) =>
      _transport.scan(timeout: timeout);

  Future<void> stopScan() => _transport.stopScan();

  Future<RepoCareBandConnection> connect(
    String remoteId, {
    Duration timeout = const Duration(seconds: 20),
  }) async {
    final session = await _transport.connect(remoteId, timeout: timeout);
    return RepoCareBandConnection._(session);
  }
}
