import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../data/datasources/dashboard_remote_datasource.dart';
import '../../data/repositories/dashboard_repository.dart';
import '../controllers/dashboard_controller.dart';

// Dashboard dependency graph: API client to repository to controller.
final dashboardRemoteDatasourceProvider = Provider<DashboardRemoteDatasource>((
  ref,
) {
  return DashboardRemoteDatasource(ref.watch(dioClientProvider));
});

final dashboardRepositoryProvider = Provider<DashboardRepository>((ref) {
  return DashboardRepository(ref.watch(dashboardRemoteDatasourceProvider));
});

// Kept for the whole session (see DashboardController.build), dropped on
// sign-out.
final dashboardControllerProvider =
    AsyncNotifierProvider.autoDispose<DashboardController, DashboardState>(
      DashboardController.new,
    );
