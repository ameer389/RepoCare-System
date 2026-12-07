import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/core/widgets/app_confirm_dialog.dart';
import 'package:mobile/core/widgets/app_info_note.dart';
import 'package:mobile/core/widgets/app_metric_tile.dart';
import 'package:mobile/core/widgets/app_segmented_tabs.dart';
import 'package:mobile/core/widgets/app_text_field.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/devices/data/medtronic_exception.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/models/medtronic_models.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/presentation/pages/devices_page.dart';
import 'package:mobile/features/devices/presentation/pages/medtronic_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/google_health_providers.dart';
import 'package:mobile/features/devices/presentation/providers/medtronic_providers.dart';
import 'package:mobile/features/devices/presentation/widgets/glucose_chart.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../devices_test_helpers.dart';
import '../google_health_fakes.dart';
import '../medtronic_fakes.dart';

void main() {
  late FakeMedtronicRepository repository;
  late List<Uri> opened;

  setUp(() {
    repository = FakeMedtronicRepository();
    opened = [];
  });

  Widget app({
    Widget page = const MedtronicPage(),
    Locale? locale,
    double textScale = 1,
    Stream<dynamic>? auth,
    DateTime Function()? clock,
    List<Override> extra = const [],
  }) {
    return ProviderScope(
      overrides: [
        ...medtronicOverrides(
          repository,
          auth: auth?.cast(),
          clock: clock,
          launcher: (uri) async {
            opened.add(uri);
            return true;
          },
        ),
        googleHealthRepositoryProvider.overrideWith(
          (ref) => FakeGoogleHealthRepository(),
        ),
        devicesRepositoryProvider.overrideWith((ref) => const _NoDevices()),
        profileOptionalDetailsBadgeProvider.overrideWith(
          (ref) => const AsyncValue.data(false),
        ),
        ...extra,
      ],
      child: MaterialApp(
        locale: locale,
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        builder: (context, child) => MediaQuery(
          data: MediaQuery.of(
            context,
          ).copyWith(textScaler: TextScaler.linear(textScale)),
          child: child!,
        ),
        home: page,
      ),
    );
  }

  Future<void> tall(WidgetTester tester) async {
    tester.view.physicalSize = const Size(430, 3200);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
  }

  Future<void> tap(WidgetTester tester, String key) async {
    final finder = find.byKey(ValueKey(key));
    await tester.ensureVisible(finder);
    await tester.tap(finder);
    await tester.pumpAndSettle();
  }

  // Connect leaves a spinner running while the browser is open, so the
  // frame never settles: pump the dialog close and the async work instead.
  Future<void> tapAndPump(WidgetTester tester, String key) async {
    await tester.tap(find.byKey(ValueKey(key)));
    for (var i = 0; i < 10; i++) {
      await tester.pump(const Duration(milliseconds: 100));
    }
  }

  AppButton button(WidgetTester tester, String key) =>
      tester.widget<AppButton>(find.byKey(ValueKey(key)));

  // The latest reading's number, as shown in the hero.
  String? latestValue(WidgetTester tester) {
    final finder = find.byKey(const ValueKey('medtronic-latest-value'));
    if (finder.evaluate().isEmpty) return null;
    return tester.widget<BidiValueUnit>(finder).value;
  }

  Finder trendFinder() => find.byWidgetPredicate(
    (w) =>
        w.key is ValueKey<String> &&
        (w.key! as ValueKey<String>).value.startsWith('medtronic-trend-'),
  );

  void connectedWithData({LatestGlucose? latest}) {
    repository
      ..status = medtronicConnectedStatus()
      ..latest = latest ?? latestReading(trend: GlucoseTrend.flat)
      ..history = {
        for (final p in GlucosePeriod.values)
          p: historyWith(p, [
            (60, 92),
            (55, 101),
            (50, 120),
            (10, 214),
            (5, 180),
          ]),
      };
  }

  group('not connected', () {
    testWidgets('shows the description and an enabled Link action', (
      tester,
    ) async {
      await tall(tester);
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(find.text('Not connected'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('device-safety-notice')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('medtronic-connected')), findsNothing);
      expect(repository.calls, ['status']);
    });

    testWidgets('Link asks only for the username and opens Medtronic sign-in', (
      tester,
    ) async {
      await tall(tester);
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      await tap(tester, 'device-primary-action');
      expect(
        find.byKey(const ValueKey('medtronic-connect-dialog')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('medtronic-password-note')),
        findsOneWidget,
      );
      // One field, and it is not a password field.
      final fields = tester.widgetList<EditableText>(find.byType(EditableText));
      expect(fields, hasLength(1));
      expect(fields.single.obscureText, isFalse);

      await tap(tester, 'medtronic-connect-continue');
      expect(find.text('Enter your CareLink username.'), findsOneWidget);
      expect(repository.usernames, isEmpty);

      await tester.enterText(
        find.byKey(const ValueKey('medtronic-username-field')),
        ' patient@example.com ',
      );
      await tapAndPump(tester, 'medtronic-connect-continue');

      expect(repository.usernames, ['patient@example.com']);
      expect(opened, [repository.authorization.url]);
      // Honest: sign-in started, not connected.
      expect(
        find.textContaining("Medtronic's sign-in page is open."),
        findsOneWidget,
      );
      expect(find.text('Not connected'), findsOneWidget);
      expect(find.text('Connected'), findsNothing);
    });

    testWidgets('cancelling the dialog does nothing', (tester) async {
      await tall(tester);
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      await tap(tester, 'device-primary-action');
      await tap(tester, 'medtronic-connect-cancel');

      expect(repository.calls, ['status']);
      expect(opened, isEmpty);
    });

    testWidgets('a disabled feature (404) shows not connected without Link', (
      tester,
    ) async {
      await tall(tester);
      repository.statusError = const MedtronicException(
        MedtronicErrorKind.notAvailable,
      );
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(find.text('Not connected'), findsOneWidget);
      expect(
        find.text('Medtronic is not available on this server yet.'),
        findsOneWidget,
      );
      final action = tester.widget<FilledButton>(
        find.descendant(
          of: find.byKey(const ValueKey('device-primary-action')),
          matching: find.byType(FilledButton),
        ),
      );
      expect(action.onPressed, isNull);
    });

    testWidgets('a network failure shows status unavailable and retries', (
      tester,
    ) async {
      await tall(tester);
      repository.statusError = const MedtronicException(
        MedtronicErrorKind.network,
      );
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(find.text('Status unavailable'), findsOneWidget);

      repository.statusError = null;
      await tester.tap(find.text('Retry'));
      await tester.pumpAndSettle();
      expect(find.text('Not connected'), findsOneWidget);
    });
  });

  group('connected', () {
    testWidgets('shows latest value, time, age and the reported trend', (
      tester,
    ) async {
      await tall(tester);
      connectedWithData();
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(find.byKey(const ValueKey('medtronic-connected')), findsOneWidget);
      expect(find.text('Connected'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('medtronic-latest-value')),
        findsOneWidget,
      );
      expect(latestValue(tester), '128');
      expect(
        tester
            .widget<BidiValueUnit>(
              find.byKey(const ValueKey('medtronic-latest-value')),
            )
            .unit,
        'mg/dL',
      );
      expect(findRendered('128 mg/dL'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('medtronic-latest-time')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('medtronic-latest-age')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('medtronic-trend-flat')),
        findsOneWidget,
      );
      expect(find.text('Steady'), findsOneWidget);
      expect(find.byKey(const ValueKey('medtronic-stale')), findsNothing);
      // The amber safety notice sits right under the latest reading.
      expect(
        noteTone(tester, 'medtronic-safety-notice'),
        AppInfoNoteTone.warning,
      );
      expect(
        tester
            .getTopLeft(find.byKey(const ValueKey('medtronic-safety-notice')))
            .dy,
        greaterThan(
          tester
              .getBottomLeft(find.byKey(const ValueKey('medtronic-latest')))
              .dy,
        ),
      );
      expect(
        tester
            .getTopLeft(find.byKey(const ValueKey('medtronic-safety-notice')))
            .dy,
        lessThan(
          tester.getTopLeft(find.byKey(const ValueKey('medtronic-history'))).dy,
        ),
      );
      expect(button(tester, 'medtronic-sync-action').onPressed, isNotNull);
      expect(
        button(tester, 'medtronic-sync-action').variant,
        AppButtonVariant.soft,
      );
    });

    testWidgets('no trend arrow when CareLink reported none', (tester) async {
      await tall(tester);
      connectedWithData(latest: latestReading());
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(latestValue(tester), '128');
      expect(trendFinder(), findsNothing);
    });

    testWidgets('an old reading is marked not current', (tester) async {
      await tall(tester);
      connectedWithData(latest: latestReading(minutesAgo: 95, stale: true));
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(find.byKey(const ValueKey('medtronic-stale')), findsOneWidget);
      expect(find.text('Not current'), findsOneWidget);
    });

    testWidgets('no reading and a failed load are shown as such, never as 0', (
      tester,
    ) async {
      await tall(tester);
      connectedWithData(latest: const LatestGlucose(stale: true));
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('medtronic-latest-empty')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('medtronic-latest-value')),
        findsNothing,
      );

      repository.latestError = const MedtronicException(
        MedtronicErrorKind.network,
      );
      await tester.pumpWidget(const SizedBox());
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('medtronic-latest-failed')),
        findsOneWidget,
      );
      expect(find.text('0'), findsNothing);
    });

    testWidgets('history defaults to 24h and switches periods', (tester) async {
      await tall(tester);
      connectedWithData();
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      AppSegmentedTabs tabs() =>
          tester.widget<AppSegmentedTabs>(find.byType(AppSegmentedTabs));
      String selected() => tabs().labels[tabs().selectedIndex];
      expect(selected(), '24h');
      expect(
        find.byKey(const ValueKey('medtronic-period-24h')),
        findsOneWidget,
      );
      expect(find.byType(GlucoseChart), findsOneWidget);

      await tap(tester, 'medtronic-period-3h');

      expect(selected(), '3h');
      expect(tabs().enabled, isTrue);
      expect(repository.calls.last, 'history:3h');
    });

    testWidgets('tapping the chart shows the nearest real reading', (
      tester,
    ) async {
      await tall(tester);
      connectedWithData();
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(
        find.byKey(const ValueKey('glucose-chart-selection')),
        findsNothing,
      );
      final chart = find.byKey(const ValueKey('glucose-chart'));
      await tester.ensureVisible(chart);
      // The plot ends 8 px before the chart's right edge, at the newest time.
      await tester.tapAt(tester.getTopRight(chart) + const Offset(-4, 50));
      await tester.pumpAndSettle();

      expect(
        find.byKey(const ValueKey('glucose-chart-selection')),
        findsOneWidget,
      );
      final selection = find.descendant(
        of: chart,
        matching: find.byKey(const ValueKey('glucose-chart-selection')),
      );
      expect(selection, findsOneWidget);
      expect(
        withoutBidiMarks(tester.widget<Text>(selection).data!),
        contains('180 mg/dL'),
      );
    });

    testWidgets('empty history and statistics say so', (tester) async {
      await tall(tester);
      repository.status = medtronicConnectedStatus();
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(
        find.byKey(const ValueKey('medtronic-history-empty')),
        findsOneWidget,
      );
      expect(find.byType(GlucoseChart), findsNothing);
      expect(
        find.byKey(const ValueKey('medtronic-statistics-empty')),
        findsOneWidget,
      );
    });

    testWidgets('a failed history load offers a retry', (tester) async {
      await tall(tester);
      connectedWithData();
      repository.failingHistory = {GlucosePeriod.hours24};
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(
        find.byKey(const ValueKey('medtronic-history-error')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('medtronic-stat-min')), findsNothing);

      repository.failingHistory = {};
      await tap(tester, 'medtronic-history-retry');

      expect(find.byType(GlucoseChart), findsOneWidget);
    });

    testWidgets('statistics show backend values and the estimate notes', (
      tester,
    ) async {
      await tall(tester);
      connectedWithData();
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      String tile(String key) =>
          tester.widget<AppMetricTile>(find.byKey(ValueKey(key))).value;
      expect(tile('medtronic-stat-min'), '92');
      expect(tile('medtronic-stat-average'), '141.5');
      expect(tile('medtronic-stat-max'), '214');
      // The unit is shown once, in the card header.
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('medtronic-statistics')),
          matching: findRendered('mg/dL'),
        ),
        findsOneWidget,
      );

      String legend(String key) => withoutBidiMarks(
        tester
            .widgetList<RichText>(
              find.descendant(
                of: find.byKey(ValueKey(key)),
                matching: find.byType(RichText),
              ),
            )
            .map((t) => t.text.toPlainText())
            .join(' '),
      );
      expect(legend('medtronic-stat-in-range'), contains('75%'));
      expect(legend('medtronic-stat-above'), contains('25%'));
      expect(legend('medtronic-stat-below'), contains('0%'));

      // The bar is drawn from the same percentages: no part for 0%.
      expect(find.byKey(const ValueKey('medtronic-range-bar')), findsOneWidget);
      final inRange = tester.getSize(
        find.byKey(const ValueKey('medtronic-stat-in-range-bar')),
      );
      final above = tester.getSize(
        find.byKey(const ValueKey('medtronic-stat-above-bar')),
      );
      expect(inRange.width / above.width, closeTo(3, 0.3));
      expect(
        find.byKey(const ValueKey('medtronic-stat-below-bar')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('medtronic-range-note')),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('medtronic-coverage')), findsOneWidget);
      expect(find.textContaining('31.3%'), findsOneWidget);
    });

    testWidgets('manual sync reports 429 with the wait and 409 in progress', (
      tester,
    ) async {
      await tall(tester);
      connectedWithData();
      repository.syncError = const MedtronicException(
        MedtronicErrorKind.throttled,
        retryAfter: Duration(seconds: 30),
      );
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      await tap(tester, 'medtronic-sync-action');
      expect(
        find.text('Synced moments ago. Try again in 30 s.'),
        findsOneWidget,
      );
      expect(
        noteTone(tester, 'medtronic-sync-feedback'),
        AppInfoNoteTone.warning,
      );

      repository.syncError = const MedtronicException(
        MedtronicErrorKind.syncInProgress,
      );
      await tap(tester, 'medtronic-sync-action');
      expect(
        find.text('A sync is already running. Try again shortly.'),
        findsOneWidget,
      );
    });

    testWidgets('disconnect needs confirmation and keeps history', (
      tester,
    ) async {
      await tall(tester);
      connectedWithData();
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(
        button(tester, 'medtronic-disconnect-action').variant,
        AppButtonVariant.destructiveSoft,
      );
      await tap(tester, 'medtronic-disconnect-action');
      expect(find.text('Disconnect Medtronic?'), findsOneWidget);
      expect(
        tester
            .widget<AppConfirmDialog>(
              find.byKey(const ValueKey('medtronic-disconnect-dialog')),
            )
            .destructive,
        isTrue,
      );
      await tap(tester, 'medtronic-disconnect-cancel');
      expect(repository.calls, isNot(contains('disconnect')));

      await tap(tester, 'medtronic-disconnect-action');
      await tap(tester, 'medtronic-disconnect-confirm');

      expect(repository.calls, contains('disconnect'));
      expect(find.text('Disconnected'), findsWidgets);
      expect(
        find.byKey(const ValueKey('medtronic-disconnected-banner')),
        findsOneWidget,
      );
      expect(find.byType(GlucoseChart), findsOneWidget);
      expect(
        find.byKey(const ValueKey('medtronic-reconnect-action')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('medtronic-disconnect-action')),
        findsNothing,
      );
      expect(button(tester, 'medtronic-sync-action').onPressed, isNull);
    });
  });

  testWidgets(
    'needs reauth keeps history and reconnects with the username only',
    (tester) async {
      await tall(tester);
      connectedWithData();
      repository.status = needsReauthStatus;
      await tester.pumpWidget(app());
      await tester.pumpAndSettle();

      expect(
        find.byKey(const ValueKey('medtronic-reauth-banner')),
        findsOneWidget,
      );
      expect(find.byType(GlucoseChart), findsOneWidget);
      expect(button(tester, 'medtronic-sync-action').onPressed, isNull);

      await tap(tester, 'medtronic-reconnect-action');
      expect(
        tester.widget<AppInfoNote>(
          find.byKey(const ValueKey('medtronic-password-note')),
        ),
        isNotNull,
      );
      expect(
        tester
            .widget<AppTextField>(
              find.byKey(const ValueKey('medtronic-username-field')),
            )
            .textDirection,
        TextDirection.ltr,
      );
      await tester.enterText(
        find.byKey(const ValueKey('medtronic-username-field')),
        'patient@example.com',
      );
      await tapAndPump(tester, 'medtronic-connect-continue');

      expect(repository.usernames, ['patient@example.com']);
      expect(opened, hasLength(1));
      expect(button(tester, 'medtronic-reconnect-action').onPressed, isNull);
    },
  );

  testWidgets('an account switch never shows the previous user\'s readings', (
    tester,
  ) async {
    await tall(tester);
    final auth = FakeAuth('user-a');
    addTearDown(auth.dispose);
    connectedWithData(latest: latestReading(value: 211));
    await tester.pumpWidget(app(auth: auth.stream));
    await tester.pumpAndSettle();
    expect(latestValue(tester), '211');

    repository
      ..status = FakeMedtronicRepository.notConnected
      ..latest = null
      ..history = {};
    auth.signIn('user-b');
    await tester.pumpAndSettle();

    expect(latestValue(tester), isNull);
    expect(findRenderedContaining('211'), findsNothing);
    expect(find.byKey(const ValueKey('medtronic-connected')), findsNothing);
    expect(find.text('Not connected'), findsOneWidget);

    auth.signOut();
    await tester.pumpAndSettle();
    expect(latestValue(tester), isNull);
    expect(findRenderedContaining('211'), findsNothing);
    expect(find.byKey(const ValueKey('medtronic-connected')), findsNothing);
  });

  testWidgets('a disconnect confirmed after an account switch does nothing', (
    tester,
  ) async {
    await tall(tester);
    final auth = FakeAuth('user-a');
    addTearDown(auth.dispose);
    connectedWithData();
    await tester.pumpWidget(app(auth: auth.stream));
    await tester.pumpAndSettle();

    await tap(tester, 'medtronic-disconnect-action');
    expect(
      find.byKey(const ValueKey('medtronic-disconnect-dialog')),
      findsOneWidget,
    );

    // The account changes while the confirmation is still open.
    repository.status = medtronicConnectedStatus();
    auth.signIn('user-b');
    await tester.pumpAndSettle();
    await tap(tester, 'medtronic-disconnect-confirm');

    expect(repository.calls, isNot(contains('disconnect')));
  });

  testWidgets('Devices hub shows the Medtronic connection status', (
    tester,
  ) async {
    await tall(tester);
    repository.status = medtronicConnectedStatus();
    await tester.pumpWidget(app(page: const DevicesPage()));
    await tester.pumpAndSettle();

    expect(
      find.descendant(
        of: find.byKey(const ValueKey('device-source-medtronic')),
        matching: find.text('Connected'),
      ),
      findsOneWidget,
    );
    // The hub needs the status only, never glucose values.
    expect(repository.calls, everyElement('status'));
  });

  testWidgets('Arabic renders and fits a narrow phone with large text', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 3200);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    for (final status in [
      medtronicConnectedStatus(),
      needsReauthStatus,
      disconnectedStatus,
    ]) {
      connectedWithData(
        latest: latestReading(trend: GlucoseTrend.doubleUp, stale: true),
      );
      repository.status = status;
      for (final locale in const [Locale('ar'), Locale('en')]) {
        await tester.pumpWidget(const SizedBox());
        await tester.pumpWidget(app(locale: locale, textScale: 1.3));
        await tester.pumpAndSettle();
        expect(
          tester.takeException(),
          isNull,
          reason: '${status.status} $locale',
        );
      }
    }
    await tester.pumpWidget(const SizedBox());
    await tester.pumpWidget(app(locale: const Locale('ar')));
    await tester.pumpAndSettle();
    expect(find.text('آخر قراءة للجلوكوز'), findsOneWidget);
    expect(find.text('غير حديثة'), findsOneWidget);
  });

  group('first sync and freshness', () {
    // Widget tests run on fake time: fast polling, at most 3 checks.
    final fastPolling = medtronicFirstSyncPollingProvider.overrideWithValue(
      const MedtronicFirstSyncPolling(
        interval: Duration(milliseconds: 100),
        maxAttempts: 3,
      ),
    );
    int statusCalls() =>
        repository.calls.where((call) => call == 'status').length;

    Future<void> settleData(WidgetTester tester) async {
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 50));
    }

    MedtronicStatus syncedStatus({required bool automatic}) => MedtronicStatus(
      status: MedtronicConnectionStatus.connected,
      connectedAt: medtronicTestNow.subtract(const Duration(days: 1)),
      lastSyncAt: medtronicTestNow.subtract(const Duration(minutes: 3)),
      lastSyncResult: 'SUCCESS',
      automaticSync: automatic,
    );

    testWidgets(
      'a new connection shows "Fetching your first readings" until they arrive',
      (tester) async {
        await tall(tester);
        repository.status = awaitingFirstSyncStatus();
        await tester.pumpWidget(app(extra: [fastPolling]));
        await settleData(tester);

        expect(
          find.byKey(const ValueKey('medtronic-first-sync-pending')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('medtronic-latest-pending')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('medtronic-latest-empty')),
          findsNothing,
        );
        expect(button(tester, 'medtronic-sync-action').onPressed, isNotNull);

        // The backend scheduler stores the first readings.
        connectedWithData(latest: latestReading());
        repository.status = syncedStatus(automatic: true);
        await tester.pump(const Duration(milliseconds: 150));
        await settleData(tester);

        expect(
          find.byKey(const ValueKey('medtronic-first-sync-pending')),
          findsNothing,
        );
        expect(
          find.byKey(const ValueKey('medtronic-latest-value')),
          findsOneWidget,
        );
        expect(find.byType(GlucoseChart), findsOneWidget);
      },
    );

    testWidgets(
      'with automatic sync off: no syncing state, no polling, and a clear manual hint',
      (tester) async {
        await tall(tester);
        repository.status = awaitingFirstSyncStatus(automatic: false);
        await tester.pumpWidget(app(extra: [fastPolling]));
        await settleData(tester);
        final before = statusCalls();

        expect(
          find.byKey(const ValueKey('medtronic-first-sync-manual')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('medtronic-first-sync-pending')),
          findsNothing,
        );
        expect(
          find.byKey(const ValueKey('medtronic-sync-manual-only')),
          findsOneWidget,
        );
        expect(
          find.text(
            'Automatic sync is off. Readings update only when you tap Sync now.',
          ),
          findsOneWidget,
        );

        await tester.pump(const Duration(seconds: 2));
        expect(statusCalls(), before);
      },
    );

    testWidgets(
      'a first sync that takes too long says so and keeps Sync now available',
      (tester) async {
        await tall(tester);
        repository.status = awaitingFirstSyncStatus();
        await tester.pumpWidget(app(extra: [fastPolling]));
        await settleData(tester);

        for (var i = 0; i < 5; i++) {
          await tester.pump(const Duration(milliseconds: 100));
        }
        await settleData(tester);

        expect(
          find.byKey(const ValueKey('medtronic-first-sync-slow')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('medtronic-first-sync-pending')),
          findsNothing,
        );
        expect(button(tester, 'medtronic-sync-action').onPressed, isNotNull);
      },
    );

    testWidgets(
      'the automatic-sync message appears only when the backend syncs automatically',
      (tester) async {
        await tall(tester);
        connectedWithData();
        repository.status = syncedStatus(automatic: true);
        await tester.pumpWidget(app());
        await tester.pumpAndSettle();
        expect(
          find.byKey(const ValueKey('medtronic-sync-automatic')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('medtronic-sync-manual-only')),
          findsNothing,
        );
        expect(
          find.byKey(const ValueKey('medtronic-first-sync-pending')),
          findsNothing,
        );

        await tester.pumpWidget(const SizedBox());
        repository.status = syncedStatus(automatic: false);
        await tester.pumpWidget(app());
        await tester.pumpAndSettle();
        expect(
          find.byKey(const ValueKey('medtronic-sync-manual-only')),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('medtronic-sync-automatic')),
          findsNothing,
        );
      },
    );

    testWidgets(
      'the reading age updates every minute and turns stale while the screen is open',
      (tester) async {
        await tall(tester);
        var now = medtronicTestNow;
        connectedWithData(latest: latestReading(minutesAgo: 4));
        await tester.pumpWidget(app(clock: () => now));
        await tester.pumpAndSettle();
        expect(find.text('4 minutes ago'), findsOneWidget);
        expect(find.byKey(const ValueKey('medtronic-stale')), findsNothing);

        now = now.add(const Duration(minutes: 12));
        await tester.pump(const Duration(minutes: 1));
        await tester.pump();

        expect(find.text('16 minutes ago'), findsOneWidget);
        expect(find.byKey(const ValueKey('medtronic-stale')), findsOneWidget);
      },
    );

    testWidgets(
      'a pump time slightly in the future shows as just now, not stale',
      (tester) async {
        await tall(tester);
        connectedWithData(latest: latestReading(minutesAgo: -2));
        await tester.pumpWidget(app());
        await tester.pumpAndSettle();

        expect(find.text('Just now'), findsOneWidget);
        expect(find.byKey(const ValueKey('medtronic-stale')), findsNothing);
      },
    );

    testWidgets('leaving the screen stops the age timer and the polling', (
      tester,
    ) async {
      await tall(tester);
      repository.status = awaitingFirstSyncStatus();
      await tester.pumpWidget(app(extra: [fastPolling]));
      await settleData(tester);

      await tester.pumpWidget(const SizedBox());
      final before = statusCalls();
      await tester.pump(const Duration(minutes: 2));

      expect(statusCalls(), before);
      // flutter_test also fails the test if any timer were still pending here.
    });
  });

  testWidgets(
    'after a confirmed sign-in the screen shows Connected and RepoCare returns once',
    (tester) async {
      await tall(tester);
      var returns = 0;
      final extra = [
        medtronicSignInWatchProvider.overrideWithValue(
          const MedtronicSignInWatch(
            interval: Duration(milliseconds: 100),
            maxChecks: 20,
          ),
        ),
        medtronicReturnToAppProvider.overrideWithValue(() async {
          returns++;
          return true;
        }),
      ];
      await tester.pumpWidget(app(extra: extra));
      await tester.pumpAndSettle();

      await tap(tester, 'device-primary-action');
      await tester.enterText(
        find.byKey(const ValueKey('medtronic-username-field')),
        'patient@example.com',
      );
      await tapAndPump(tester, 'medtronic-connect-continue');
      expect(opened, hasLength(1));
      expect(returns, 0);
      expect(find.text('Medtronic is connected.'), findsNothing);

      // The backend completes the sign-in (emulator capture) and stores the connection.
      connectedWithData();
      for (var i = 0; i < 5; i++) {
        await tester.pump(const Duration(milliseconds: 100));
      }
      await tester.pump();

      expect(find.byKey(const ValueKey('medtronic-connected')), findsOneWidget);
      expect(find.text('Medtronic is connected.'), findsOneWidget);
      expect(returns, 1);
      expect(opened, hasLength(1));
    },
  );

  group('chart gaps', () {
    GlucoseReading at(int minute) => GlucoseReading(
      recordedAt: medtronicTestNow.add(Duration(minutes: minute)),
      value: 100,
    );

    test('readings further apart than 15 minutes are not joined', () {
      final segments = glucoseSegments([
        at(0),
        at(5),
        at(10),
        at(40),
        at(45),
        at(90),
      ]);
      expect(segments.map((s) => s.length), [3, 2, 1]);
    });

    test('exactly 15 minutes apart is still one line', () {
      expect(glucoseSegments([at(0), at(15)]), hasLength(1));
      expect(glucoseSegments([at(0), at(16)]), hasLength(2));
      expect(glucoseSegments(const []), isEmpty);
    });
  });
}

class _NoDevices implements DevicesRepository {
  const _NoDevices();

  @override
  Future<GetDevicesResponse> getDevices() async => const GetDevicesResponse();
}
