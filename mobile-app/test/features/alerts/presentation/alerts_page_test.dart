import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/lifecycle/route_lifecycle_listener.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/features/alerts/data/models/alert_response.dart';
import 'package:mobile/features/alerts/data/models/get_alerts_response.dart';
import 'package:mobile/features/alerts/data/models/update_alert_status_request.dart';
import 'package:mobile/features/alerts/data/repositories/alerts_repository.dart';
import 'package:mobile/features/alerts/presentation/pages/alerts_page.dart';
import 'package:mobile/features/alerts/presentation/providers/alerts_providers.dart';
import 'package:mobile/features/alerts/presentation/services/alerts_polling_scheduler.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_home_header.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('shows loading then empty state', (tester) async {
    await _setSurface(tester);
    final completer = Completer<GetAlertsResponse>();
    final repository = _FakeAlertsRepository(getFuture: completer.future);

    await tester.pumpWidget(_app(repository));
    await tester.pump();
    expect(find.byType(CircularProgressIndicator), findsOneWidget);

    completer.complete(const GetAlertsResponse());
    await tester.pumpAndSettle();
    expect(find.text('No alerts yet'), findsOneWidget);
    expect(find.text("You're all caught up."), findsOneWidget);
  });

  testWidgets('shows error state', (tester) async {
    await _setSurface(tester);
    final completer = Completer<GetAlertsResponse>();
    final repository = _FakeAlertsRepository(getFuture: completer.future);

    await tester.pumpWidget(_app(repository));
    await tester.pump();
    completer.completeError(Exception('failed'));
    await tester.pumpAndSettle();

    expect(find.text('Unable to load alerts'), findsOneWidget);
    expect(find.text('Retry'), findsOneWidget);
  });

  testWidgets('renders backend order and UNREAD versus READ state', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository(
      alerts: [
        _alert(alertId: 'newest', title: 'Newest', status: AlertStatus.unread),
        _alert(alertId: 'older', title: 'Older', status: AlertStatus.read),
      ],
    );

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();

    expect(
      tester.getTopLeft(find.byKey(const ValueKey('alert-card-newest'))).dy,
      lessThan(
        tester.getTopLeft(find.byKey(const ValueKey('alert-card-older'))).dy,
      ),
    );
    expect(find.byKey(const ValueKey('alert-status-UNREAD')), findsOneWidget);
    expect(find.byKey(const ValueKey('alert-status-READ')), findsOneWidget);
  });

  testWidgets(
    'unsupported report uses a neutral pill while normal alerts keep severity',
    (tester) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(
        alerts: [
          _alert(
            alertId: 'unsupported',
            reasonCode: 'REPORT_UNSUPPORTED',
            severity: AlertSeverity.low,
          ),
          _alert(
            alertId: 'normal',
            reasonCode: 'ABNORMAL_BIOMARKER',
            severity: AlertSeverity.low,
          ),
        ],
      );

      await tester.pumpWidget(_app(repository));
      await tester.pumpAndSettle();

      final unsupportedCard = find.byKey(
        const ValueKey('alert-card-unsupported'),
      );
      final normalCard = find.byKey(const ValueKey('alert-card-normal'));
      expect(
        find.descendant(
          of: unsupportedCard,
          matching: find.byKey(const ValueKey('alert-unsupported-badge')),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(of: unsupportedCard, matching: find.text('Low')),
        findsNothing,
      );
      expect(
        find.descendant(
          of: normalCard,
          matching: find.byKey(const ValueKey('alert-severity-LOW')),
        ),
        findsOneWidget,
      );
    },
  );

  testWidgets('unsupported report pill is localized in Arabic', (tester) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository(
      alerts: [
        _alert(reasonCode: 'REPORT_UNSUPPORTED', severity: AlertSeverity.low),
      ],
    );

    await tester.pumpWidget(_app(repository, locale: const Locale('ar')));
    await tester.pumpAndSettle();

    expect(find.text('غير مدعوم'), findsOneWidget);
    expect(find.byKey(const ValueKey('alert-severity-LOW')), findsNothing);
    expect(tester.takeException(), isNull);
  });

  testWidgets('opening an unread alert marks it READ', (tester) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository(
      alerts: [
        _alert(
          sourceType: AlertSourceType.system,
          sourceId: null,
          status: AlertStatus.unread,
        ),
      ],
    );

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('alert-card-alert-1')));
    await tester.pumpAndSettle();

    expect(repository.lastRequest?.status, AlertStatusUpdate.read);
    expect(find.byKey(const ValueKey('alert-status-READ')), findsOneWidget);
  });

  testWidgets('dismiss confirmation removes alert after backend success', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository(alerts: [_alert()]);

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('alert-dismiss-menu-alert-1')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Dismiss'));
    await tester.pumpAndSettle();
    expect(find.text('Dismiss alert?'), findsOneWidget);
    await tester.tap(find.text('Dismiss'));
    await tester.pumpAndSettle();

    expect(repository.lastRequest?.status, AlertStatusUpdate.dismissed);
    expect(find.byKey(const ValueKey('alert-card-alert-1')), findsNothing);
    expect(find.text('No alerts yet'), findsOneWidget);
  });

  testWidgets('medical report alert marks READ and uses report details route', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository(
      alerts: [_alert(sourceId: 'report-9')],
    );
    final router = GoRouter(
      initialLocation: AppRoutes.alerts,
      routes: [
        GoRoute(path: AppRoutes.alerts, builder: (_, _) => const AlertsPage()),
        GoRoute(
          path: AppRoutes.reportDetailsPath,
          builder: (_, state) => Scaffold(
            body: Text('report-${state.pathParameters['reportId']}'),
          ),
        ),
      ],
    );
    addTearDown(router.dispose);

    await tester.pumpWidget(_routerApp(repository, router));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('alert-card-alert-1')));
    await tester.pumpAndSettle();

    expect(repository.lastRequest?.status, AlertStatusUpdate.read);
    expect(find.text('report-report-9'), findsOneWidget);
  });

  testWidgets('null and non-navigable sources do not invent navigation', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository(
      alerts: [
        _alert(
          alertId: 'null-source',
          sourceId: null,
          status: AlertStatus.read,
        ),
        _alert(
          alertId: 'device',
          sourceType: AlertSourceType.device,
          sourceId: 'device-1',
          status: AlertStatus.read,
        ),
      ],
    );

    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('alert-card-null-source')));
    await tester.tap(find.byKey(const ValueKey('alert-card-device')));
    await tester.pumpAndSettle();

    expect(tester.takeException(), isNull);
    expect(find.text('Alerts'), findsOneWidget);
    expect(repository.updateCallCount, 0);
  });

  testWidgets('push alert ID highlights only a matching backend alert', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository(
      alerts: [
        _alert(alertId: 'target'),
        _alert(alertId: 'other'),
      ],
    );

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          alertsRepositoryProvider.overrideWith((ref) => repository),
          profileOptionalDetailsBadgeProvider.overrideWith(
            (ref) => const AsyncValue.data(false),
          ),
        ],
        child: MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: const AlertsPage(highlightAlertId: 'target'),
        ),
      ),
    );
    await tester.pumpAndSettle();

    final target = tester.widget<Container>(
      find.byKey(const ValueKey('alert-card-target')),
    );
    final other = tester.widget<Container>(
      find.byKey(const ValueKey('alert-card-other')),
    );
    expect(
      (target.decoration! as BoxDecoration).border!.top.color,
      AppColors.blue,
    );
    expect(
      (other.decoration! as BoxDecoration).border!.top.color,
      isNot(AppColors.blue),
    );
  });

  testWidgets('Arabic locale uses RTL without layout errors', (tester) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository(alerts: [_alert()]);

    await tester.pumpWidget(_app(repository, locale: const Locale('ar')));
    await tester.pumpAndSettle();

    expect(find.text('التنبيهات'), findsOneWidget);
    expect(
      tester
          .widget<Directionality>(find.byType(Directionality).first)
          .textDirection,
      TextDirection.rtl,
    );
    expect(tester.takeException(), isNull);
  });

  testWidgets('dashboard notification bell navigates to alerts', (
    tester,
  ) async {
    final router = GoRouter(
      initialLocation: AppRoutes.dashboard,
      routes: [
        GoRoute(
          path: AppRoutes.dashboard,
          builder: (_, _) =>
              const Scaffold(body: DashboardHomeHeader(displayName: 'User')),
        ),
        GoRoute(
          path: AppRoutes.alerts,
          builder: (_, _) => const Scaffold(body: Text('alerts-destination')),
        ),
      ],
    );
    addTearDown(router.dispose);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          alertsRepositoryProvider.overrideWith(
            (ref) => _FakeAlertsRepository(),
          ),
        ],
        child: MaterialApp.router(
          routerConfig: router,
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
        ),
      ),
    );
    await tester.tap(find.byIcon(Icons.notifications_none_rounded));
    await tester.pumpAndSettle();

    expect(find.text('alerts-destination'), findsOneWidget);
  });

  testWidgets('dashboard bell badge tracks unread alerts and refreshed state', (
    tester,
  ) async {
    final repository = _FakeAlertsRepository(
      alerts: [
        _alert(alertId: 'first'),
        _alert(alertId: 'second'),
      ],
    );
    await tester.pumpWidget(_headerApp(repository));
    await tester.pumpAndSettle();

    const badgeKey = ValueKey('dashboard-unread-alerts-badge');
    expect(find.byKey(badgeKey), findsOneWidget);

    final container = ProviderScope.containerOf(
      tester.element(find.byType(DashboardHomeHeader)),
    );
    final controller = container.read(alertsControllerProvider.notifier);
    await controller.markRead('first');
    await tester.pump();
    expect(find.byKey(badgeKey), findsOneWidget);

    await controller.dismiss('second');
    await tester.pump();
    expect(find.byKey(badgeKey), findsNothing);

    repository.replaceAlerts([_alert(alertId: 'new')]);
    await controller.refresh();
    await tester.pump();
    expect(find.byKey(badgeKey), findsOneWidget);
  });

  testWidgets('dashboard bell has no badge while alerts load or fail', (
    tester,
  ) async {
    final loading = Completer<GetAlertsResponse>();
    final repository = _FakeAlertsRepository(getFuture: loading.future);
    await tester.pumpWidget(_headerApp(repository));
    await tester.pump();

    const badgeKey = ValueKey('dashboard-unread-alerts-badge');
    expect(find.byKey(badgeKey), findsNothing);

    loading.completeError(Exception('alerts unavailable'));
    await tester.pumpAndSettle();
    expect(find.byKey(badgeKey), findsNothing);
    expect(find.byType(DashboardHomeHeader), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('visible polling discovers an asynchronously created alert', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository();
    final scheduler = _FakeAlertsPollingScheduler();

    await tester.pumpWidget(_app(repository, scheduler: scheduler));
    await tester.pumpAndSettle();

    expect(scheduler.startCount, 1);
    expect(scheduler.lastInterval, const Duration(seconds: 10));
    repository.replaceAlerts([
      _alert(alertId: 'async-alert', title: 'Created by backend'),
    ]);
    await scheduler.tick();
    await tester.pumpAndSettle();

    expect(repository.getCallCount, 2);
    expect(find.text('Created by backend'), findsOneWidget);
  });

  testWidgets('polling refreshes do not overlap', (tester) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository();
    final scheduler = _FakeAlertsPollingScheduler();

    await tester.pumpWidget(_app(repository, scheduler: scheduler));
    await tester.pumpAndSettle();
    final pendingRefresh = repository.holdNextGet();

    final firstTick = scheduler.tick();
    await tester.pump();
    await scheduler.tick();

    expect(repository.getCallCount, 2);
    pendingRefresh.complete(const GetAlertsResponse());
    await firstTick;
    await tester.pump();
    expect(repository.getCallCount, 2);
  });

  testWidgets('polling stops while covered and refreshes when visible again', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository();
    final scheduler = _FakeAlertsPollingScheduler();
    final router = GoRouter(
      initialLocation: AppRoutes.alerts,
      observers: [appRouteObserver],
      routes: [
        GoRoute(path: AppRoutes.alerts, builder: (_, _) => const AlertsPage()),
        GoRoute(
          path: '/covered',
          builder: (_, _) => const Scaffold(body: Text('covered')),
        ),
      ],
    );
    addTearDown(router.dispose);

    await tester.pumpWidget(
      _routerApp(repository, router, scheduler: scheduler),
    );
    await tester.pumpAndSettle();
    expect(scheduler.startCount, 1);

    router.push('/covered');
    await tester.pumpAndSettle();
    expect(scheduler.lastHandle?.isCancelled, isTrue);
    final callsWhileCovered = repository.getCallCount;
    await scheduler.tick();
    expect(repository.getCallCount, callsWhileCovered);

    router.pop();
    await tester.pumpAndSettle();
    expect(repository.getCallCount, callsWhileCovered + 1);
    expect(scheduler.startCount, 2);
  });

  testWidgets('app resume refreshes and restarts visible polling', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository();
    final scheduler = _FakeAlertsPollingScheduler();

    await tester.pumpWidget(_app(repository, scheduler: scheduler));
    await tester.pumpAndSettle();
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.paused);
    await tester.pump();
    expect(scheduler.lastHandle?.isCancelled, isTrue);

    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pumpAndSettle();

    expect(repository.getCallCount, 2);
    expect(scheduler.startCount, 2);
  });

  testWidgets('pull-to-refresh remains available without hiding content', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository(
      alerts: [_alert(title: 'Before refresh')],
    );
    final scheduler = _FakeAlertsPollingScheduler();

    await tester.pumpWidget(_app(repository, scheduler: scheduler));
    await tester.pumpAndSettle();
    repository.replaceAlerts([_alert(title: 'After refresh')]);
    await tester.drag(find.byType(ListView), const Offset(0, 300));
    await tester.pumpAndSettle();

    expect(repository.getCallCount, 2);
    expect(find.text('After refresh'), findsOneWidget);
  });

  testWidgets('rebuilds do not trigger fetches and dispose stops polling', (
    tester,
  ) async {
    await _setSurface(tester);
    final repository = _FakeAlertsRepository();
    final scheduler = _FakeAlertsPollingScheduler();

    await tester.pumpWidget(_app(repository, scheduler: scheduler));
    await tester.pumpAndSettle();
    await tester.pump();
    await tester.pump();
    expect(repository.getCallCount, 1);

    await tester.pumpWidget(const SizedBox.shrink());
    await tester.pump();
    expect(scheduler.lastHandle?.isCancelled, isTrue);
  });
}

Future<void> _setSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 1200);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Widget _app(
  AlertsRepository repository, {
  Locale locale = const Locale('en'),
  _FakeAlertsPollingScheduler? scheduler,
}) {
  final pollingScheduler = scheduler ?? _FakeAlertsPollingScheduler();
  return ProviderScope(
    overrides: [
      alertsRepositoryProvider.overrideWith((ref) => repository),
      alertsPollingSchedulerProvider.overrideWithValue(pollingScheduler),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: const AlertsPage(),
    ),
  );
}

Widget _headerApp(AlertsRepository repository) {
  return ProviderScope(
    overrides: [alertsRepositoryProvider.overrideWith((ref) => repository)],
    child: MaterialApp(
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      home: const Scaffold(body: DashboardHomeHeader(displayName: 'User')),
    ),
  );
}

Widget _routerApp(
  AlertsRepository repository,
  GoRouter router, {
  _FakeAlertsPollingScheduler? scheduler,
}) {
  final pollingScheduler = scheduler ?? _FakeAlertsPollingScheduler();
  return ProviderScope(
    overrides: [
      alertsRepositoryProvider.overrideWith((ref) => repository),
      alertsPollingSchedulerProvider.overrideWithValue(pollingScheduler),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: MaterialApp.router(
      routerConfig: router,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

class _FakeAlertsRepository implements AlertsRepository {
  _FakeAlertsRepository({List<AlertResponse>? alerts, this._getFuture})
    : _alerts = alerts ?? const [];

  List<AlertResponse> _alerts;
  final Future<GetAlertsResponse>? _getFuture;
  Future<GetAlertsResponse>? _nextGetFuture;
  int getCallCount = 0;
  int updateCallCount = 0;
  UpdateAlertStatusRequest? lastRequest;

  @override
  Future<GetAlertsResponse> getAlerts() {
    getCallCount += 1;
    final next = _nextGetFuture;
    if (next != null) {
      _nextGetFuture = null;
      return next;
    }
    return _getFuture ?? Future.value(GetAlertsResponse(alerts: _alerts));
  }

  void replaceAlerts(List<AlertResponse> alerts) {
    _alerts = alerts;
  }

  Completer<GetAlertsResponse> holdNextGet() {
    final completer = Completer<GetAlertsResponse>();
    _nextGetFuture = completer.future;
    return completer;
  }

  @override
  Future<AlertResponse> updateAlertStatus(
    String alertId,
    UpdateAlertStatusRequest request,
  ) async {
    updateCallCount += 1;
    lastRequest = request;
    final current = _alerts.firstWhere((alert) => alert.alertId == alertId);
    final updated = _copyWithStatus(
      current,
      request.status == AlertStatusUpdate.read
          ? AlertStatus.read
          : AlertStatus.dismissed,
    );
    _alerts = _alerts
        .map((alert) => alert.alertId == alertId ? updated : alert)
        .toList(growable: false);
    return updated;
  }
}

class _FakeAlertsPollingScheduler implements AlertsPollingScheduler {
  int startCount = 0;
  Duration? lastInterval;
  _FakeAlertsPollingHandle? lastHandle;

  @override
  AlertsPollingHandle start(Duration interval, Future<void> Function() onTick) {
    startCount += 1;
    lastInterval = interval;
    final handle = _FakeAlertsPollingHandle(onTick);
    lastHandle = handle;
    return handle;
  }

  Future<void> tick() async {
    final handle = lastHandle;
    if (handle == null || handle.isCancelled) {
      return;
    }
    await handle.onTick();
  }
}

class _FakeAlertsPollingHandle implements AlertsPollingHandle {
  _FakeAlertsPollingHandle(this.onTick);

  final Future<void> Function() onTick;
  bool isCancelled = false;

  @override
  void cancel() {
    isCancelled = true;
  }
}

AlertResponse _alert({
  String alertId = 'alert-1',
  String reasonCode = 'ABNORMAL_BIOMARKER',
  String title = 'Report results need attention',
  AlertSeverity severity = AlertSeverity.medium,
  AlertStatus status = AlertStatus.unread,
  AlertSourceType sourceType = AlertSourceType.medicalReport,
  String? sourceId = 'report-1',
}) {
  return AlertResponse(
    alertId: alertId,
    reasonCode: reasonCode,
    title: title,
    message: 'Review your completed report.',
    severity: severity,
    sourceType: sourceType,
    sourceId: sourceId,
    status: status,
    createdAt: DateTime.parse('2026-09-30T12:00:00Z'),
    readAt: status == AlertStatus.read
        ? DateTime.parse('2026-09-30T12:30:00Z')
        : null,
    dismissedAt: null,
    updatedAt: DateTime.parse('2026-09-30T12:30:00Z'),
  );
}

AlertResponse _copyWithStatus(AlertResponse alert, AlertStatus status) {
  return AlertResponse(
    alertId: alert.alertId,
    reasonCode: alert.reasonCode,
    title: alert.title,
    message: alert.message,
    severity: alert.severity,
    sourceType: alert.sourceType,
    sourceId: alert.sourceId,
    status: status,
    createdAt: alert.createdAt,
    readAt: status == AlertStatus.read
        ? DateTime.parse('2026-10-01T12:00:00Z')
        : alert.readAt,
    dismissedAt: status == AlertStatus.dismissed
        ? DateTime.parse('2026-10-01T12:00:00Z')
        : null,
    updatedAt: DateTime.parse('2026-10-01T12:00:00Z'),
  );
}
