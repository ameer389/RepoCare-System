import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_pdfview/flutter_pdfview.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../data/models/report_file_response.dart';
import '../../data/datasources/reports_remote_datasource.dart';
import '../../data/repositories/reports_repository.dart';
import '../controllers/report_details_controller.dart';
import '../controllers/report_file_controller.dart';
import '../controllers/reports_controller.dart';
import '../controllers/upload_report_controller.dart';
import '../services/report_polling_scheduler.dart';
import '../services/report_file_picker.dart';

final reportsRemoteDatasourceProvider = Provider<ReportsRemoteDatasource>((
  ref,
) {
  return ReportsRemoteDatasource(ref.watch(dioClientProvider));
});

final reportsRepositoryProvider = Provider<ReportsRepository>((ref) {
  return ReportsRepository(ref.watch(reportsRemoteDatasourceProvider));
});

// Kept for the whole session (see ReportsController.build), dropped on
// sign-out.
final reportsControllerProvider =
    AsyncNotifierProvider.autoDispose<ReportsController, ReportsState>(
      ReportsController.new,
      retry: (_, _) => null,
    );

final uploadReportControllerProvider =
    NotifierProvider<UploadReportController, UploadReportSubmissionState>(
      UploadReportController.new,
    );

final reportDetailsControllerProvider = AsyncNotifierProvider.autoDispose
    .family<ReportDetailsController, ReportDetailsState, String>(
      (reportId) => ReportDetailsController(reportId),
    );

final reportFileControllerProvider = AsyncNotifierProvider.autoDispose
    .family<ReportFileController, ReportFileState, String>(
      (reportId) => ReportFileController(reportId),
    );

typedef ReportPdfViewerBuilder =
    Widget Function(BuildContext context, ReportFileResponse file);

final reportPdfViewerBuilderProvider = Provider<ReportPdfViewerBuilder>((ref) {
  return (context, file) => PDFView(
    key: const ValueKey('original-report-pdf-viewer'),
    pdfData: file.bytes,
    enableSwipe: true,
    autoSpacing: true,
    pageFling: true,
  );
});

final reportPollingIntervalProvider = Provider<Duration>((ref) {
  return const Duration(seconds: 4);
});

final reportPollingSchedulerProvider = Provider<ReportPollingScheduler>((ref) {
  return const TimerReportPollingScheduler();
});

final reportFilePickerProvider = Provider<ReportFilePicker>((ref) {
  return const FilePickerReportFilePicker();
});

final currentDateProvider = Provider<DateTime>((ref) {
  return DateTime.now();
});
