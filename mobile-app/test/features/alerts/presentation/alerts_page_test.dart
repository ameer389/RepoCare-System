import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/lifecycle/route_lifecycle_listener.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/features/alerts/data/models/alert_response.dart';
import 'package:mobile/features/alerts/data/models/get_alerts_response.dart';
import 'package:mobile/features/alerts/data/models/update_alert_status_request.dart';
import 'package:mobile/features/alerts/data/repositories/alerts_repository.dart';
import 'package:mobile/features/alerts/presentation/pages/alerts_page.dart';
import 'package:mobile/features/alerts/presentation/providers/alerts_providers.dart';
import 'package:mobile/features/alerts/presentation/services/alerts_polling_scheduler.dart';
import 'package:mobile/features/alerts/presentation/widgets/alert_row.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_home_header.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

/// Fixed local clock of the alerts screen in these tests.
final _now = DateTime(2026, 10, 1, 15);

void main() {
  group('states', () {
    testWidgets('shows skeleton rows, then the calm empty state', (
      tester,
    ) async {
      await _setSurface(tester);
      final completer = Completer<GetAlertsResponse>();
      final repository = _FakeAlertsRepository(getFuture: completer.future);

      await tester.pumpWidget(_app(repository));
      await tester.pump();
      expect(find.byKey(const ValueKey('alerts-loading')), findsOneWidget);
      expect(find.byType(CircularProgressIndicator), findsNothing);

      completer.complete(const GetAlertsResponse());
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('alerts-empty')), findsOneWidget);
      expect(find.text('No alerts yet'), findsOneWidget);
      expect(
        find.text("We'll let you know when something needs your attention."),
        findsOneWidget,
      );
      expect(find.byIcon(Icons.notifications_none_rounded), findsOneWidget);
      expect(find.byKey(const ValueKey('alerts-unread-summary')), findsNothing);
    });

    testWidgets('empty state is localized in Arabic', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _app(_FakeAlertsRepository(), locale: const Locale('ar')),
      );
      await tester.pumpAndSettle();
      expect(find.text('سنخبرك عندما يظهر ما يستحق انتباهك.'), findsOneWidget);
      expect(tester.takeException(), isNull);
    });

    testWidgets('error state retries the request', (tester) async {
      await _setSurface(tester);
      final completer = Completer<GetAlertsResponse>();
      final repository = _FakeAlertsRepository(getFuture: completer.future);

      await tester.pumpWidget(_app(repository));
      await tester.pump();
      completer.completeError(Exception('failed'));
      await tester.pumpAndSettle();

      expect(find.byKey(const ValueKey('alerts-error')), findsOneWidget);
      expect(find.text('Unable to load alerts'), findsOneWidget);

      repository.getFuture = null;
      repository.replaceAlerts([_alert()]);
      await tester.tap(find.byKey(const ValueKey('alerts-retry')));
      await tester.pumpAndSettle();
      expect(repository.getCallCount, 2);
      expect(find.byKey(const ValueKey('alert-card-alert-1')), findsOneWidget);
    });
  });

  group('copy and language', () {
    testWidgets('English UI shows English backend title and message', (
      tester,
    ) async {
      await _setSurface(tester);
      await tester.pumpWidget(_app(_FakeAlertsRepository(alerts: [_alert()])));
      await tester.pumpAndSettle();

      expect(find.text('Report results need attention'), findsOneWidget);
      expect(find.text('Review your completed report.'), findsOneWidget);
      expect(find.text('Results need your attention'), findsNothing);
    });

    testWidgets('Arabic UI replaces English backend text per reason code', (
      tester,
    ) async {
      await _setSurface(tester, height: 2400);
      final reasons = {
        'ABNORMAL_BIOMARKER': 'نتائج تحتاج انتباهك',
        'REPORT_PROCESSING_FAILED': 'تعذّرت معالجة التقرير',
        'REPORT_UNSUPPORTED': 'نوع تقرير غير مدعوم',
        'PROFILE_INCOMPLETE': 'أكمل ملفك الصحي',
        'DEVICE_LOW_BATTERY': 'بطارية الجهاز منخفضة',
        'SENSOR_SYNC_STALE': 'لم تصل قراءات جديدة',
        'MEAL_HIGH_RISK': 'ملاحظة على وجبتك',
        'FUTURE_REASON': 'تنبيه جديد',
      };
      final repository = _FakeAlertsRepository(
        alerts: [
          for (final reason in reasons.keys)
            _alert(alertId: reason, reasonCode: reason),
        ],
      );

      await tester.pumpWidget(_app(repository, locale: const Locale('ar')));
      await tester.pumpAndSettle();

      for (final MapEntry(key: reason, value: title) in reasons.entries) {
        final card = find.byKey(ValueKey('alert-card-$reason'));
        expect(
          find.descendant(of: card, matching: find.text(title)),
          findsOneWidget,
          reason: reason,
        );
      }
      expect(find.text('Report results need attention'), findsNothing);
      expect(find.text('Review your completed report.'), findsNothing);
      // An unknown reason has no localized message, so none is shown.
      expect(
        find.byKey(const ValueKey('alert-message-FUTURE_REASON')),
        findsNothing,
      );
      expect(
        find.text('بعض نتائج تقريرك خارج النطاق المرجعي.'),
        findsOneWidget,
      );
      expect(tester.takeException(), isNull);
    });

    testWidgets('Arabic backend text is shown in the Arabic UI', (
      tester,
    ) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(
        alerts: [_alert(title: 'عنوان من الخادم', message: 'رسالة الخادم.')],
      );
      await tester.pumpWidget(_app(repository, locale: const Locale('ar')));
      await tester.pumpAndSettle();

      expect(find.text('عنوان من الخادم'), findsOneWidget);
      expect(find.text('رسالة الخادم.'), findsOneWidget);
      expect(
        tester
            .widget<Directionality>(find.byType(Directionality).first)
            .textDirection,
        TextDirection.rtl,
      );
      expect(find.text('التنبيهات'), findsWidgets);
    });

    testWidgets('message is capped at two lines', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(_app(_FakeAlertsRepository(alerts: [_alert()])));
      await tester.pumpAndSettle();
      final message = tester.widget<Text>(
        find.byKey(const ValueKey('alert-message-alert-1')),
      );
      expect(message.maxLines, 2);
    });
  });

  group('severity', () {
    testWidgets('chips use plain words and tones', (tester) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(
        alerts: [
          _alert(alertId: 'h', severity: AlertSeverity.high),
          _alert(alertId: 'm', severity: AlertSeverity.medium),
          _alert(alertId: 'l', severity: AlertSeverity.low),
        ],
      );
      await tester.pumpWidget(_app(repository));
      await tester.pumpAndSettle();

      AppStatusChip chip(String severity) => tester.widget<AppStatusChip>(
        find.byKey(ValueKey('alert-severity-$severity')),
      );
      expect(chip('HIGH').tone, AppStatusTone.high);
      expect(chip('HIGH').label, 'Important');
      expect(chip('MEDIUM').tone, AppStatusTone.low);
      expect(chip('MEDIUM').label, 'Medium');
      expect(chip('LOW').tone, AppStatusTone.neutral);
      expect(chip('LOW').label, 'Info');
    });

    testWidgets('Arabic severity labels', (tester) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(
        alerts: [
          _alert(alertId: 'h', severity: AlertSeverity.high),
          _alert(alertId: 'm', severity: AlertSeverity.medium),
          _alert(alertId: 'l', severity: AlertSeverity.low),
        ],
      );
      await tester.pumpWidget(_app(repository, locale: const Locale('ar')));
      await tester.pumpAndSettle();
      expect(find.text('مهم'), findsOneWidget);
      expect(find.text('متوسط'), findsOneWidget);
      expect(find.text('للعلم'), findsOneWidget);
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
          find.descendant(
            of: unsupportedCard,
            matching: find.byKey(const ValueKey('alert-severity-LOW')),
          ),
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

    testWidgets('unsupported report pill is localized in Arabic', (
      tester,
    ) async {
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
  });

  group('read state', () {
    testWidgets('unread rows get a dot, tint and bolder title; read do not', (
      tester,
    ) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(
        alerts: [
          _alert(alertId: 'new', status: AlertStatus.unread),
          _alert(alertId: 'old', status: AlertStatus.read),
        ],
      );
      await tester.pumpWidget(_app(repository));
      await tester.pumpAndSettle();

      expect(
        find.byKey(const ValueKey('alert-unread-dot-new')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('alert-unread-dot-old')), findsNothing);
      expect(_cardColor(tester, 'new'), AlertRow.unreadFill);
      expect(_cardColor(tester, 'old'), AppColors.surface);
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('alert-title-new')))
            .style
            ?.fontWeight,
        FontWeight.w600,
      );
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('alert-title-old')))
            .style
            ?.fontWeight,
        FontWeight.w500,
      );
      // Status chips are only for dismissed alerts.
      expect(find.byKey(const ValueKey('alert-status-UNREAD')), findsNothing);
      expect(find.byKey(const ValueKey('alert-status-READ')), findsNothing);
    });

    testWidgets('dismissed alerts carry a status chip', (tester) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(
        alerts: [_alert(status: AlertStatus.dismissed)],
      );
      await tester.pumpWidget(_app(repository));
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('alert-status-DISMISSED')),
        findsOneWidget,
      );
      expect(find.text('Dismissed'), findsOneWidget);
    });

    testWidgets('summary counts unread alerts (ICU plural)', (tester) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(
        alerts: [
          _alert(alertId: 'a'),
          _alert(alertId: 'b'),
          _alert(alertId: 'c', status: AlertStatus.read),
        ],
      );
      await tester.pumpWidget(_app(repository));
      await tester.pumpAndSettle();
      expect(find.text('2 unread alerts'), findsOneWidget);

      await tester.pumpWidget(_app(repository, locale: const Locale('ar')));
      await tester.pumpAndSettle();
      expect(find.text('تنبيهان غير مقروءين'), findsOneWidget);
    });

    testWidgets('relative time is localized and isolated', (tester) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(
        alerts: [_alert(createdAt: _now.subtract(const Duration(hours: 2)))],
      );
      await tester.pumpWidget(_app(repository));
      await tester.pumpAndSettle();
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('alert-time-alert-1')))
            .data,
        '\u20682 hours ago\u2069',
      );
    });
  });

  testWidgets('alerts are grouped by recency, newest first', (tester) async {
    await _setSurface(tester, height: 2000);
    final repository = _FakeAlertsRepository(
      alerts: [
        _alert(alertId: 'older', createdAt: DateTime(2026, 8, 12, 9)),
        _alert(
          alertId: 'today',
          createdAt: _now.subtract(const Duration(hours: 1)),
        ),
        _alert(
          alertId: 'week',
          createdAt: _now.subtract(const Duration(days: 3)),
        ),
        _alert(
          alertId: 'yesterday',
          createdAt: _now.subtract(const Duration(days: 1)),
        ),
      ],
    );
    await tester.pumpWidget(_app(repository));
    await tester.pumpAndSettle();

    final order = [
      'alerts-section-today',
      'alert-card-today',
      'alerts-section-yesterday',
      'alert-card-yesterday',
      'alerts-section-previous7Days',
      'alert-card-week',
      'alerts-section-month-2026-08',
      'alert-card-older',
    ];
    final tops = [
      for (final key in order) tester.getTopLeft(find.byKey(ValueKey(key))).dy,
    ];
    for (var i = 1; i < tops.length; i++) {
      expect(tops[i], greaterThan(tops[i - 1]), reason: order[i]);
    }
    expect(find.text('Today'), findsOneWidget);
    expect(find.text('Yesterday'), findsOneWidget);
    expect(find.text('Previous 7 days'), findsOneWidget);
    expect(find.text('\u2068August 2026\u2069'), findsOneWidget);
  });

  group('opening', () {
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
      expect(
        find.byKey(const ValueKey('alert-unread-dot-alert-1')),
        findsNothing,
      );
      // No target: no action link.
      expect(find.byKey(const ValueKey('alert-action-alert-1')), findsNothing);
    });

    final targets = <String, (AlertSourceType, String?, String, String)>{
      'ABNORMAL_BIOMARKER': (
        AlertSourceType.medicalReport,
        'report-9',
        'View report',
        'report-report-9',
      ),
      'REPORT_PROCESSING_FAILED': (
        AlertSourceType.medicalReport,
        'report-5',
        'View report',
        'report-report-5',
      ),
      'PROFILE_INCOMPLETE': (
        AlertSourceType.profile,
        null,
        'Complete profile',
        'edit-profile',
      ),
      'DEVICE_LOW_BATTERY': (
        AlertSourceType.device,
        'device-1',
        'Devices',
        'devices',
      ),
      'DEVICE_DISCONNECTED': (
        AlertSourceType.device,
        'device-1',
        'Devices',
        'devices',
      ),
      'MEAL_HIGH_RISK': (
        AlertSourceType.mealAnalysis,
        'meal-4',
        'View meal',
        'meal-meal-4',
      ),
    };
    for (final MapEntry(key: reason, value: target) in targets.entries) {
      testWidgets('$reason marks READ and opens ${target.$4}', (tester) async {
        await _setSurface(tester);
        final repository = _FakeAlertsRepository(
          alerts: [
            _alert(
              reasonCode: reason,
              sourceType: target.$1,
              sourceId: target.$2,
            ),
          ],
        );
        final router = _targetsRouter();
        addTearDown(router.dispose);

        await tester.pumpWidget(_routerApp(repository, router));
        await tester.pumpAndSettle();
        expect(
          find.descendant(
            of: find.byKey(const ValueKey('alert-action-alert-1')),
            matching: find.text(target.$3),
          ),
          findsOneWidget,
        );
        await tester.tap(find.byKey(const ValueKey('alert-card-alert-1')));
        await tester.pumpAndSettle();

        expect(repository.lastRequest?.status, AlertStatusUpdate.read);
        expect(find.text(target.$4), findsOneWidget);
      });
    }

    testWidgets('the action link opens the target too', (tester) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(
        alerts: [_alert(sourceId: 'report-2', status: AlertStatus.read)],
      );
      final router = _targetsRouter();
      addTearDown(router.dispose);

      await tester.pumpWidget(_routerApp(repository, router));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('alert-action-alert-1')));
      await tester.pumpAndSettle();

      expect(find.text('report-report-2'), findsOneWidget);
      expect(repository.updateCallCount, 0);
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
      expect(find.byKey(const ValueKey('alerts-header')), findsOneWidget);
      expect(repository.updateCallCount, 0);
    });
  });

  group('dismiss', () {
    testWidgets('confirmation removes the alert after backend success', (
      tester,
    ) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(alerts: [_alert()]);

      await tester.pumpWidget(_app(repository));
      await tester.pumpAndSettle();
      await tester.tap(
        find.byKey(const ValueKey('alert-dismiss-menu-alert-1')),
      );
      await tester.pumpAndSettle();
      await tester.tap(
        find.byKey(const ValueKey('alert-dismiss-action-alert-1')),
      );
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('alert-dismiss-dialog')),
        findsOneWidget,
      );
      expect(find.text('Dismiss alert?'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('alert-dismiss-confirm')));
      await tester.pumpAndSettle();

      expect(repository.lastRequest?.status, AlertStatusUpdate.dismissed);
      expect(find.byKey(const ValueKey('alert-card-alert-1')), findsNothing);
      expect(find.byKey(const ValueKey('alerts-empty')), findsOneWidget);
    });

    testWidgets('cancel keeps the alert and sends nothing', (tester) async {
      await _setSurface(tester);
      final repository = _FakeAlertsRepository(alerts: [_alert()]);

      await tester.pumpWidget(_app(repository, locale: const Locale('ar')));
      await tester.pumpAndSettle();
      await tester.tap(
        find.byKey(const ValueKey('alert-dismiss-menu-alert-1')),
      );
      await tester.pumpAndSettle();
      expect(find.text('إخفاء'), findsOneWidget);
      await tester.tap(find.text('إخفاء'));
      await tester.pumpAndSettle();
      expect(find.text('إخفاء التنبيه؟'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('alert-dismiss-cancel')));
      await tester.pumpAndSettle();

      expect(repository.updateCallCount, 0);
      expect(find.byKey(const ValueKey('alert-card-alert-1')), findsOneWidget);
    });
  });

  testWidgets('push alert ID outlines only a matching backend alert', (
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
      _app(
        repository,
        page: AlertsPage(highlightAlertId: 'target', now: _now),
      ),
    );
    await tester.pumpAndSettle();

    BorderSide side(String id) {
      final material = tester.widget<Material>(
        find
            .descendant(
              of: find.byKey(ValueKey('alert-card-$id')),
              matching: find.byType(Material),
            )
            .first,
      );
      return (material.shape! as RoundedRectangleBorder).side;
    }

    expect(side('target').color, AppColors.brand);
    expect(side('other').color, isNot(AppColors.brand));
  });

  testWidgets('LTR and RTL layouts render without overflow', (tester) async {
    for (final locale in const [Locale('en'), Locale('ar')]) {
      await _setSurface(tester, width: 320);
      await tester.pumpWidget(
        _app(
          _FakeAlertsRepository(
            alerts: [
              _alert(
                alertId: 'long',
                reasonCode: 'PROFILE_INCOMPLETE',
                sourceType: AlertSourceType.profile,
                sourceId: null,
                severity: AlertSeverity.high,
              ),
              _alert(alertId: 'other', status: AlertStatus.read),
            ],
          ),
          locale: locale,
        ),
      );
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull, reason: locale.languageCode);
    }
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
    await tester.drag(
      find.byKey(const ValueKey('alerts-list')),
      const Offset(0, 300),
    );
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

Color? _cardColor(WidgetTester tester, String id) {
  return tester
      .widget<Material>(
        find
            .descendant(
              of: find.byKey(ValueKey('alert-card-$id')),
              matching: find.byType(Material),
            )
            .first,
      )
      .color;
}

Future<void> _setSurface(
  WidgetTester tester, {
  double width = 430,
  double height = 1200,
}) async {
  tester.view.physicalSize = Size(width, height);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

/// Routes an alert can open, each showing a plain marker text.
GoRouter _targetsRouter() {
  Widget marker(String text) => Scaffold(body: Text(text));
  return GoRouter(
    initialLocation: AppRoutes.alerts,
    routes: [
      GoRoute(
        path: AppRoutes.alerts,
        builder: (_, _) => AlertsPage(now: _now),
      ),
      GoRoute(
        path: AppRoutes.reportDetailsPath,
        builder: (_, state) =>
            marker('report-${state.pathParameters['reportId']}'),
      ),
      GoRoute(
        path: AppRoutes.profileEdit,
        builder: (_, _) => marker('edit-profile'),
      ),
      GoRoute(path: AppRoutes.devices, builder: (_, _) => marker('devices')),
      GoRoute(
        path: AppRoutes.mealDetailsPath,
        builder: (_, state) => marker('meal-${state.pathParameters['mealId']}'),
      ),
    ],
  );
}

Widget _app(
  AlertsRepository repository, {
  Locale locale = const Locale('en'),
  _FakeAlertsPollingScheduler? scheduler,
  Widget? page,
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
      home: page ?? AlertsPage(now: _now),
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
  _FakeAlertsRepository({List<AlertResponse>? alerts, this.getFuture})
    : _alerts = alerts ?? const [];

  List<AlertResponse> _alerts;

  /// When set, every load returns this future (e.g. a pending or failing
  /// request); null serves the current alerts.
  Future<GetAlertsResponse>? getFuture;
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
    return getFuture ?? Future.value(GetAlertsResponse(alerts: _alerts));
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
  String message = 'Review your completed report.',
  AlertSeverity severity = AlertSeverity.medium,
  AlertStatus status = AlertStatus.unread,
  AlertSourceType sourceType = AlertSourceType.medicalReport,
  String? sourceId = 'report-1',
  DateTime? createdAt,
}) {
  final created = (createdAt ?? _now.subtract(const Duration(hours: 3)))
      .toUtc();
  return AlertResponse(
    alertId: alertId,
    reasonCode: reasonCode,
    title: title,
    message: message,
    severity: severity,
    sourceType: sourceType,
    sourceId: sourceId,
    status: status,
    createdAt: created,
    readAt: status == AlertStatus.read
        ? created.add(const Duration(minutes: 30))
        : null,
    dismissedAt: status == AlertStatus.dismissed
        ? created.add(const Duration(minutes: 30))
        : null,
    updatedAt: created.add(const Duration(minutes: 30)),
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
