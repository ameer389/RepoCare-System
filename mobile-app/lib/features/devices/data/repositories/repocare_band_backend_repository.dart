import '../datasources/devices_remote_datasource.dart';
import '../models/get_devices_response.dart';
import '../models/repocare_band_backend_models.dart';

// Backend side of the RepoCare Band: device registration and reading
// submission through the authenticated API. Flutter never writes Firestore;
// the backend owns ownership, validation, normalization and quality.
class RepoCareBandBackendRepository {
  const RepoCareBandBackendRepository(this._remoteDatasource);

  final DevicesRemoteDatasource _remoteDatasource;

  // Returns the authenticated user's RepoCare Band (FLUTTER_BLE) record,
  // registering it first when there is none. An "already registered" answer
  // (409, e.g. a registration from another phone in between) is not an error:
  // the existing record is fetched and used.
  Future<DeviceModel> ensureRegistered() async {
    final existing = await _findBand();
    if (existing != null) return existing;
    try {
      return await _remoteDatasource.registerDevice(
        RegisterDeviceRequest.repoCareBand,
      );
    } on DeviceAlreadyRegisteredException {
      final device = await _findBand();
      if (device == null) {
        throw StateError('Band reported as registered but not listed.');
      }
      return device;
    }
  }

  Future<SubmitReadingOutcome> submitReading(
    SubmitSensorReadingRequest request,
  ) {
    return _remoteDatasource.submitSensorReading(request);
  }

  Future<DeviceModel?> _findBand() async {
    final response = await _remoteDatasource.getDevices();
    const band = RegisterDeviceRequest.repoCareBand;
    for (final device in response.devices) {
      if (device.deviceType.trim().toUpperCase() == band.deviceType &&
          device.connectionSource.trim().toUpperCase() ==
              band.connectionSource &&
          device.deviceId.isNotEmpty) {
        return device;
      }
    }
    return null;
  }
}
