import 'dart:async';

// Raw transport boundary for the RepoCare Band: scan, connect, discover,
// subscribe, read and write bytes. It knows nothing about packet layouts;
// RepoCareBandRepository decodes everything it delivers.
//
// Production uses RepoCareBandBleService (flutter_blue_plus). The emulator
// demo uses RepoCareBandDemoTransport, which is only selected with
// --dart-define=REPOCARE_BAND_DEMO=true.

enum BandTransportErrorKind {
  bluetoothUnsupported,
  bluetoothOff,
  permissionDenied,
  locationServicesOff,
  deviceNotFound,
  connectionFailed,
  missingCharacteristics,
  writeFailed,
  readFailed,
}

class BandTransportException implements Exception {
  const BandTransportException(this.kind, [this.detail]);

  final BandTransportErrorKind kind;
  final String? detail;

  @override
  String toString() => 'BandTransportException(${kind.name}): ${detail ?? ''}';
}

enum BandLinkEvent { connected, disconnected }

// One characteristic stream the session exposes.
enum BandChannel { measurement, diagnostics, ibi, deviceStatus, batteryLevel }

// A connected, discovered and validated band.
abstract class BandSession {
  // Human-readable identifier of the peripheral (MAC on Android, UUID on iOS).
  String get remoteId;

  // Whether the optional characteristics exist on this firmware.
  bool get hasControl;
  bool has(BandChannel channel);

  // Notifications already subscribed. Each emits raw characteristic bytes.
  Stream<List<int>> notifications(BandChannel channel);

  Future<List<int>> read(BandChannel channel);

  // Writes the control characteristic (c005).
  Future<void> writeControl(List<int> bytes);

  // Fires once when the link drops (for any reason).
  Stream<BandLinkEvent> get linkEvents;

  Future<void> disconnect();
}

abstract class BandTransport {
  // True for the emulator demo. The UI labels it and the app never uploads
  // demo values to the backend.
  bool get isDemo;

  // Finds the band (by service UUID / name) and returns its id, or throws
  // BandTransportException(deviceNotFound).
  Future<String> scan({Duration timeout});

  // Connects, discovers services, validates required characteristics and
  // subscribes to notifications.
  Future<BandSession> connect(String remoteId, {Duration timeout});

  Future<void> stopScan();
}
