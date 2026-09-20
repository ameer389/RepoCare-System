import 'dart:async';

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
import 'package:mobile/features/reports/presentation/controllers/reports_controller.dart';
import 'package:mobile/features/reports/presentation/controllers/upload_report_controller.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';

void main() {
  test('repository delegates getReports to remote datasource', () async {
    final remote = _FakeReportsRemoteDatasource(_response([_report()]));
    final repository = ReportsRepository(remote);

    final response = await repository.getReports();

    expect(remote.callCount, 1);
    expect(response.reports.single.reportId, 'rep-1');
  });

  test('controller goes loading to success', () async {
    final completer = Completer<GetMedicalReportsResponse>();
    final container = _container(_CompleterReportsRepository(completer));
    addTearDown(container.dispose);
    final states = <AsyncValue<ReportsState>>[];
    container.listen(
      reportsControllerProvider,
      (_, next) => states.add(next),
      fireImmediately: true,
    );

    expect(states.last.isLoading, isTrue);

    completer.complete(_response([_report()]));
    final state = await container.read(reportsControllerProvider.future);

    expect(state.reports, hasLength(1));
    expect(states.any((value) => value.isLoading), isTrue);
    expect(states.last.requireValue.reports.single.reportName, 'CBC report');
  });

  test('controller goes loading to empty', () async {
    final completer = Completer<GetMedicalReportsResponse>();
    final container = _container(_CompleterReportsRepository(completer));
    addTearDown(container.dispose);
    final states = <AsyncValue<ReportsState>>[];
    container.listen(
      reportsControllerProvider,
      (_, next) => states.add(next),
      fireImmediately: true,
    );

    completer.complete(_response(const []));
    final state = await container.read(reportsControllerProvider.future);

    expect(state.isEmpty, isTrue);
    expect(states.any((value) => value.isLoading), isTrue);
    expect(states.last.requireValue.reports, isEmpty);
  });

  test('controller goes loading to failure', () async {
    final completer = Completer<GetMedicalReportsResponse>();
    final container = _container(_CompleterReportsRepository(completer));
    addTearDown(container.dispose);
    final states = <AsyncValue<ReportsState>>[];
    container.listen(
      reportsControllerProvider,
      (_, next) => states.add(next),
      fireImmediately: true,
    );

    completer.completeError(Exception('failed'));
    container.read(reportsControllerProvider);
    await container.pump();

    expect(states.any((value) => value.isLoading), isTrue);
    expect(container.read(reportsControllerProvider).hasError, isTrue);
  });

  test('retry refetches reports', () async {
    final repository = _QueueReportsRepository([
      Exception('first failed'),
      _response([_report(reportId: 'rep-2', reportName: 'LFT report')]),
    ]);
    final container = _container(repository);
    addTearDown(container.dispose);

    container.read(reportsControllerProvider);
    await container.pump();
    expect(container.read(reportsControllerProvider).hasError, isTrue);

    await container.read(reportsControllerProvider.notifier).retry();

    final state = container.read(reportsControllerProvider).requireValue;
    expect(repository.callCount, 2);
    expect(state.reports.single.reportId, 'rep-2');
    expect(state.reports.single.reportName, 'LFT report');
  });

  test('upload controller goes idle to submitting to success', () async {
    final repository = _UploadReportsRepository();
    final container = _container(repository);
    addTearDown(container.dispose);

    expect(
      container.read(uploadReportControllerProvider).status,
      UploadReportSubmissionStatus.idle,
    );

    final submitFuture = container
        .read(uploadReportControllerProvider.notifier)
        .submit(_uploadRequest());

    expect(
      container.read(uploadReportControllerProvider).status,
      UploadReportSubmissionStatus.submitting,
    );

    repository.completeUpload();
    final response = await submitFuture;

    expect(response?.reportId, 'rep-uploaded');
    expect(
      container.read(uploadReportControllerProvider).status,
      UploadReportSubmissionStatus.success,
    );
  });

  test('upload controller goes idle to submitting to failure', () async {
    final repository = _UploadReportsRepository();
    final container = _container(repository);
    addTearDown(container.dispose);

    final submitFuture = container
        .read(uploadReportControllerProvider.notifier)
        .submit(_uploadRequest());

    expect(
      container.read(uploadReportControllerProvider).status,
      UploadReportSubmissionStatus.submitting,
    );

    repository.failUpload();
    final response = await submitFuture;

    expect(response, isNull);
    expect(
      container.read(uploadReportControllerProvider).status,
      UploadReportSubmissionStatus.failure,
    );
  });

  test('upload controller prevents duplicate submission', () async {
    final repository = _UploadReportsRepository();
    final container = _container(repository);
    addTearDown(container.dispose);

    final firstSubmit = container
        .read(uploadReportControllerProvider.notifier)
        .submit(_uploadRequest());
    final secondSubmit = await container
        .read(uploadReportControllerProvider.notifier)
        .submit(_uploadRequest());

    expect(secondSubmit, isNull);
    expect(repository.uploadCallCount, 1);

    repository.completeUpload();
    await firstSubmit;
  });
}

ProviderContainer _container(ReportsRepository repository) {
  return ProviderContainer(
    overrides: [reportsRepositoryProvider.overrideWith((ref) => repository)],
  );
}

GetMedicalReportsResponse _response(List<MedicalReportSummary> reports) {
  return GetMedicalReportsResponse(reports: reports);
}

MedicalReportSummary _report({
  String reportId = 'rep-1',
  String reportName = 'CBC report',
}) {
  return MedicalReportSummary(
    reportId: reportId,
    reportName: reportName,
    reportType: 'CBC',
    detectedReportTypes: const ['CBC'],
    status: 'COMPLETED',
    reportDate: '2026-09-28',
    uploadedAt: '2026-09-28T12:00:00Z',
  );
}

UploadMedicalReportRequest _uploadRequest() {
  return const UploadMedicalReportRequest(
    file: MedicalReportUploadFile(fileName: 'report.pdf', bytes: [1, 2, 3]),
    reportType: 'CBC',
    reportDate: '2026-09-16',
  );
}

class _FakeReportsRemoteDatasource implements ReportsRemoteDatasource {
  _FakeReportsRemoteDatasource(this.response);

  final GetMedicalReportsResponse response;
  int callCount = 0;

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    callCount += 1;
    return response;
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
  ) {
    throw UnimplementedError();
  }
}

class _CompleterReportsRepository implements ReportsRepository {
  _CompleterReportsRepository(this.completer);

  final Completer<GetMedicalReportsResponse> completer;

  @override
  Future<GetMedicalReportsResponse> getReports() {
    return completer.future;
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
  ) {
    throw UnimplementedError();
  }
}

class _QueueReportsRepository implements ReportsRepository {
  _QueueReportsRepository(this.results);

  final List<Object> results;
  int callCount = 0;

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    final result = results[callCount];
    callCount += 1;

    if (result is Exception) {
      throw result;
    }

    return result as GetMedicalReportsResponse;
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
  ) {
    throw UnimplementedError();
  }
}

class _UploadReportsRepository implements ReportsRepository {
  final Completer<UploadMedicalReportResponse> uploadCompleter = Completer();
  int uploadCallCount = 0;

  void completeUpload() {
    uploadCompleter.complete(
      const UploadMedicalReportResponse(
        reportId: 'rep-uploaded',
        status: 'PROCESSING',
      ),
    );
  }

  void failUpload() {
    uploadCompleter.completeError(Exception('upload failed'));
  }

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    return const GetMedicalReportsResponse();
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
  ) {
    uploadCallCount += 1;
    return uploadCompleter.future;
  }
}
