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
import 'package:mobile/features/reports/presentation/controllers/report_details_controller.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/features/reports/presentation/services/report_polling_scheduler.dart';

void main() {
  test('details loading resolves to completed', () async {
    final repository = _DetailsRepository(reportResults: [_report()]);
    final container = _container(repository);
    addTearDown(container.dispose);
    _watchDetails(container);

    final state = await container.read(
      reportDetailsControllerProvider('rep-1').future,
    );

    expect(state.report.status, 'COMPLETED');
    expect(state.report.biomarkers.single.code, 'HGB');
  });

  test('details loading resolves to processing and starts polling', () async {
    final scheduler = _ManualPollingScheduler();
    final repository = _DetailsRepository(
      reportResults: [_report(status: 'PROCESSING', biomarkers: const [])],
    );
    final container = _container(repository, scheduler: scheduler);
    addTearDown(container.dispose);
    _watchDetails(container);

    final state = await container.read(
      reportDetailsControllerProvider('rep-1').future,
    );

    expect(state.report.status, 'PROCESSING');
    expect(scheduler.startCount, 1);
    expect(scheduler.handle?.isCanceled, isFalse);
  });

  test('processing polling continues while PROCESSING', () async {
    final scheduler = _ManualPollingScheduler();
    final repository = _DetailsRepository(
      reportResults: [
        _report(status: 'PROCESSING', biomarkers: const []),
        _report(status: 'PROCESSING', biomarkers: const []),
      ],
    );
    final container = _container(repository, scheduler: scheduler);
    addTearDown(container.dispose);
    _watchDetails(container);
    await container.read(reportDetailsControllerProvider('rep-1').future);

    await scheduler.tick();

    expect(repository.getReportCallCount, 2);
    expect(scheduler.handle?.isCanceled, isFalse);
  });

  test('polling stops on terminal statuses', () async {
    for (final status in ['COMPLETED', 'FAILED', 'UNSUPPORTED']) {
      final scheduler = _ManualPollingScheduler();
      final repository = _DetailsRepository(
        reportResults: [
          _report(status: 'PROCESSING', biomarkers: const []),
          _report(status: status, biomarkers: const []),
        ],
      );
      final container = _container(repository, scheduler: scheduler);
      addTearDown(container.dispose);
      _watchDetails(container);
      await container.read(reportDetailsControllerProvider('rep-1').future);

      await scheduler.tick();

      expect(
        scheduler.handle?.isCanceled,
        isTrue,
        reason: 'Expected polling to stop on $status',
      );
    }
  });

  test('polling stops when provider is disposed', () async {
    final scheduler = _ManualPollingScheduler();
    final repository = _DetailsRepository(
      reportResults: [_report(status: 'PROCESSING', biomarkers: const [])],
    );
    final container = _container(repository, scheduler: scheduler);
    container.listen(
      reportDetailsControllerProvider('rep-1'),
      (_, _) {},
      fireImmediately: true,
    );
    await container.read(reportDetailsControllerProvider('rep-1').future);

    container.dispose();

    expect(scheduler.handle?.isCanceled, isTrue);
  });

  test('polling does not create overlapping requests', () async {
    final scheduler = _ManualPollingScheduler();
    final pendingPoll = Completer<GetMedicalReportResponse>();
    final repository = _DetailsRepository(
      reportResults: [
        _report(status: 'PROCESSING', biomarkers: const []),
        pendingPoll.future,
        _report(status: 'COMPLETED'),
      ],
    );
    final container = _container(repository, scheduler: scheduler);
    addTearDown(container.dispose);
    _watchDetails(container);
    await container.read(reportDetailsControllerProvider('rep-1').future);

    final firstPoll = scheduler.tick();
    final secondPoll = scheduler.tick();
    await secondPoll;

    expect(repository.getReportCallCount, 2);

    pendingPoll.complete(_report(status: 'COMPLETED'));
    await firstPoll;
  });

  test('report error state is exposed', () async {
    final repository = _DetailsRepository(reportResults: [Exception('failed')]);
    final container = _container(repository);
    addTearDown(container.dispose);
    _watchDetails(container);

    container.read(reportDetailsControllerProvider('rep-1'));
    await container.pump();

    expect(
      container.read(reportDetailsControllerProvider('rep-1')).hasError,
      isTrue,
    );
  });

  test('report fails first, automatic retry succeeds, insight loads', () async {
    final repository = _DetailsRepository(
      reportResults: [Exception('network'), _report()],
      insightResult: _insight(),
    );
    final container = ProviderContainer(
      overrides: [reportsRepositoryProvider.overrideWith((ref) => repository)],
      retry: (count, error) =>
          count < 3 ? const Duration(milliseconds: 1) : null,
    );
    addTearDown(container.dispose);
    _watchDetails(container);

    container.read(reportDetailsControllerProvider('rep-1'));
    await container.pump();
    expect(
      container.read(reportDetailsControllerProvider('rep-1')).hasError,
      isTrue,
    );

    await Future<void>.delayed(const Duration(milliseconds: 20));
    await _settleInsight(container);

    final state = container
        .read(reportDetailsControllerProvider('rep-1'))
        .requireValue;
    expect(repository.getReportCallCount, 2);
    expect(repository.getInsightCallCount, 1);
    expect(state.insightStatus, ReportInsightStatus.available);
    expect(state.insight?.summary, 'Backend summary.');
  });

  test('insight success updates insight state', () async {
    final repository = _DetailsRepository(
      reportResults: [_report()],
      insightResult: _insight(),
    );
    final container = _container(repository);
    addTearDown(container.dispose);
    _watchDetails(container);
    await container.read(reportDetailsControllerProvider('rep-1').future);
    await _settleInsight(container);

    final state = container
        .read(reportDetailsControllerProvider('rep-1'))
        .requireValue;

    expect(state.insightStatus, ReportInsightStatus.available);
    expect(state.insight?.summary, 'Backend summary.');
  });

  test('insight 404 unavailable does not fail report details', () async {
    final repository = _DetailsRepository(
      reportResults: [_report()],
      insightResult: const ReportInsightUnavailableException(),
    );
    final container = _container(repository);
    addTearDown(container.dispose);
    _watchDetails(container);
    await container.read(reportDetailsControllerProvider('rep-1').future);
    await _settleInsight(container);

    final state = container
        .read(reportDetailsControllerProvider('rep-1'))
        .requireValue;

    expect(state.report.reportId, 'rep-1');
    expect(state.insightStatus, ReportInsightStatus.unavailable);
  });

  test('insight failure does not destroy report details', () async {
    final repository = _DetailsRepository(
      reportResults: [_report()],
      insightResult: Exception('insight failed'),
    );
    final container = _container(repository);
    addTearDown(container.dispose);
    _watchDetails(container);
    await container.read(reportDetailsControllerProvider('rep-1').future);
    await _settleInsight(container);

    final state = container
        .read(reportDetailsControllerProvider('rep-1'))
        .requireValue;

    expect(state.report.reportId, 'rep-1');
    expect(state.insightStatus, ReportInsightStatus.failure);
  });

  test('retry failed report posts retry and resumes polling', () async {
    final scheduler = _ManualPollingScheduler();
    final repository = _DetailsRepository(
      reportResults: [
        _report(status: 'FAILED', biomarkers: const []),
        _report(status: 'PROCESSING', biomarkers: const []),
      ],
    );
    final container = _container(repository, scheduler: scheduler);
    addTearDown(container.dispose);
    _watchDetails(container);
    await container.read(reportDetailsControllerProvider('rep-1').future);

    final result = await container
        .read(reportDetailsControllerProvider('rep-1').notifier)
        .retryProcessing();
    await container.pump();

    final state = container
        .read(reportDetailsControllerProvider('rep-1'))
        .requireValue;
    expect(result, ReportActionResult.success);
    expect(repository.retryCallCount, 1);
    expect(repository.getReportCallCount, greaterThanOrEqualTo(2));
    expect(state.report.status, 'PROCESSING');
    expect(scheduler.startCount, 1);
    expect(scheduler.handle?.isCanceled, isFalse);
  });

  test('duplicate retry submission is prevented', () async {
    final retryCompleter = Completer<RetryMedicalReportResponse>();
    final repository = _DetailsRepository(
      reportResults: [
        _report(status: 'FAILED', biomarkers: const []),
        _report(status: 'PROCESSING', biomarkers: const []),
      ],
      retryResult: retryCompleter.future,
    );
    final container = _container(repository);
    addTearDown(container.dispose);
    _watchDetails(container);
    await container.read(reportDetailsControllerProvider('rep-1').future);

    final notifier = container.read(
      reportDetailsControllerProvider('rep-1').notifier,
    );
    final first = notifier.retryProcessing();
    final second = await notifier.retryProcessing();

    expect(second, ReportActionResult.failure);
    expect(repository.retryCallCount, 1);

    retryCompleter.complete(
      const RetryMedicalReportResponse(reportId: 'rep-1', status: 'PROCESSING'),
    );
    await first;
  });

  test('retry failure leaves failed state', () async {
    final repository = _DetailsRepository(
      reportResults: [_report(status: 'FAILED', biomarkers: const [])],
      retryResult: Exception('retry failed'),
    );
    final container = _container(repository);
    addTearDown(container.dispose);
    _watchDetails(container);
    await container.read(reportDetailsControllerProvider('rep-1').future);

    final result = await container
        .read(reportDetailsControllerProvider('rep-1').notifier)
        .retryProcessing();

    final state = container
        .read(reportDetailsControllerProvider('rep-1'))
        .requireValue;
    expect(result, ReportActionResult.failure);
    expect(state.report.status, 'FAILED');
    expect(state.isRetrying, isFalse);
  });

  test('delete report stops polling', () async {
    final scheduler = _ManualPollingScheduler();
    final repository = _DetailsRepository(
      reportResults: [_report(status: 'PROCESSING', biomarkers: const [])],
    );
    final container = _container(repository, scheduler: scheduler);
    addTearDown(container.dispose);
    _watchDetails(container);
    await container.read(reportDetailsControllerProvider('rep-1').future);

    final result = await container
        .read(reportDetailsControllerProvider('rep-1').notifier)
        .deleteReport();

    expect(result, ReportActionResult.success);
    expect(repository.deleteCallCount, 1);
    expect(scheduler.handle?.isCanceled, isTrue);
  });

  test('polling pauses when the page is left and resumes when it is opened '
      'again, from the cached state', () async {
    final scheduler = _ManualPollingScheduler();
    final repository = _DetailsRepository(
      reportResults: [
        _report(status: 'PROCESSING', biomarkers: const []),
        _report(status: 'PROCESSING', biomarkers: const []),
      ],
    );
    final container = _container(repository, scheduler: scheduler);
    addTearDown(container.dispose);
    final page = container.listen(
      reportDetailsControllerProvider('rep-1'),
      (_, _) {},
    );
    await container.read(reportDetailsControllerProvider('rep-1').future);
    expect(scheduler.startCount, 1);

    page.close();
    await container.pump();

    // Kept in memory, but nothing polls in the background.
    expect(container.exists(reportDetailsControllerProvider('rep-1')), isTrue);
    expect(scheduler.handle?.isCanceled, isTrue);
    await scheduler.tick();
    expect(repository.getReportCallCount, 1);

    _watchDetails(container);
    await container.pump();

    expect(
      container.read(reportDetailsControllerProvider('rep-1')).value?.report,
      isNotNull,
    );
    expect(repository.getReportCallCount, 1);
    expect(scheduler.startCount, 2);
    expect(scheduler.handle?.isCanceled, isFalse);
    await scheduler.tick();
    expect(repository.getReportCallCount, 2);
  });

  test('a background refresh keeps the insight on screen, and a failed one '
      'keeps the report', () async {
    final repository = _DetailsRepository(
      reportResults: [_report(), _report(), Exception('offline')],
      insightResult: _insight(),
    );
    final container = _container(repository);
    addTearDown(container.dispose);
    _watchDetails(container);
    await container.read(reportDetailsControllerProvider('rep-1').future);
    await _settleInsight(container);
    final notifier = container.read(
      reportDetailsControllerProvider('rep-1').notifier,
    );
    ReportDetailsState current() =>
        container.read(reportDetailsControllerProvider('rep-1')).requireValue;
    expect(current().insightStatus, ReportInsightStatus.available);

    await notifier.refresh();
    expect(current().insightStatus, ReportInsightStatus.available);
    expect(current().insight, isNotNull);
    await _settleInsight(container);
    expect(repository.getInsightCallCount, 2);

    await notifier.refresh();
    expect(repository.getReportCallCount, 3);
    final state = container.read(reportDetailsControllerProvider('rep-1'));
    expect(state.hasError, isFalse);
    expect(state.requireValue.report.status, 'COMPLETED');
    expect(current().insightStatus, ReportInsightStatus.available);
  });

  test('a deleted report is not kept in memory', () async {
    final repository = _DetailsRepository(reportResults: [_report()]);
    final container = _container(repository);
    addTearDown(container.dispose);
    final page = container.listen(
      reportDetailsControllerProvider('rep-1'),
      (_, _) {},
    );
    await container.read(reportDetailsControllerProvider('rep-1').future);

    await container
        .read(reportDetailsControllerProvider('rep-1').notifier)
        .deleteReport();
    page.close();
    await container.pump();

    expect(container.exists(reportDetailsControllerProvider('rep-1')), isFalse);
  });
}

ProviderContainer _container(
  ReportsRepository repository, {
  _ManualPollingScheduler? scheduler,
}) {
  return ProviderContainer(
    overrides: [
      reportsRepositoryProvider.overrideWith((ref) => repository),
      if (scheduler != null)
        reportPollingSchedulerProvider.overrideWith((ref) => scheduler),
      reportPollingIntervalProvider.overrideWith(
        (ref) => const Duration(milliseconds: 1),
      ),
    ],
  );
}

ProviderSubscription<AsyncValue<ReportDetailsState>> _watchDetails(
  ProviderContainer container,
) {
  final subscription = container.listen(
    reportDetailsControllerProvider('rep-1'),
    (_, _) {},
    fireImmediately: true,
  );
  addTearDown(subscription.close);
  return subscription;
}

Future<void> _settleInsight(ProviderContainer container) async {
  await Future<void>.delayed(Duration.zero);
  await container.pump();
}

GetMedicalReportResponse _report({
  String status = 'COMPLETED',
  List<dynamic>? biomarkers,
}) {
  final biomarkerJson = biomarkers ?? [_biomarkerJson()];

  return GetMedicalReportResponse.fromJson({
    'reportId': 'rep-1',
    'reportName': 'Annual CBC',
    'reportType': 'CBC',
    'detectedReportTypes': ['CBC'],
    'status': status,
    'reportDate': '2026-09-16',
    'uploadedAt': '2026-09-16T12:00:00Z',
    'processedAt': status == 'COMPLETED' ? '2026-09-16T12:01:00Z' : null,
    'biomarkers': biomarkerJson,
  });
}

Map<String, dynamic> _biomarkerJson() {
  return {
    'code': 'HGB',
    'displayName': 'Hemoglobin',
    'panelType': 'CBC',
    'value': 14.2,
    'valueComparator': 'EQ',
    'unit': 'g/dL',
    'referenceMin': 13.0,
    'referenceMax': 17.0,
    'referenceRule': 'RANGE',
    'flag': 'NORMAL',
    'order': 1,
  };
}

ReportInsightResponse _insight() {
  return ReportInsightResponse.fromJson({
    'insightId': 'insight-1',
    'reportId': 'rep-1',
    'language': 'en',
    'summary': 'Backend summary.',
    'biomarkerExplanations': const [],
    'abnormalFindings': const [],
    'recommendedFollowUp': 'Backend follow-up.',
    'sourceAttribution': 'Source: MedlinePlus.',
    'knowledgeVersion': 'RC_INSIGHTS_V1',
    'generatedAt': '2026-09-16T12:02:00Z',
    'updatedAt': '2026-09-16T12:02:00Z',
  });
}

class _DetailsRepository implements ReportsRepository {
  _DetailsRepository({
    required this.reportResults,
    this.insightResult,
    this.retryResult,
  });

  final List<Object> reportResults;
  final Object? insightResult;
  final Object? retryResult;
  int getReportCallCount = 0;
  int getInsightCallCount = 0;
  int retryCallCount = 0;
  int deleteCallCount = 0;

  @override
  Future<GetMedicalReportsResponse> getReports() {
    throw UnimplementedError();
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) async {
    final result = reportResults[getReportCallCount];
    getReportCallCount += 1;

    if (result is Exception) {
      throw result;
    }
    if (result is Future<GetMedicalReportResponse>) {
      return result;
    }

    return result as GetMedicalReportResponse;
  }

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) async {
    getInsightCallCount += 1;
    final result = insightResult;

    if (result is Exception) {
      throw result;
    }
    if (result is ReportInsightResponse) {
      return result;
    }

    throw const ReportInsightUnavailableException();
  }

  @override
  Future<RetryMedicalReportResponse> retryReport(String reportId) async {
    retryCallCount += 1;
    final result = retryResult;

    if (result is Exception) {
      throw result;
    }
    if (result is Future<RetryMedicalReportResponse>) {
      return result;
    }
    if (result is RetryMedicalReportResponse) {
      return result;
    }

    return RetryMedicalReportResponse(reportId: reportId, status: 'PROCESSING');
  }

  @override
  Future<void> deleteReport(String reportId) async {
    deleteCallCount += 1;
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

class _ManualPollingScheduler implements ReportPollingScheduler {
  int startCount = 0;
  _ManualPollingHandle? handle;
  Future<void> Function()? _onTick;

  @override
  ReportPollingHandle start(Duration interval, Future<void> Function() onTick) {
    startCount += 1;
    _onTick = onTick;
    handle = _ManualPollingHandle();
    return handle!;
  }

  Future<void> tick() {
    final onTick = _onTick;
    if (onTick == null || (handle?.isCanceled ?? true)) {
      return Future<void>.value();
    }

    return onTick();
  }
}

class _ManualPollingHandle implements ReportPollingHandle {
  bool isCanceled = false;

  @override
  void cancel() {
    isCanceled = true;
  }
}
