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
  final client = DioClient()..dio.interceptors.add(MedtronicAccountBindingInterceptor());
  return MedtronicRemoteDatasource(client);
});

final medtronicRepositoryProvider = Provider<MedtronicRepository>((ref) {
  return MedtronicRepository(ref.watch(medtronicRemoteDatasourceProvider));
});

// Opens Medtronic's sign-in page in the system browser, never an in-app
// WebView. Overridable in tests.
final medtronicBrowserLauncherProvider = Provider<Future<bool> Function(Uri)>(
  (ref) =>
      (uri) => launchUrl(uri, mode: LaunchMode.externalApplication),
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

// Default history window.
const GlucosePeriod medtronicDefaultPeriod = GlucosePeriod.defaultPeriod;
