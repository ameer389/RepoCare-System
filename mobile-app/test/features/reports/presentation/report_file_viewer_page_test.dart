import 'dart:async';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/app_card.dart';
import 'package:mobile/core/widgets/app_error_state.dart';
import 'package:mobile/core/widgets/app_page_header.dart';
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
  testWidgets('header: back and the small "Original report" title', (
    tester,
  ) async {
    await tester.pumpWidget(_app(_FileRepository(file: _png())));
    await tester.pumpAndSettle();

    final header = tester.widget<AppPageHeader>(
      find.byKey(const ValueKey('original-report-header')),
    );
    expect(header.title, 'Original report');
    expect(header.fallbackRoute, AppRoutes.reportDetails('rep-1'));
    expect(find.byKey(const ValueKey('app-page-header-back')), findsOneWidget);
    expect(find.byType(AppBar), findsNothing);
  });

  testWidgets('Arabic title', (tester) async {
    await tester.pumpWidget(
      _app(_FileRepository(file: _png()), locale: const Locale('ar')),
    );
    await tester.pumpAndSettle();
    expect(find.text('التقرير الأصلي'), findsOneWidget);
  });

  testWidgets('loading shows a skeleton', (tester) async {
    final repository = _FileRepository(pending: Completer());
    await tester.pumpWidget(_app(repository));
    await tester.pump();

    expect(
      find.byKey(const ValueKey('original-report-loading')),
      findsOneWidget,
    );
    expect(find.byType(CircularProgressIndicator), findsNothing);

    repository.pending!.complete(_png());
    await tester.pumpAndSettle();
    expect(find.byKey(const ValueKey('original-report-loading')), findsNothing);
    expect(
      find.byKey(const ValueKey('original-report-image-viewer')),
      findsOneWidget,
    );
  });

  testWidgets('image: interactive viewer on a white bordered card', (
    tester,
  ) async {
    final repository = _FileRepository(file: _png());

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();

    final image = find.byKey(const ValueKey('original-report-image-viewer'));
    expect(image, findsOneWidget);
    expect(
      find.ancestor(of: image, matching: find.byType(InteractiveViewer)),
      findsOneWidget,
    );
    final card = find.byKey(const ValueKey('original-report-card'));
    expect(find.ancestor(of: image, matching: card), findsOneWidget);
    expect(tester.widget<AppCard>(card).color, isNull);
    expect(repository.getFileCallCount, 1);
    expect(repository.retryCallCount, 0);
    expect(repository.getReportCallCount, 0);
  });

  testWidgets('PDF bytes go to the local viewer builder inside the card', (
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

    final pdf = find.byKey(const ValueKey('test-pdf-viewer'));
    expect(pdf, findsOneWidget);
    expect(find.text('PDF bytes: 4'), findsOneWidget);
    expect(
      find.ancestor(
        of: pdf,
        matching: find.byKey(const ValueKey('original-report-card')),
      ),
      findsOneWidget,
    );
    expect(repository.getFileCallCount, 1);
    expect(repository.retryCallCount, 0);
  });

  testWidgets('unknown MIME type shows the unsupported state; retry reloads', (
    tester,
  ) async {
    final repository = _FileRepository(
      file: ReportFileResponse(
        bytes: Uint8List.fromList([1, 2, 3]),
        contentType: 'text/plain',
      ),
    );

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();

    expect(
      find.byKey(const ValueKey('original-report-unsupported')),
      findsOneWidget,
    );
    expect(find.text('Unsupported file type'), findsOneWidget);

    await tester.tap(
      find.byKey(const ValueKey('original-report-retry-button')),
    );
    await tester.pumpAndSettle();
    expect(repository.getFileCallCount, 2);
  });

  testWidgets('404 shows the file-not-found state', (tester) async {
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

    expect(
      find.byKey(const ValueKey('original-report-not-found')),
      findsOneWidget,
    );
    expect(find.text('File not found'), findsOneWidget);
    expect(
      find.byKey(const ValueKey('original-report-retry-button')),
      findsOneWidget,
    );
  });

  testWidgets('failure shows the error state; retry loads the file', (
    tester,
  ) async {
    final repository = _FileRepository(
      error: Exception('network'),
      fileAfterRetry: _png(),
    );

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();

    expect(find.byKey(const ValueKey('original-report-error')), findsOneWidget);
    expect(find.text('Unable to load original report'), findsOneWidget);
    expect(
      tester
          .widget<AppErrorState>(
            find.byKey(const ValueKey('original-report-error')),
          )
          .title,
      'Unable to load original report',
    );

    await tester.tap(
      find.byKey(const ValueKey('original-report-retry-button')),
    );
    await tester.pumpAndSettle();

    expect(repository.getFileCallCount, 2);
    expect(
      find.byKey(const ValueKey('original-report-image-viewer')),
      findsOneWidget,
    );
  });
}

ReportFileResponse _png() => ReportFileResponse(
  bytes: Uint8List.fromList(_transparentPng),
  contentType: 'image/png',
);

Widget _app(_FileRepository repository, {Locale? locale}) {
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
    child: MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: const ReportFileViewerPage(reportId: 'rep-1'),
    ),
  );
}

class _FileRepository implements ReportsRepository {
  _FileRepository({this.file, this.error, this.pending, this.fileAfterRetry});

  final ReportFileResponse? file;
  final Object? error;
  final Completer<ReportFileResponse>? pending;
  final ReportFileResponse? fileAfterRetry;
  int getFileCallCount = 0;
  int getReportCallCount = 0;
  int retryCallCount = 0;

  @override
  Future<ReportFileResponse> getReportFile(String reportId) async {
    getFileCallCount += 1;
    if (getFileCallCount > 1 && fileAfterRetry != null) return fileAfterRetry!;
    if (pending != null) return pending!.future;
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
