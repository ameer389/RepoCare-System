import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../data/datasources/dashboard_remote_datasource.dart';
import '../../data/repositories/dashboard_repository.dart';
import '../../domain/dashboard_vitals.dart';
import '../controllers/dashboard_controller.dart';
import '../controllers/dashboard_health_sources_controller.dart';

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

// Google Health and Nightscout values for the readings card. Kept for the
// session like the dashboard, dropped on sign-out.
final dashboardHealthSourcesProvider =
    AsyncNotifierProvider.autoDispose<
      DashboardHealthSourcesController,
      DashboardExternalReadings
    >(DashboardHealthSourcesController.new);
