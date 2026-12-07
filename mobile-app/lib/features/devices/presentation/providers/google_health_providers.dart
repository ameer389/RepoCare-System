import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../data/datasources/google_health_remote_datasource.dart';
import '../../data/models/google_health_models.dart';
import '../../data/repositories/google_health_repository.dart';
import '../controllers/google_health_controller.dart';

final googleHealthRemoteDatasourceProvider =
    Provider<GoogleHealthRemoteDatasource>((ref) {
      return GoogleHealthRemoteDatasource(ref.watch(dioClientProvider));
    });

final googleHealthRepositoryProvider = Provider<GoogleHealthRepository>((ref) {
  return GoogleHealthRepository(
    ref.watch(googleHealthRemoteDatasourceProvider),
  );
});

// Opens Google's consent page in the system browser (Chrome / Safari), never
// an in-app WebView. Overridable in tests.
final googleHealthBrowserLauncherProvider =
    Provider<Future<bool> Function(Uri)>(
      (ref) =>
          (uri) => launchUrl(uri, mode: LaunchMode.externalApplication),
    );

// Overridable clock so date windows are deterministic in tests.
final googleHealthClockProvider = Provider<DateTime Function()>(
  (ref) => DateTime.now,
);

// Connection status only (no health values), for the Devices hub card.
final googleHealthStatusProvider = FutureProvider<GoogleHealthStatus>(
  (ref) => ref.watch(googleHealthRepositoryProvider).getStatus(),
  retry: (_, _) => null,
);

// Full Google Health screen state: status plus latest values.
final googleHealthControllerProvider =
    AsyncNotifierProvider<GoogleHealthController, GoogleHealthState>(
      GoogleHealthController.new,
      retry: (_, _) => null,
    );
