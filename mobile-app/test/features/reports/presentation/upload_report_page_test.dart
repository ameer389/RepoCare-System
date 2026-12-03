import 'dart:async';
import 'dart:typed_data';
import 'package:dio/dio.dart';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_quick_actions.dart';
import 'package:mobile/features/meal_analysis/presentation/providers/meal_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/features/reports/data/models/get_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/models/report_file_response.dart';
import 'package:mobile/features/reports/data/models/report_insight_response.dart';
import 'package:mobile/features/reports/data/models/retry_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_request.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_response.dart';
import 'package:mobile/features/reports/data/repositories/reports_repository.dart';
import 'package:mobile/features/reports/presentation/pages/reports_page.dart';
import 'package:mobile/features/reports/presentation/pages/upload_report_page.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/features/reports/presentation/services/report_file_picker.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('report name is limited and PDF guidance is accurate', (
    tester,
  ) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(_uploadApp());
    await tester.pumpAndSettle();
    expect(
      find.textContaining('PDFs are processed up to 20 pages'),
      findsOneWidget,
    );
    final field = tester.widget<TextField>(
      find.byKey(const ValueKey('report-name-field')),
    );
    expect(field.maxLength, 100);
  });

  testWidgets('422 reportName error retains selected file and input', (
    tester,
  ) async {
    await _setUploadSurface(tester);
    final options = RequestOptions(path: '/reports');
    final repository = _FakeReportsRepository(
      uploadError: DioException(
        requestOptions: options,
        response: Response(
          requestOptions: options,
          statusCode: 422,
          data: {
            'errors': [
              {'field': 'reportName', 'message': 'too long'},
            ],
          },
        ),
      ),
    );
    await tester.pumpWidget(
      _uploadApp(
        repository: repository,
        picker: _FakeReportFilePicker(_file()),
        initialReportDate: DateTime(2026, 9, 16),
      ),
    );
    await tester.pumpAndSettle();
    await _selectFileAndType(tester);
    await tester.enterText(
      find.byKey(const ValueKey('report-name-field')),
      'My report',
    );
    await _tapSubmit(tester);
    await tester.pumpAndSettle();
    expect(
      find.text('Report name must be 100 characters or fewer.'),
      findsOneWidget,
    );
    expect(find.text('report.pdf'), findsOneWidget);
    expect(find.text('My report'), findsOneWidget);
  });
  testWidgets('Reports Upload button opens /reports/upload', (tester) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(
      _routerApp(
        initialLocation: AppRoutes.reports,
        repository: _FakeReportsRepository(reports: const []),
        picker: _FakeReportFilePicker(_file()),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('reports-upload-button')));
    await tester.pumpAndSettle();

    expect(find.byType(UploadReportPage), findsOneWidget);
    expect(find.text('Choose PDF or image'), findsOneWidget);
  });

  testWidgets('Dashboard Upload quick action opens same upload page', (
    tester,
  ) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(
      _quickActionApp(
        repository: _FakeReportsRepository(),
        picker: _FakeReportFilePicker(_file()),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Upload a report'));
    await tester.pumpAndSettle();

    expect(find.byType(UploadReportPage), findsOneWidget);
    expect(find.text('Choose PDF or image'), findsOneWidget);
  });

  testWidgets('file selection state displays selected file', (tester) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(_uploadApp(picker: _FakeReportFilePicker(_file())));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('upload-file-area')));
    await tester.pumpAndSettle();

    expect(find.text('report.pdf'), findsOneWidget);
    expect(find.text('Change file'), findsOneWidget);
    expect(find.text('Remove file'), findsOneWidget);
  });

  testWidgets('unsupported extension validation works', (tester) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(
      _uploadApp(picker: _FakeReportFilePicker(_file(name: 'bad.exe'))),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('upload-file-area')));
    await tester.pumpAndSettle();

    expect(
      find.text('Please select a PDF, JPG, JPEG, or PNG file.'),
      findsOneWidget,
    );
  });

  testWidgets('report type can be selected and only one remains selected', (
    tester,
  ) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(_uploadApp());
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('report-type-CBC')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('report-type-LFT')));
    await tester.pumpAndSettle();

    final cbc = tester.widget<ChoiceChip>(
      find.byKey(const ValueKey('report-type-CBC')),
    );
    final lft = tester.widget<ChoiceChip>(
      find.byKey(const ValueKey('report-type-LFT')),
    );

    expect(cbc.selected, isFalse);
    expect(lft.selected, isTrue);
  });

  testWidgets('date field opens date picker and uses selected date', (
    tester,
  ) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(_uploadApp());
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('report-date-field')));
    await tester.pumpAndSettle();

    expect(find.byType(DatePickerDialog), findsOneWidget);

    await tester.tap(find.text('OK'));
    await tester.pumpAndSettle();

    expect(find.text('Sep 16, 2026'), findsOneWidget);
  });

  testWidgets('future date is rejected', (tester) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(
      _uploadApp(
        picker: _FakeReportFilePicker(_file()),
        initialReportDate: DateTime(2026, 9, 17),
      ),
    );
    await tester.pumpAndSettle();

    await _selectFileAndType(tester);
    await _tapSubmit(tester);
    await tester.pumpAndSettle();

    expect(find.text('Future dates are not allowed.'), findsOneWidget);
  });

  testWidgets('report name may remain empty and valid submit uploads', (
    tester,
  ) async {
    await _setUploadSurface(tester);
    final repository = _FakeReportsRepository();
    await tester.pumpWidget(
      _uploadApp(
        repository: repository,
        picker: _FakeReportFilePicker(_file()),
        initialReportDate: DateTime(2026, 9, 16),
      ),
    );
    await tester.pumpAndSettle();

    await _selectFileAndType(tester);
    await _tapSubmit(tester);
    await tester.pumpAndSettle();

    expect(repository.uploadCallCount, 1);
    expect(repository.lastUploadRequest?.reportType, 'CBC');
    expect(repository.lastUploadRequest?.reportDate, '2026-09-16');
    expect(repository.lastUploadRequest?.reportName, '');
  });

  testWidgets('missing file validation works', (tester) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(
      _uploadApp(initialReportDate: DateTime(2026, 9, 16)),
    );
    await tester.pumpAndSettle();

    await _tapSubmit(tester);
    await tester.pumpAndSettle();

    expect(find.text('Please select a supported file.'), findsOneWidget);
  });

  testWidgets('missing type validation works', (tester) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(
      _uploadApp(
        picker: _FakeReportFilePicker(_file()),
        initialReportDate: DateTime(2026, 9, 16),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('upload-file-area')));
    await tester.pumpAndSettle();
    await _tapSubmit(tester);
    await tester.pumpAndSettle();

    expect(find.text('Please select a report type.'), findsOneWidget);
  });

  testWidgets('missing date validation works', (tester) async {
    await _setUploadSurface(tester);
    await tester.pumpWidget(_uploadApp(picker: _FakeReportFilePicker(_file())));
    await tester.pumpAndSettle();

    await _selectFileAndType(tester);
    await _tapSubmit(tester);
    await tester.pumpAndSettle();

    expect(find.text('Please select a report date.'), findsOneWidget);
  });

  testWidgets('successful upload refreshes reports and returns to Reports', (
    tester,
  ) async {
    await _setUploadSurface(tester);
    final repository = _FakeReportsRepository(
      reports: [
        _report(
          reportId: 'rep-uploaded',
          reportName: 'CBC - 2026-09-16',
          status: 'PROCESSING',
        ),
      ],
    );
    await tester.pumpWidget(
      _routerApp(
        initialLocation: AppRoutes.reportsUpload,
        repository: repository,
        picker: _FakeReportFilePicker(_file()),
        uploadInitialDate: DateTime(2026, 9, 16),
      ),
    );
    await tester.pumpAndSettle();

    await _selectFileAndType(tester);
    await _tapSubmit(tester);
    await tester.pumpAndSettle();

    expect(repository.uploadCallCount, 1);
    expect(repository.getReportsCallCount, greaterThanOrEqualTo(1));
    expect(find.byType(ReportsPage), findsOneWidget);
    expect(find.text('Processing'), findsOneWidget);
  });

  testWidgets('upload failure remains on screen', (tester) async {
    await _setUploadSurface(tester);
    final repository = _FakeReportsRepository(failUpload: true);
    await tester.pumpWidget(
      _uploadApp(
        repository: repository,
        picker: _FakeReportFilePicker(_file()),
        initialReportDate: DateTime(2026, 9, 16),
      ),
    );
    await tester.pumpAndSettle();

    await _selectFileAndType(tester);
    await _tapSubmit(tester);
    await tester.pumpAndSettle();

    expect(find.byType(UploadReportPage), findsOneWidget);
    expect(find.text('Unable to upload report. Try again.'), findsOneWidget);
  });

  testWidgets('loading prevents double submission', (tester) async {
    await _setUploadSurface(tester);
    final repository = _FakeReportsRepository(holdUploadOpen: true);
    await tester.pumpWidget(
      _uploadApp(
        repository: repository,
        picker: _FakeReportFilePicker(_file()),
        initialReportDate: DateTime(2026, 9, 16),
      ),
    );
    await tester.pumpAndSettle();

    await _selectFileAndType(tester);
    await _tapSubmit(tester);
    await tester.pump();
    await tester.tap(
      find.byKey(const ValueKey('submit-upload-report-button')),
      warnIfMissed: false,
    );
    await tester.pump();

    expect(repository.uploadCallCount, 1);

    repository.completeHeldUpload();
  });
}

Future<void> _setUploadSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 1200);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Future<void> _selectFileAndType(WidgetTester tester) async {
  await tester.tap(find.byKey(const ValueKey('upload-file-area')));
  await tester.pumpAndSettle();
  await tester.tap(find.byKey(const ValueKey('report-type-CBC')));
  await tester.pumpAndSettle();
}

Future<void> _tapSubmit(WidgetTester tester) async {
  await tester.drag(find.byType(ListView), const Offset(0, -700));
  await tester.pumpAndSettle();
  await tester.tap(find.byKey(const ValueKey('submit-upload-report-button')));
}

Widget _uploadApp({
  ReportsRepository? repository,
  ReportFilePicker? picker,
  DateTime? initialReportDate,
}) {
  final router = GoRouter(
    initialLocation: AppRoutes.reportsUpload,
    routes: [
      GoRoute(path: AppRoutes.dashboard, builder: (_, _) => const Text('Home')),
      GoRoute(
        path: AppRoutes.reports,
        builder: (_, _) => const Text('Reports destination'),
      ),
      GoRoute(
        path: AppRoutes.reportsUpload,
        builder: (_, _) =>
            UploadReportPage(initialReportDate: initialReportDate),
      ),
    ],
  );

  return _testProviderScope(
    repository: repository ?? _FakeReportsRepository(),
    picker: picker ?? _FakeReportFilePicker(null),
    child: MaterialApp.router(
      routerConfig: router,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

Widget _testProviderScope({
  required Widget child,
  required ReportsRepository repository,
  required ReportFilePicker picker,
  bool signedOutMeals = false,
}) {
  return ProviderScope(
    overrides: [
      if (signedOutMeals) mealUserIdProvider.overrideWith((ref) => null),
      reportsRepositoryProvider.overrideWith((ref) => repository),
      reportFilePickerProvider.overrideWith((ref) => picker),
      currentDateProvider.overrideWith((ref) => DateTime(2026, 9, 16)),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: child,
  );
}

Widget _routerApp({
  required String initialLocation,
  required ReportsRepository repository,
  required ReportFilePicker picker,
  DateTime? uploadInitialDate,
}) {
  final router = GoRouter(
    initialLocation: initialLocation,
    routes: [
      GoRoute(path: AppRoutes.dashboard, builder: (_, _) => const Text('Home')),
      GoRoute(path: AppRoutes.reports, builder: (_, _) => const ReportsPage()),
      GoRoute(
        path: AppRoutes.reportsUpload,
        builder: (_, _) =>
            UploadReportPage(initialReportDate: uploadInitialDate),
      ),
    ],
  );

  return _testProviderScope(
    repository: repository,
    picker: picker,
    child: MaterialApp.router(
      routerConfig: router,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

Widget _quickActionApp({
  required ReportsRepository repository,
  required ReportFilePicker picker,
}) {
  final router = GoRouter(
    initialLocation: AppRoutes.dashboard,
    routes: [
      GoRoute(
        path: AppRoutes.dashboard,
        builder: (_, _) => const Scaffold(body: DashboardQuickActions()),
      ),
      GoRoute(
        path: AppRoutes.reportsUpload,
        builder: (_, _) => const UploadReportPage(),
      ),
    ],
  );

  return _testProviderScope(
    repository: repository,
    picker: picker,
    signedOutMeals: true,
    child: MaterialApp.router(
      routerConfig: router,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

PickedReportFile _file({String name = 'report.pdf'}) {
  final extension = name.split('.').last;
  return PickedReportFile(
    name: name,
    extension: extension,
    bytes: Uint8List.fromList([0x25, 0x50, 0x44, 0x46, 0x2d]),
  );
}

MedicalReportSummary _report({
  required String reportId,
  required String reportName,
  required String status,
}) {
  return MedicalReportSummary(
    reportId: reportId,
    reportName: reportName,
    reportType: 'CBC',
    detectedReportTypes: const [],
    status: status,
    reportDate: '2026-09-16',
    uploadedAt: '2026-09-16T12:00:00Z',
  );
}

class _FakeReportFilePicker implements ReportFilePicker {
  const _FakeReportFilePicker(this.file);

  final PickedReportFile? file;

  @override
  Future<PickedReportFile?> pickReportFile() async {
    return file;
  }
}

class _FakeReportsRepository implements ReportsRepository {
  _FakeReportsRepository({
    this.reports = const [],
    this.failUpload = false,
    this.holdUploadOpen = false,
    this.uploadError,
  });

  final List<MedicalReportSummary> reports;
  final bool failUpload;
  final bool holdUploadOpen;
  final Object? uploadError;
  final Completer<UploadMedicalReportResponse> heldUpload = Completer();
  int uploadCallCount = 0;
  int getReportsCallCount = 0;
  UploadMedicalReportRequest? lastUploadRequest;

  void completeHeldUpload() {
    if (!heldUpload.isCompleted) {
      heldUpload.complete(
        const UploadMedicalReportResponse(
          reportId: 'rep-uploaded',
          status: 'PROCESSING',
        ),
      );
    }
  }

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    getReportsCallCount += 1;
    return GetMedicalReportsResponse(reports: reports);
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<RetryMedicalReportResponse> retryReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<void> deleteReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<ReportFileResponse> getReportFile(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<UploadMedicalReportResponse> uploadReport(
    UploadMedicalReportRequest request,
  ) async {
    uploadCallCount += 1;
    lastUploadRequest = request;

    if (failUpload) {
      throw Exception('upload failed');
    }
    if (uploadError != null) throw uploadError!;
    if (holdUploadOpen) {
      return heldUpload.future;
    }

    return const UploadMedicalReportResponse(
      reportId: 'rep-uploaded',
      status: 'PROCESSING',
    );
  }
}
