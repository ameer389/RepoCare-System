import '../datasources/devices_remote_datasource.dart';
import '../models/get_devices_response.dart';

// Keeps Devices UI code behind a backend API consumer boundary.
class DevicesRepository {
  const DevicesRepository(this._remoteDatasource);

  final DevicesRemoteDatasource _remoteDatasource;

  Future<GetDevicesResponse> getDevices() {
    return _remoteDatasource.getDevices();
  }
}
