import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../data/datasources/alerts_remote_datasource.dart';
import '../../data/repositories/alerts_repository.dart';
import '../controllers/alerts_controller.dart';
import '../services/alerts_polling_scheduler.dart';

final alertsRemoteDatasourceProvider = Provider<AlertsRemoteDatasource>((ref) {
  return AlertsRemoteDatasource(ref.watch(dioClientProvider));
});

final alertsRepositoryProvider = Provider<AlertsRepository>((ref) {
  return AlertsRepository(ref.watch(alertsRemoteDatasourceProvider));
});

// Kept for the whole session (see AlertsController.build), dropped on
// sign-out.
final alertsControllerProvider =
    AsyncNotifierProvider.autoDispose<AlertsController, AlertsState>(
      AlertsController.new,
      retry: (_, _) => null,
    );

final alertsPollingIntervalProvider = Provider<Duration>((ref) {
  return const Duration(seconds: 10);
});

final alertsPollingSchedulerProvider = Provider<AlertsPollingScheduler>((ref) {
  return const TimerAlertsPollingScheduler();
});
