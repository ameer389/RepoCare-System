import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../data/datasources/nightscout_remote_datasource.dart';
import '../../data/models/nightscout_models.dart';
import '../../data/repositories/nightscout_repository.dart';
import '../controllers/nightscout_controller.dart';

final nightscoutRemoteDatasourceProvider = Provider<NightscoutRemoteDatasource>(
  (ref) => NightscoutRemoteDatasource(ref.watch(dioClientProvider)),
);

final nightscoutRepositoryProvider = Provider<NightscoutRepository>(
  (ref) => NightscoutRepository(ref.watch(nightscoutRemoteDatasourceProvider)),
);

// The signed-in account. Glucose Insights state is rebuilt when it changes,
// so one account's connection or readings are never shown to another.
final nightscoutUserIdProvider = Provider<String?>(
  (ref) => ref.watch(authStateChangesProvider).asData?.value?.uid,
);

// Opens setup-guide links in the system browser. Overridable in tests.
final nightscoutLinkLauncherProvider = Provider<Future<bool> Function(Uri)>(
  (ref) =>
      (uri) => launchUrl(uri, mode: LaunchMode.externalApplication),
);

// Overridable clock so freshness and chart windows are deterministic in tests.
final nightscoutClockProvider = Provider<DateTime Function()>(
  (ref) => DateTime.now,
);

// Connection status only, for the Devices hub card.
final nightscoutStatusProvider = FutureProvider<NightscoutStatus>((ref) {
  ref.watch(nightscoutUserIdProvider);
  return ref.watch(nightscoutRepositoryProvider).getStatus();
}, retry: (_, _) => null);

// Full Glucose Insights screen state.
final nightscoutControllerProvider =
    AsyncNotifierProvider<NightscoutController, NightscoutState>(
      NightscoutController.new,
      retry: (_, _) => null,
    );
