import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../../../core/network/dio_client.dart';
import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../data/datasources/medtronic_remote_datasource.dart';
import '../../data/medtronic_account_binding.dart';
import '../../data/medtronic_exception.dart';
import '../../data/models/medtronic_models.dart';
import '../../data/repositories/medtronic_repository.dart';
import '../controllers/medtronic_controller.dart';

final medtronicRemoteDatasourceProvider = Provider<MedtronicRemoteDatasource>((
  ref,
) {
  // Its own client, so the account binding applies to Medtronic requests only
  // and the shared client is left untouched. Same base URL, timeouts and
  // Firebase AuthInterceptor; the binding runs after the token is attached.
  final client = DioClient()
    ..dio.interceptors.add(MedtronicAccountBindingInterceptor());
  return MedtronicRemoteDatasource(client);
});

final medtronicRepositoryProvider = Provider<MedtronicRepository>((ref) {
  return MedtronicRepository(ref.watch(medtronicRemoteDatasourceProvider));
});

// Opens Medtronic's sign-in page in a Chrome Custom Tab: the real browser
// (the user signs in on Medtronic's own page; RepoCare never sees it), shown in
// RepoCare's own task so RepoCare can come back to the front once the
// connection is confirmed. Never an embedded WebView: without Custom Tabs it
// falls back to the external browser. Overridable in tests.
final medtronicBrowserLauncherProvider = Provider<Future<bool> Function(Uri)>(
  (ref) => (uri) async {
    final customTab = await supportsLaunchMode(LaunchMode.inAppBrowserView);
    return launchUrl(
      uri,
      mode: customTab
          ? LaunchMode.inAppBrowserView
          : LaunchMode.externalApplication,
    );
  },
);

// Brings RepoCare back to the front after a confirmed Medtronic connection,
// closing the Custom Tab RepoCare opened (MainActivity, Android). Returns false
// where it is unavailable or refused (other platforms, background launch
// limits): the user then closes the tab to come back. Overridable in tests.
const _appForegroundChannel = MethodChannel(
  'com.repocare.mobile/app_foreground',
);

final medtronicReturnToAppProvider = Provider<Future<bool> Function()>(
  (ref) => () async {
    try {
      return await _appForegroundChannel.invokeMethod<bool>('returnToApp') ??
          false;
    } on PlatformException {
      return false;
    } on MissingPluginException {
      return false;
    }
  },
);

// While Medtronic's sign-in page is open: check the status (status only) every
// [interval] for the new connection, at most [maxChecks] times (10 minutes, the
// sign-in's own lifetime). Overridable in tests.
class MedtronicSignInWatch {
  const MedtronicSignInWatch({
    this.interval = const Duration(seconds: 2),
    this.maxChecks = 300,
  });

  final Duration interval;
  final int maxChecks;
}

final medtronicSignInWatchProvider = Provider<MedtronicSignInWatch>(
  (ref) => const MedtronicSignInWatch(),
);

// Overridable clock for deterministic tests (data age, chart axes).
final medtronicClockProvider = Provider<DateTime Function()>(
  (ref) => DateTime.now,
);

// The signed-in Firebase uid, or null. Everything Medtronic-related is keyed to
// it, so a sign-out or account switch can never show the previous user's data.
final medtronicAccountProvider = Provider<String?>((ref) {
  return ref.watch(authStateChangesProvider).asData?.value?.uid;
});

// Connection status only (no glucose values), for the Devices hub card.
//
// One auto-disposed instance per uid: a value fetched for one account lives
// only in that account's instance, which is discarded once nothing watches it.
// Riverpod keeps a provider's previous value inside later loading and error
// states, so a single shared instance would still hold the previous user's
// data after a sign-out or account switch.
final medtronicStatusProvider = FutureProvider.autoDispose
    .family<MedtronicStatus, String?>((ref, uid) async {
      if (uid == null || ref.read(medtronicAccountProvider) != uid) {
        throw const MedtronicException(MedtronicErrorKind.sessionExpired);
      }
      return ref.read(medtronicRepositoryProvider).getStatus(uid);
    }, retry: (_, _) => null);

// Full Medtronic screen state (status, latest reading, history, statistics),
// one auto-disposed instance per uid for the same reason. Watch it as
// medtronicControllerProvider(ref.watch(medtronicAccountProvider)).
final medtronicControllerProvider = AsyncNotifierProvider.autoDispose
    .family<MedtronicController, MedtronicState, String?>(
      MedtronicController.new,
      retry: (_, _) => null,
    );

// How the screen waits for a new connection's first sync, done by the backend
// scheduler: poll the status (status only, no readings) every [interval], at
// most [maxAttempts] times (about 2 minutes). Overridable in tests.
class MedtronicFirstSyncPolling {
  const MedtronicFirstSyncPolling({
    this.interval = const Duration(seconds: 5),
    this.maxAttempts = 24,
  });

  final Duration interval;
  final int maxAttempts;
}

final medtronicFirstSyncPollingProvider = Provider<MedtronicFirstSyncPolling>(
  (ref) => const MedtronicFirstSyncPolling(),
);

// How often the reading's age and stale badge are recomputed while the
// Medtronic screen is visible. Overridable in tests.
final medtronicFreshnessIntervalProvider = Provider<Duration>(
  (ref) => const Duration(minutes: 1),
);

// The current time, re-emitted every [medtronicFreshnessIntervalProvider].
// Auto-disposed: the timer stops as soon as no screen watches it.
final medtronicNowProvider = StreamProvider.autoDispose<DateTime>((ref) {
  final clock = ref.watch(medtronicClockProvider);
  final interval = ref.watch(medtronicFreshnessIntervalProvider);
  final controller = StreamController<DateTime>();
  controller.add(clock());
  final timer = Timer.periodic(interval, (_) => controller.add(clock()));
  ref.onDispose(() {
    timer.cancel();
    controller.close();
  });
  return controller.stream;
});

// Default history window.
const GlucosePeriod medtronicDefaultPeriod = GlucosePeriod.defaultPeriod;
