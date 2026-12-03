import 'package:file_picker/file_picker.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../data/datasources/glucose_data_remote_datasource.dart';
import '../../data/models/glucose_data_models.dart';
import '../../data/repositories/glucose_data_repository.dart';
import '../controllers/carelink_import_controller.dart';
import '../controllers/glucose_analytics_controller.dart';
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
