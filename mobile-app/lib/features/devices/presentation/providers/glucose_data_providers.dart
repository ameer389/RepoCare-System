import 'package:file_picker/file_picker.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/cache/session_cache.dart';
import '../../../../core/network/dio_client_provider.dart';
import '../../data/datasources/glucose_data_remote_datasource.dart';
import '../../data/models/glucose_comparison_models.dart';
import '../../data/models/glucose_data_models.dart';
import '../../data/repositories/glucose_data_repository.dart';
import '../controllers/carelink_import_controller.dart';
import '../controllers/glucose_analytics_controller.dart';
import '../controllers/glucose_comparison_controller.dart';
import '../controllers/glucose_history_controller.dart';
import 'nightscout_providers.dart';

final glucoseDataRemoteDatasourceProvider =
    Provider<GlucoseDataRemoteDatasource>(
      (ref) => GlucoseDataRemoteDatasource(ref.watch(dioClientProvider)),
    );

final glucoseDataRepositoryProvider = Provider<GlucoseDataRepository>(
  (ref) =>
      GlucoseDataRepository(ref.watch(glucoseDataRemoteDatasourceProvider)),
);

// Every stored glucose source of the signed-in account.
final glucoseSourcesProvider = FutureProvider<GlucoseSourcesData>((ref) {
  ref.watch(nightscoutUserIdProvider);
  return ref.watch(glucoseDataRepositoryProvider).getSources();
}, retry: (_, _) => null);

// The shared, source-aware glucose history.
final glucoseHistoryControllerProvider =
    AsyncNotifierProvider<GlucoseHistoryController, GlucoseHistoryState>(
      GlucoseHistoryController.new,
      retry: (_, _) => null,
    );

// Deterministic analytics of the stored data (7 / 14 / 30 days).
final glucoseAnalyticsControllerProvider =
    AsyncNotifierProvider<GlucoseAnalyticsController, GlucoseAnalyticsState>(
      GlucoseAnalyticsController.new,
      retry: (_, _) => null,
    );

// The zone local days are counted in, shared by Trends and comparisons.
final glucoseZoneProvider = FutureProvider<String>((ref) async {
  ref.watch(nightscoutUserIdProvider);
  final sources = await ref.watch(glucoseSourcesProvider.future);
  return glucoseAnalyticsZone(
    importZone: sources.latestImport?.timeZone,
    deviceOffset: ref.read(careLinkDeviceOffsetProvider),
  );
}, retry: (_, _) => null);

// One comparison result per request: the Overview highlight and the
// comparison screen share it when they ask the same question, and a changed
// selection is a new request (an older response never replaces it).
// Kept in memory for a while after no screen shows it (see cacheFor), and
// computed again when the stored sources change (an import or a sync).
final glucoseComparisonProvider = FutureProvider.autoDispose
    .family<GlucoseComparison, GlucoseComparisonRequest>((ref, request) async {
      ref.cacheFor(screenCacheDuration);
      ref.watch(nightscoutUserIdProvider);
      await ref.watch(glucoseSourcesProvider.future);
      return ref.read(glucoseDataRepositoryProvider).getComparison(request);
    }, retry: (_, _) => null);

final comparisonSelectionProvider =
    NotifierProvider<ComparisonSelectionController, ComparisonSelection>(
      ComparisonSelectionController.new,
    );

final glucoseInsightsTabProvider =
    NotifierProvider<GlucoseInsightsTabController, GlucoseInsightsTab>(
      GlucoseInsightsTabController.new,
    );

// The phone's current UTC offset, used only to suggest a time zone.
final careLinkDeviceOffsetProvider = Provider<Duration>(
  (ref) => DateTime.now().timeZoneOffset,
);

final careLinkFilePickerProvider = Provider<CareLinkFilePicker>(
  (ref) => const FilePickerCareLinkFilePicker(),
);

// Import screen state; dropped (with the file bytes) when the screen closes.
final careLinkImportControllerProvider =
    NotifierProvider.autoDispose<CareLinkImportController, CareLinkImportState>(
      CareLinkImportController.new,
    );

class FilePickerCareLinkFilePicker implements CareLinkFilePicker {
  const FilePickerCareLinkFilePicker();

  @override
  Future<PickedCareLinkFile?> pickCsv() async {
    final file = await FilePicker.pickFile(
      type: FileType.custom,
      allowedExtensions: const ['csv'],
    );
    if (file == null) {
      return null;
    }
    return PickedCareLinkFile(name: file.name, bytes: await file.readAsBytes());
  }
}
