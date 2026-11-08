import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../data/datasources/devices_remote_datasource.dart';
import '../../data/repositories/devices_repository.dart';
import '../controllers/devices_controller.dart';

final devicesRemoteDatasourceProvider = Provider<DevicesRemoteDatasource>((
  ref,
) {
  return DevicesRemoteDatasource(ref.watch(dioClientProvider));
});

final devicesRepositoryProvider = Provider<DevicesRepository>((ref) {
  return DevicesRepository(ref.watch(devicesRemoteDatasourceProvider));
});

final devicesControllerProvider =
    AsyncNotifierProvider<DevicesController, DevicesState>(
      DevicesController.new,
      retry: (_, _) => null,
    );
