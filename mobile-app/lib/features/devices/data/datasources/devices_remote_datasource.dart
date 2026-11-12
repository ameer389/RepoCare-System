import '../../../../core/network/dio_client.dart';
import '../../../../core/network/models/api_response.dart';
import '../models/get_devices_response.dart';

// Calls Devices endpoints through the authenticated backend API.
class DevicesRemoteDatasource {
  const DevicesRemoteDatasource(this._dioClient);

  final DioClient _dioClient;

  Future<GetDevicesResponse> getDevices() async {
    final response = await _dioClient.dio.get<Map<String, dynamic>>('/devices');
    final envelope = ApiResponse<GetDevicesResponse>.fromJson(
      response.data ?? const <String, dynamic>{},
      (json) => GetDevicesResponse.fromJson(_asMap(json)),
    );

    final devices = envelope.data;
    if (!envelope.success || devices == null) {
      throw StateError('Devices response did not include device data.');
    }

    return devices;
  }
}

Map<String, dynamic> _asMap(Object? value) {
  if (value is Map<String, dynamic>) {
    return value;
  }

  if (value is Map) {
    return value.map((key, value) => MapEntry(key.toString(), value));
  }

  return const <String, dynamic>{};
}
