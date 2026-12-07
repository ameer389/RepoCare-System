import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../data/repocare_band/repocare_band_ble_service.dart';
import '../../data/repocare_band/repocare_band_demo_transport.dart';
import '../../data/repocare_band/repocare_band_repository.dart';
import '../../data/repocare_band/repocare_band_transport.dart';
import '../../data/repocare_band/stress_baseline_store.dart';
import '../../data/repositories/repocare_band_backend_repository.dart';
import '../controllers/repocare_band_controller.dart';
import 'devices_providers.dart';

// Emulator demo switch. Off unless a debug or profile build is started with
//   flutter run --dart-define=REPOCARE_BAND_DEMO=true
// A release build ignores the flag (kReleaseMode is a compile-time constant),
// so a production APK can never ship the simulated band.
const repoCareBandDemoMode =
    !kReleaseMode && bool.fromEnvironment('REPOCARE_BAND_DEMO');

final repoCareBandTransportProvider = Provider<BandTransport>((ref) {
  return repoCareBandDemoMode
      ? RepoCareBandDemoTransport()
      : RepoCareBandBleService();
});

final repoCareBandRepositoryProvider = Provider<RepoCareBandRepository>((ref) {
  return RepoCareBandRepository(ref.watch(repoCareBandTransportProvider));
});

final repoCareBandBackendRepositoryProvider =
    Provider<RepoCareBandBackendRepository>((ref) {
      return RepoCareBandBackendRepository(
        ref.watch(devicesRemoteDatasourceProvider),
      );
    });

// Demo values must never become the user's stored personal baseline.
final repoCareBandBaselineStoreProvider = Provider<StressBaselineStore>((ref) {
  return ref.watch(repoCareBandTransportProvider).isDemo
      ? MemoryStressBaselineStore()
      : const SecureStressBaselineStore(FlutterSecureStorage());
});

final repoCareBandAccountProvider = Provider<String?>((ref) {
  return ref.watch(authStateChangesProvider).asData?.value?.uid;
});

final repoCareBandClockProvider = Provider<DateTime Function()>(
  (ref) => DateTime.now,
);

final repoCareBandTimingsProvider = Provider<RepoCareBandTimings>(
  (ref) => const RepoCareBandTimings(),
);

// Kept alive while the app runs, so leaving and reopening the screen keeps the
// connection; the user ends it with Disconnect (or by signing out).
final repoCareBandControllerProvider =
    NotifierProvider<RepoCareBandController, RepoCareBandState>(
      RepoCareBandController.new,
    );
