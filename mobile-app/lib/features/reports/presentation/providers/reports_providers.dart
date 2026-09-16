import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../data/datasources/reports_remote_datasource.dart';
import '../../data/repositories/reports_repository.dart';
import '../controllers/reports_controller.dart';
import '../controllers/upload_report_controller.dart';
import '../services/report_file_picker.dart';

final reportsRemoteDatasourceProvider = Provider<ReportsRemoteDatasource>((
  ref,
) {
  return ReportsRemoteDatasource(ref.watch(dioClientProvider));
});

final reportsRepositoryProvider = Provider<ReportsRepository>((ref) {
  return ReportsRepository(ref.watch(reportsRemoteDatasourceProvider));
});

final reportsControllerProvider =
    AsyncNotifierProvider<ReportsController, ReportsState>(
      ReportsController.new,
      retry: (_, _) => null,
    );

final uploadReportControllerProvider =
    NotifierProvider<UploadReportController, UploadReportSubmissionState>(
      UploadReportController.new,
    );

final reportFilePickerProvider = Provider<ReportFilePicker>((ref) {
  return const FilePickerReportFilePicker();
});

final currentDateProvider = Provider<DateTime>((ref) {
  return DateTime.now();
});
