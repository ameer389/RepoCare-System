import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/reports/data/datasources/reports_remote_datasource.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/repositories/reports_repository.dart';
import 'package:mobile/features/reports/presentation/controllers/reports_controller.dart';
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

class _FakeReportsRemoteDatasource implements ReportsRemoteDatasource {
  _FakeReportsRemoteDatasource(this.response);

  final GetMedicalReportsResponse response;
  int callCount = 0;

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    callCount += 1;
    return response;
  }
}

class _CompleterReportsRepository implements ReportsRepository {
  _CompleterReportsRepository(this.completer);

  final Completer<GetMedicalReportsResponse> completer;

  @override
  Future<GetMedicalReportsResponse> getReports() {
    return completer.future;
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
}
