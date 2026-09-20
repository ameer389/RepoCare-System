import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/reports/data/datasources/reports_remote_datasource.dart';
import 'package:mobile/features/reports/data/models/get_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/models/report_file_response.dart';
import 'package:mobile/features/reports/data/models/report_insight_response.dart';
import 'package:mobile/features/reports/data/models/retry_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_request.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_response.dart';
import 'package:mobile/features/reports/data/repositories/reports_repository.dart';
import 'package:mobile/features/reports/presentation/pages/report_file_viewer_page.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('image viewer receives returned authenticated bytes', (
    tester,
  ) async {
    final repository = _FileRepository(
      file: ReportFileResponse(
        bytes: Uint8List.fromList(_transparentPng),
        contentType: 'image/png',
      ),
    );

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();

    expect(
      find.byKey(const ValueKey('original-report-image-viewer')),
      findsOneWidget,
    );
    expect(repository.getFileCallCount, 1);
    expect(repository.retryCallCount, 0);
    expect(repository.getReportCallCount, 0);
  });

  testWidgets('PDF viewer receives returned bytes through local builder', (
    tester,
  ) async {
    final repository = _FileRepository(
      file: ReportFileResponse(
        bytes: Uint8List.fromList([37, 80, 68, 70]),
        contentType: 'application/pdf',
      ),
    );

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('test-pdf-viewer')), findsOneWidget);
    expect(find.text('PDF bytes: 4'), findsOneWidget);
    expect(repository.getFileCallCount, 1);
    expect(repository.retryCallCount, 0);
  });

  testWidgets('unknown MIME type shows unsupported state', (tester) async {
    final repository = _FileRepository(
      file: ReportFileResponse(
        bytes: Uint8List.fromList([1, 2, 3]),
        contentType: 'text/plain',
      ),
    );

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();

    expect(find.text('Unsupported file type'), findsOneWidget);
  });

  testWidgets('404 shows file not found state', (tester) async {
    final repository = _FileRepository(
      error: DioException(
        requestOptions: RequestOptions(path: '/reports/rep-1/file'),
        response: Response<void>(
          requestOptions: RequestOptions(path: '/reports/rep-1/file'),
          statusCode: 404,
        ),
      ),
    );

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();

    expect(find.text('File not found'), findsOneWidget);
  });
}

Widget _app(_FileRepository repository) {
  return ProviderScope(
    overrides: [
      reportsRepositoryProvider.overrideWith((ref) => repository),
      reportPdfViewerBuilderProvider.overrideWith(
        (ref) =>
            (context, file) => Text(
              'PDF bytes: ${file.bytes.length}',
              key: const ValueKey('test-pdf-viewer'),
            ),
      ),
    ],
    child: const MaterialApp(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: ReportFileViewerPage(reportId: 'rep-1'),
    ),
  );
}

class _FileRepository implements ReportsRepository {
  _FileRepository({this.file, this.error});

  final ReportFileResponse? file;
  final Object? error;
  int getFileCallCount = 0;
  int getReportCallCount = 0;
  int retryCallCount = 0;

  @override
  Future<ReportFileResponse> getReportFile(String reportId) async {
    getFileCallCount += 1;
    final error = this.error;
    if (error != null) {
      throw error;
    }

    return file!;
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) {
    getReportCallCount += 1;
    throw UnimplementedError();
  }

  @override
  Future<RetryMedicalReportResponse> retryReport(String reportId) {
    retryCallCount += 1;
    throw UnimplementedError();
  }

  @override
  Future<void> deleteReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<GetMedicalReportsResponse> getReports() {
    throw UnimplementedError();
  }

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) {
    throw const ReportInsightUnavailableException();
  }

  @override
  Future<UploadMedicalReportResponse> uploadReport(
    UploadMedicalReportRequest request,
  ) {
    throw UnimplementedError();
  }
}

const _transparentPng = [
  0x89,
  0x50,
  0x4E,
  0x47,
  0x0D,
  0x0A,
  0x1A,
  0x0A,
  0x00,
  0x00,
  0x00,
  0x0D,
  0x49,
  0x48,
  0x44,
  0x52,
  0x00,
  0x00,
  0x00,
  0x01,
  0x00,
  0x00,
  0x00,
  0x01,
  0x08,
  0x06,
  0x00,
  0x00,
  0x00,
  0x1F,
  0x15,
  0xC4,
  0x89,
  0x00,
  0x00,
  0x00,
  0x0A,
  0x49,
  0x44,
  0x41,
  0x54,
  0x78,
  0x9C,
  0x63,
  0x00,
  0x01,
  0x00,
  0x00,
  0x05,
  0x00,
  0x01,
  0x0D,
  0x0A,
  0x2D,
  0xB4,
  0x00,
  0x00,
  0x00,
  0x00,
  0x49,
  0x45,
  0x4E,
  0x44,
  0xAE,
  0x42,
  0x60,
  0x82,
];
