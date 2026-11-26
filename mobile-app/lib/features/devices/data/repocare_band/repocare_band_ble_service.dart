import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_blue_plus/flutter_blue_plus.dart';

import 'repocare_band_protocol.dart';
import 'repocare_band_transport.dart';

// Production RepoCare Band transport over native BLE (flutter_blue_plus).
//
// Android runtime permissions (BLUETOOTH_SCAN / BLUETOOTH_CONNECT on 12+,
// ACCESS_FINE_LOCATION on 11 and older) are requested by flutter_blue_plus
// itself when scanning or connecting; a refusal surfaces here as
// permissionDenied. No system pairing/bonding is needed: the band's GATT
// characteristics are open.
class RepoCareBandBleService implements BandTransport {
  RepoCareBandBleService();

  static final _service = Guid(RepoCareBandUuids.service);
  static final _batteryService = Guid(RepoCareBandUuids.batteryService);
  static final _uuids = <BandChannel, Guid>{
    BandChannel.measurement: Guid(RepoCareBandUuids.measurement),
    BandChannel.diagnostics: Guid(RepoCareBandUuids.diagnostics),
    BandChannel.ibi: Guid(RepoCareBandUuids.ibi),
    BandChannel.deviceStatus: Guid(RepoCareBandUuids.deviceStatus),
    BandChannel.batteryLevel: Guid(RepoCareBandUuids.batteryLevel),
  };
  static final _control = Guid(RepoCareBandUuids.control);

  @override
  bool get isDemo => false;

  @override
  Future<String> scan({Duration timeout = const Duration(seconds: 12)}) async {
    await _ensureAdapterOn();
    final found = Completer<String>();
    final subscription = FlutterBluePlus.onScanResults.listen(
      (results) {
        for (final result in results) {
          final ad = result.advertisementData;
          final matches =
              ad.serviceUuids.contains(_service) ||
              ad.advName == RepoCareBandUuids.deviceName ||
              result.device.platformName == RepoCareBandUuids.deviceName;
          if (matches && !found.isCompleted) {
            found.complete(result.device.remoteId.str);
          }
        }
      },
      onError: (Object error) {
        if (!found.isCompleted) found.completeError(_mapError(error));
      },
    );

    try {
      await FlutterBluePlus.startScan(
        withServices: [_service],
        timeout: timeout,
      );
    } on Object catch (error) {
      await subscription.cancel();
      throw _mapError(error);
    }

    // startScan returns immediately; the scan stops by itself at [timeout].
    final scanEnded = FlutterBluePlus.isScanning.where((s) => !s).first;
    try {
      return await Future.any([
        found.future,
        scanEnded.then<String>(
          (_) => throw const BandTransportException(
            BandTransportErrorKind.deviceNotFound,
          ),
        ),
      ]);
    } finally {
      await subscription.cancel();
      await stopScan();
    }
  }

  @override
  Future<void> stopScan() async {
    try {
      if (FlutterBluePlus.isScanningNow) await FlutterBluePlus.stopScan();
    } on Object catch (error) {
      debugPrint('RepoCare Band: stopScan failed: $error');
    }
  }

  @override
  Future<BandSession> connect(
    String remoteId, {
    Duration timeout = const Duration(seconds: 20),
  }) async {
    await _ensureAdapterOn();
    final device = BluetoothDevice.fromId(remoteId);
    try {
      // The payloads fit the default 23-byte ATT MTU, so no MTU request.
      await device.connect(
        license: License.nonprofit,
        timeout: timeout,
        mtu: null,
      );
    } on Object catch (error) {
      throw _mapError(error, fallback: BandTransportErrorKind.connectionFailed);
    }

    try {
      final services = await device.discoverServices();
      final band = services.where((s) => s.uuid == _service).firstOrNull;
      if (band == null) {
        throw const BandTransportException(
          BandTransportErrorKind.missingCharacteristics,
          'RepoCare Band service not found',
        );
      }
      final battery = services
          .where((s) => s.uuid == _batteryService)
          .firstOrNull;

      BluetoothCharacteristic? find(BluetoothService? service, Guid uuid) =>
          service?.characteristics.where((c) => c.uuid == uuid).firstOrNull;

      final characteristics = <BandChannel, BluetoothCharacteristic>{};
      for (final entry in _uuids.entries) {
        final owner = entry.key == BandChannel.batteryLevel ? battery : band;
        final characteristic = find(owner, entry.value);
        if (characteristic != null) characteristics[entry.key] = characteristic;
      }
      // Measurement is required; everything else is optional per PROTOCOL.md
      // (older firmware lacks c005/c006 and the Battery Service).
      if (!characteristics.containsKey(BandChannel.measurement)) {
        throw const BandTransportException(
          BandTransportErrorKind.missingCharacteristics,
          'Measurement characteristic (c002) not found',
        );
      }

      final session = _BleBandSession(
        device,
        characteristics,
        find(band, _control),
      );
      await session._subscribeAll();
      return session;
    } on Object catch (error) {
      try {
        await device.disconnect();
      } on Object {
        // Already gone.
      }
      if (error is BandTransportException) rethrow;
      throw _mapError(error, fallback: BandTransportErrorKind.connectionFailed);
    }
  }

  Future<void> _ensureAdapterOn() async {
    if (!await FlutterBluePlus.isSupported) {
      throw const BandTransportException(
        BandTransportErrorKind.bluetoothUnsupported,
      );
    }
    // The first adapter states on iOS are "unknown" while CoreBluetooth starts.
    final state = await FlutterBluePlus.adapterState
        .where(
          (s) =>
              s != BluetoothAdapterState.unknown &&
              s != BluetoothAdapterState.turningOn,
        )
        .first
        .timeout(
          const Duration(seconds: 4),
          onTimeout: () => FlutterBluePlus.adapterStateNow,
        );
    switch (state) {
      case BluetoothAdapterState.on:
        return;
      case BluetoothAdapterState.unauthorized:
        throw const BandTransportException(
          BandTransportErrorKind.permissionDenied,
        );
      case BluetoothAdapterState.unavailable:
        throw const BandTransportException(
          BandTransportErrorKind.bluetoothUnsupported,
        );
      default:
        throw const BandTransportException(BandTransportErrorKind.bluetoothOff);
    }
  }
}

BandTransportException _mapError(
  Object error, {
  BandTransportErrorKind fallback = BandTransportErrorKind.connectionFailed,
}) {
  if (error is BandTransportException) return error;
  final text = switch (error) {
    FlutterBluePlusException(:final description, :final function) =>
      '$function: $description',
    PlatformException(:final message, :final code) => '$code: $message',
    _ => error.toString(),
  };
  final lower = text.toLowerCase();
  if (lower.contains('permission')) {
    return BandTransportException(
      BandTransportErrorKind.permissionDenied,
      text,
    );
  }
  if (lower.contains('location services')) {
    return BandTransportException(
      BandTransportErrorKind.locationServicesOff,
      text,
    );
  }
  if (lower.contains('must be turned on') || lower.contains('adapter is off')) {
    return BandTransportException(BandTransportErrorKind.bluetoothOff, text);
  }
  return BandTransportException(fallback, text);
}

class _BleBandSession implements BandSession {
  _BleBandSession(this._device, this._characteristics, this._control);

  final BluetoothDevice _device;
  final Map<BandChannel, BluetoothCharacteristic> _characteristics;
  final BluetoothCharacteristic? _control;
  final _controllers = <BandChannel, StreamController<List<int>>>{};
  final _links = StreamController<BandLinkEvent>.broadcast();
  final _subscriptions = <StreamSubscription<Object?>>[];
  bool _closed = false;

  @override
  String get remoteId => _device.remoteId.str;

  @override
  bool get hasControl => _control != null;

  @override
  bool has(BandChannel channel) => _characteristics.containsKey(channel);

  @override
  Stream<List<int>> notifications(BandChannel channel) =>
      (_controllers[channel] ??= StreamController<List<int>>.broadcast())
          .stream;

  @override
  Stream<BandLinkEvent> get linkEvents => _links.stream;

  Future<void> _subscribeAll() async {
    _subscriptions.add(
      _device.connectionState.listen((state) {
        if (state == BluetoothConnectionState.disconnected) _close();
      }),
    );
    for (final entry in _characteristics.entries) {
      final controller = _controllers[entry.key] ??=
          StreamController<List<int>>.broadcast();
      final subscription = entry.value.onValueReceived.listen(controller.add);
      _device.cancelWhenDisconnected(subscription);
      _subscriptions.add(subscription);
      if (entry.value.properties.notify) {
        try {
          await entry.value.setNotifyValue(true);
        } on Object catch (error) {
          // A required channel must notify; optional ones may be skipped.
          if (entry.key == BandChannel.measurement) {
            throw _mapError(
              error,
              fallback: BandTransportErrorKind.connectionFailed,
            );
          }
          debugPrint('RepoCare Band: notify ${entry.key.name} failed: $error');
        }
      }
    }
  }

  @override
  Future<List<int>> read(BandChannel channel) async {
    final characteristic = _characteristics[channel];
    if (characteristic == null) {
      throw BandTransportException(
        BandTransportErrorKind.readFailed,
        '${channel.name} not available',
      );
    }
    try {
      return await characteristic.read();
    } on Object catch (error) {
      throw _mapError(error, fallback: BandTransportErrorKind.readFailed);
    }
  }

  @override
  Future<void> writeControl(List<int> bytes) async {
    final control = _control;
    if (control == null) {
      throw const BandTransportException(
        BandTransportErrorKind.writeFailed,
        'Control characteristic (c005) not available',
      );
    }
    try {
      await control.write(bytes, withoutResponse: !control.properties.write);
    } on Object catch (error) {
      throw _mapError(error, fallback: BandTransportErrorKind.writeFailed);
    }
  }

  @override
  Future<void> disconnect() async {
    try {
      await _device.disconnect();
    } on Object catch (error) {
      debugPrint('RepoCare Band: disconnect failed: $error');
    }
    _close();
  }

  void _close() {
    if (_closed) return;
    _closed = true;
    _links.add(BandLinkEvent.disconnected);
    for (final subscription in _subscriptions) {
      unawaited(subscription.cancel());
    }
    for (final controller in _controllers.values) {
      unawaited(controller.close());
    }
    unawaited(_links.close());
  }
}
