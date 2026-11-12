import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/models/get_devices_response.dart';
import '../../domain/device_source.dart';
import '../providers/devices_providers.dart';

class DevicesState {
  const DevicesState({required this.devices});

  final List<DeviceModel> devices;

  // Backend returns devices sorted by updatedAt descending, so the first
  // match is the most recently updated record for that source.
  DeviceModel? deviceFor(DeviceSource source) {
    for (final device in devices) {
      if (source.matchesDeviceType(device.deviceType)) {
        return device;
      }
    }
    return null;
  }

  DeviceSourceStatus statusFor(DeviceSource source) {
    final device = deviceFor(source);
    if (device == null) {
      return DeviceSourceStatus.notConnected;
    }
    return DeviceSourceStatus.fromBackendStatus(device.status);
  }
}

class DevicesController extends AsyncNotifier<DevicesState> {
  bool _refreshInFlight = false;

  @override
  Future<DevicesState> build() async {
    _refreshInFlight = true;
    try {
      return await _loadDevices();
    } finally {
      _refreshInFlight = false;
    }
  }

  Future<void> retry() => refresh(showLoading: !state.hasValue);

  Future<void> refetch() => refresh();

  Future<void> refresh({bool showLoading = false}) async {
    if (_refreshInFlight) {
      return;
    }

    final current = state.asData?.value;
    if (showLoading || current == null) {
      state = const AsyncLoading();
    }

    _refreshInFlight = true;
    try {
      state = AsyncData(await _loadDevices());
    } catch (error, stackTrace) {
      if (current == null) {
        state = AsyncError(error, stackTrace);
      }
    } finally {
      _refreshInFlight = false;
    }
  }

  Future<DevicesState> _loadDevices() async {
    final response = await ref.read(devicesRepositoryProvider).getDevices();
    return DevicesState(devices: response.devices);
  }
}
