import 'package:dio/dio.dart';

import '../../../../core/network/dio_client.dart';
import '../../../../core/network/models/api_response.dart';
import '../models/get_devices_response.dart';
import '../models/repocare_band_backend_models.dart';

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

  // POST /devices/register. A 409 (same deviceType + connectionSource already
  // linked to this user) becomes DeviceAlreadyRegisteredException.
  Future<DeviceModel> registerDevice(RegisterDeviceRequest request) async {
    final Response<Map<String, dynamic>> response;
    try {
      response = await _dioClient.dio.post<Map<String, dynamic>>(
        '/devices/register',
        data: request.toJson(),
      );
    } on DioException catch (error) {
      if (error.response?.statusCode == 409) {
        throw const DeviceAlreadyRegisteredException();
      }
      rethrow;
    }
    final envelope = ApiResponse<DeviceModel>.fromJson(
      response.data ?? const <String, dynamic>{},
      (json) => DeviceModel.fromJson(_asMap(json)),
    );
    final device = envelope.data;
    if (!envelope.success || device == null || device.deviceId.isEmpty) {
      throw StateError('Register response did not include a device.');
    }
    return device;
  }

  // POST /sensor-readings. 201 stores a new reading; 200 means the same
  // clientReadingId was already stored.
  Future<SubmitReadingOutcome> submitSensorReading(
    SubmitSensorReadingRequest request,
  ) async {
    final response = await _dioClient.dio.post<Map<String, dynamic>>(
      '/sensor-readings',
      data: request.toJson(),
    );
    return response.statusCode == 200
        ? SubmitReadingOutcome.alreadySubmitted
        : SubmitReadingOutcome.created;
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
