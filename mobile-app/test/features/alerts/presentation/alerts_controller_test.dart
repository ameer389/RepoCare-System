import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/alerts/data/models/alert_response.dart';
import 'package:mobile/features/alerts/data/models/get_alerts_response.dart';
import 'package:mobile/features/alerts/data/models/update_alert_status_request.dart';
import 'package:mobile/features/alerts/data/repositories/alerts_repository.dart';
import 'package:mobile/features/alerts/presentation/controllers/alerts_controller.dart';
import 'package:mobile/features/alerts/presentation/providers/alerts_providers.dart';

void main() {
  test('controller goes from loading to success', () async {
    final completer = Completer<GetAlertsResponse>();
    final repository = _FakeAlertsRepository(getFuture: completer.future);
    final container = _container(repository);
    addTearDown(container.dispose);

    expect(container.read(alertsControllerProvider).isLoading, isTrue);
    completer.complete(GetAlertsResponse(alerts: [_alert()]));

    final state = await container.read(alertsControllerProvider.future);
    expect(state.alerts.single.alertId, 'alert-1');
  });

  test('controller exposes empty state', () async {
    final repository = _FakeAlertsRepository(
      getFuture: Future.value(const GetAlertsResponse()),
    );
    final container = _container(repository);
    addTearDown(container.dispose);

    final state = await container.read(alertsControllerProvider.future);
    expect(state.isEmpty, isTrue);
  });

  test('controller exposes load error', () async {
    final repository = _FakeAlertsRepository(
      getFuture: Future.error(Exception('failed')),
    );
    final container = _container(repository);
    addTearDown(container.dispose);

    container.read(alertsControllerProvider);
    await container.pump();

    expect(container.read(alertsControllerProvider).hasError, isTrue);
  });

  test(
    'silent refresh preserves existing data until replacement arrives',
    () async {
      final refresh = Completer<GetAlertsResponse>();
      final repository = _QueueAlertsRepository([
        Future.value(GetAlertsResponse(alerts: [_alert()])),
        refresh.future,
      ]);
      final container = _container(repository);
      addTearDown(container.dispose);
      await container.read(alertsControllerProvider.future);

      final refreshFuture = container
          .read(alertsControllerProvider.notifier)
          .refresh();

      final duringRefresh = container.read(alertsControllerProvider);
      expect(duringRefresh.hasValue, isTrue);
      expect(duringRefresh.requireValue.alerts.single.alertId, 'alert-1');

      refresh.complete(GetAlertsResponse(alerts: [_alert(alertId: 'alert-2')]));
      await refreshFuture;
      expect(
        container
            .read(alertsControllerProvider)
            .requireValue
            .alerts
            .single
            .alertId,
        'alert-2',
      );
    },
  );

  test(
    'overlapping refresh requests share the in-flight fetch guard',
    () async {
      final refresh = Completer<GetAlertsResponse>();
      final repository = _QueueAlertsRepository([
        Future.value(GetAlertsResponse(alerts: [_alert()])),
        refresh.future,
      ]);
      final container = _container(repository);
      addTearDown(container.dispose);
      await container.read(alertsControllerProvider.future);

      final first = container.read(alertsControllerProvider.notifier).refresh();
      final second = container
          .read(alertsControllerProvider.notifier)
          .refresh();

      expect(repository.callCount, 2);
      await second;
      refresh.complete(GetAlertsResponse(alerts: [_alert()]));
      await first;
      expect(repository.callCount, 2);
    },
  );

  test('failed silent refresh preserves usable existing data', () async {
    final failedRefresh = Completer<GetAlertsResponse>();
    final repository = _QueueAlertsRepository([
      Future.value(GetAlertsResponse(alerts: [_alert()])),
      failedRefresh.future,
    ]);
    final container = _container(repository);
    addTearDown(container.dispose);
    await container.read(alertsControllerProvider.future);

    final refresh = container.read(alertsControllerProvider.notifier).refresh();
    failedRefresh.completeError(Exception('refresh failed'));
    await refresh;

    final state = container.read(alertsControllerProvider);
    expect(state.hasValue, isTrue);
    expect(state.requireValue.alerts.single.alertId, 'alert-1');
  });

  test('markRead replaces alert with backend response timestamps', () async {
    final backendReadAt = DateTime.parse('2026-10-01T13:00:00Z');
    final repository = _FakeAlertsRepository(
      getFuture: Future.value(GetAlertsResponse(alerts: [_alert()])),
      updateResult: _alert(status: AlertStatus.read, readAt: backendReadAt),
    );
    final container = _container(repository);
    addTearDown(container.dispose);
    await container.read(alertsControllerProvider.future);

    final result = await container
        .read(alertsControllerProvider.notifier)
        .markRead('alert-1');

    final updated = container
        .read(alertsControllerProvider)
        .requireValue
        .alerts
        .single;
    expect(result, AlertMutationResult.success);
    expect(repository.lastRequest?.status, AlertStatusUpdate.read);
    expect(updated.status, AlertStatus.read);
    expect(updated.readAt, backendReadAt);
  });

  test('dismiss removes alert only after successful response', () async {
    final repository = _FakeAlertsRepository(
      getFuture: Future.value(GetAlertsResponse(alerts: [_alert()])),
      updateResult: _alert(status: AlertStatus.dismissed),
    );
    final container = _container(repository);
    addTearDown(container.dispose);
    await container.read(alertsControllerProvider.future);

    final result = await container
        .read(alertsControllerProvider.notifier)
        .dismiss('alert-1');

    expect(result, AlertMutationResult.success);
    expect(repository.lastRequest?.status, AlertStatusUpdate.dismissed);
    expect(
      container.read(alertsControllerProvider).requireValue.alerts,
      isEmpty,
    );
  });

  test('duplicate mutation for one alert is prevented', () async {
    final mutation = Completer<AlertResponse>();
    final repository = _FakeAlertsRepository(
      getFuture: Future.value(GetAlertsResponse(alerts: [_alert()])),
      updateFuture: mutation.future,
    );
    final container = _container(repository);
    addTearDown(container.dispose);
    await container.read(alertsControllerProvider.future);

    final first = container
        .read(alertsControllerProvider.notifier)
        .markRead('alert-1');
    final second = await container
        .read(alertsControllerProvider.notifier)
        .markRead('alert-1');

    expect(second, AlertMutationResult.noChange);
    expect(repository.updateCallCount, 1);
    mutation.complete(_alert(status: AlertStatus.read));
    expect(await first, AlertMutationResult.success);
  });

  test(
    'GET started before READ cannot replace mutation-in-progress state',
    () async {
      final staleRefresh = Completer<GetAlertsResponse>();
      final mutation = Completer<AlertResponse>();
      final repository = _ControlledAlertsRepository(
        getResponses: [
          Future.value(GetAlertsResponse(alerts: [_alert()])),
          staleRefresh.future,
        ],
        updateFuture: mutation.future,
      );
      final container = _container(repository);
      addTearDown(container.dispose);
      await container.read(alertsControllerProvider.future);

      final refresh = container
          .read(alertsControllerProvider.notifier)
          .refresh();
      final markRead = container
          .read(alertsControllerProvider.notifier)
          .markRead('alert-1');

      staleRefresh.complete(
        GetAlertsResponse(alerts: [_alert(alertId: 'stale-alert')]),
      );
      await refresh;

      final duringMutation = container
          .read(alertsControllerProvider)
          .requireValue;
      expect(duringMutation.alerts.single.alertId, 'alert-1');
      expect(duringMutation.isMutating('alert-1'), isTrue);

      final backendReadAt = DateTime.parse('2026-10-02T14:00:00Z');
      mutation.complete(
        _alert(status: AlertStatus.read, readAt: backendReadAt),
      );
      expect(await markRead, AlertMutationResult.success);
      expect(
        container
            .read(alertsControllerProvider)
            .requireValue
            .alerts
            .single
            .readAt,
        backendReadAt,
      );
    },
  );

  test(
    'GET started before DISMISSED cannot restore or overwrite the alert',
    () async {
      final staleRefresh = Completer<GetAlertsResponse>();
      final mutation = Completer<AlertResponse>();
      final repository = _ControlledAlertsRepository(
        getResponses: [
          Future.value(GetAlertsResponse(alerts: [_alert()])),
          staleRefresh.future,
        ],
        updateFuture: mutation.future,
      );
      final container = _container(repository);
      addTearDown(container.dispose);
      await container.read(alertsControllerProvider.future);

      final refresh = container
          .read(alertsControllerProvider.notifier)
          .refresh();
      final dismiss = container
          .read(alertsControllerProvider.notifier)
          .dismiss('alert-1');

      staleRefresh.complete(
        GetAlertsResponse(alerts: [_alert(alertId: 'stale-alert')]),
      );
      await refresh;

      final duringMutation = container
          .read(alertsControllerProvider)
          .requireValue;
      expect(duringMutation.alerts.single.alertId, 'alert-1');
      expect(duringMutation.isMutating('alert-1'), isTrue);

      mutation.complete(_alert(status: AlertStatus.dismissed));
      expect(await dismiss, AlertMutationResult.success);
      expect(
        container.read(alertsControllerProvider).requireValue.alerts,
        isEmpty,
      );
    },
  );

  test(
    'polling refresh is skipped during mutation and resumes after it',
    () async {
      final mutation = Completer<AlertResponse>();
      final repository = _ControlledAlertsRepository(
        getResponses: [
          Future.value(GetAlertsResponse(alerts: [_alert()])),
          Future.value(GetAlertsResponse(alerts: [_alert(alertId: 'alert-2')])),
        ],
        updateFuture: mutation.future,
      );
      final container = _container(repository);
      addTearDown(container.dispose);
      await container.read(alertsControllerProvider.future);

      final markRead = container
          .read(alertsControllerProvider.notifier)
          .markRead('alert-1');
      await container.read(alertsControllerProvider.notifier).refresh();

      expect(repository.getCallCount, 1);
      expect(
        container
            .read(alertsControllerProvider)
            .requireValue
            .isMutating('alert-1'),
        isTrue,
      );

      mutation.complete(_alert(status: AlertStatus.read));
      expect(await markRead, AlertMutationResult.success);

      await container.read(alertsControllerProvider.notifier).refresh();

      expect(repository.getCallCount, 2);
      expect(
        container
            .read(alertsControllerProvider)
            .requireValue
            .alerts
            .single
            .alertId,
        'alert-2',
      );
    },
  );

  test('failed mutation clears its lock and allows a later refresh', () async {
    final mutation = Completer<AlertResponse>();
    final repository = _ControlledAlertsRepository(
      getResponses: [
        Future.value(GetAlertsResponse(alerts: [_alert()])),
        Future.value(GetAlertsResponse(alerts: [_alert(alertId: 'alert-2')])),
      ],
      updateFuture: mutation.future,
    );
    final container = _container(repository);
    addTearDown(container.dispose);
    await container.read(alertsControllerProvider.future);

    final dismiss = container
        .read(alertsControllerProvider.notifier)
        .dismiss('alert-1');
    await container.read(alertsControllerProvider.notifier).refresh();
    expect(repository.getCallCount, 1);

    mutation.completeError(Exception('mutation failed'));
    expect(await dismiss, AlertMutationResult.failure);
    expect(
      container.read(alertsControllerProvider).requireValue.mutatingAlertIds,
      isEmpty,
    );

    await container.read(alertsControllerProvider.notifier).refresh();
    expect(repository.getCallCount, 2);
    expect(
      container
          .read(alertsControllerProvider)
          .requireValue
          .alerts
          .single
          .alertId,
      'alert-2',
    );
  });
}

ProviderContainer _container(AlertsRepository repository) {
  return ProviderContainer(
    overrides: [alertsRepositoryProvider.overrideWith((ref) => repository)],
  );
}

class _FakeAlertsRepository implements AlertsRepository {
  _FakeAlertsRepository({
    required this.getFuture,
    this.updateResult,
    this.updateFuture,
  });

  final Future<GetAlertsResponse> getFuture;
  final AlertResponse? updateResult;
  final Future<AlertResponse>? updateFuture;
  int updateCallCount = 0;
  UpdateAlertStatusRequest? lastRequest;

  @override
  Future<GetAlertsResponse> getAlerts() => getFuture;

  @override
  Future<AlertResponse> updateAlertStatus(
    String alertId,
    UpdateAlertStatusRequest request,
  ) {
    updateCallCount += 1;
    lastRequest = request;
    return updateFuture ?? Future.value(updateResult!);
  }
}

AlertResponse _alert({
  String alertId = 'alert-1',
  AlertStatus status = AlertStatus.unread,
  DateTime? readAt,
}) {
  return AlertResponse(
    alertId: alertId,
    reasonCode: 'ABNORMAL_BIOMARKER',
    title: 'Report results need attention',
    message: 'Review your completed report.',
    severity: AlertSeverity.medium,
    sourceType: AlertSourceType.medicalReport,
    sourceId: 'report-1',
    status: status,
    createdAt: DateTime.parse('2026-09-30T12:00:00Z'),
    readAt: readAt,
    dismissedAt: status == AlertStatus.dismissed
        ? DateTime.parse('2026-10-01T13:00:00Z')
        : null,
    updatedAt: DateTime.parse('2026-10-01T13:00:00Z'),
  );
}

class _QueueAlertsRepository implements AlertsRepository {
  _QueueAlertsRepository(this.responses);

  final List<Future<GetAlertsResponse>> responses;
  int callCount = 0;

  @override
  Future<GetAlertsResponse> getAlerts() {
    final response = responses[callCount];
    callCount += 1;
    return response;
  }

  @override
  Future<AlertResponse> updateAlertStatus(
    String alertId,
    UpdateAlertStatusRequest request,
  ) {
    throw UnimplementedError();
  }
}

class _ControlledAlertsRepository implements AlertsRepository {
  _ControlledAlertsRepository({
    required this.getResponses,
    required this.updateFuture,
  });

  final List<Future<GetAlertsResponse>> getResponses;
  final Future<AlertResponse> updateFuture;
  int getCallCount = 0;
  int updateCallCount = 0;

  @override
  Future<GetAlertsResponse> getAlerts() {
    final response = getResponses[getCallCount];
    getCallCount += 1;
    return response;
  }

  @override
  Future<AlertResponse> updateAlertStatus(
    String alertId,
    UpdateAlertStatusRequest request,
  ) {
    updateCallCount += 1;
    return updateFuture;
  }
}
