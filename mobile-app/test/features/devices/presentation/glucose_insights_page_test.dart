import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/app_segmented_tabs.dart';
import 'package:mobile/features/devices/data/models/get_devices_response.dart';
import 'package:mobile/features/devices/data/models/glucose_models.dart';
import 'package:mobile/features/devices/data/nightscout_exception.dart';
import 'package:mobile/features/devices/data/repositories/devices_repository.dart';
import 'package:mobile/features/devices/presentation/pages/glucose_data_sources_page.dart';
import 'package:mobile/features/devices/presentation/pages/glucose_insights_page.dart';
import 'package:mobile/features/devices/presentation/pages/nightscout_setup_guide_page.dart';
import 'package:mobile/features/devices/presentation/providers/devices_providers.dart';
import 'package:mobile/features/devices/presentation/providers/glucose_data_providers.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';
import 'package:mobile/features/devices/presentation/widgets/glucose_chart.dart';
import 'package:mobile/features/devices/presentation/widgets/nightscout_connect_form.dart';
import 'package:mobile/features/devices/presentation/widgets/nightscout_formatting.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

import '../glucose_data_fakes.dart';
import '../nightscout_fakes.dart';

// All readings, sites and keys here are synthetic.
final _now = DateTime.utc(2026, 12, 1, 9, 56);
const _key = 'synthetic-key-0001';

void main() {
  group('connection form', () {
    testWidgets('shows URL and masked access key fields, the read-only note, '
        'and the setup link below Connect; no setup steps on this screen', (
      tester,
    ) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _app(FakeNightscoutRepository(), page: _sourcesPage),
      );
      await tester.pumpAndSettle();

      expect(find.text('Glucose Insights'), findsWidgets);
      expect(find.text('Not connected'), findsOneWidget);
      expect(find.text('Nightscout URL'), findsOneWidget);
      expect(find.text('Access Key'), findsOneWidget);
      expect(find.textContaining('Password'), findsNothing);
      expect(
        find.text('Use a read-only access key (role "readable").'),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('device-data-glucose')), findsOneWidget);
      // Setup instructions live only in the guide.
      expect(find.text('How it works'), findsNothing);
      expect(find.byKey(const ValueKey('nightscout-guide')), findsNothing);

      final urlField = tester.widget<TextField>(
        find.descendant(
          of: find.byKey(const ValueKey('nightscout-site-url')),
          matching: find.byType(TextField),
        ),
      );
      expect(urlField.keyboardType, TextInputType.url);

      TextField keyField() => tester.widget<TextField>(
        find.descendant(
          of: find.byKey(const ValueKey('nightscout-access-key')),
          matching: find.byType(TextField),
        ),
      );
      expect(keyField().obscureText, isTrue);
      await tester.tap(
        find.byKey(const ValueKey('nightscout-access-key-toggle')),
      );
      await tester.pump();
      expect(keyField().obscureText, isFalse);
      await tester.tap(
        find.byKey(const ValueKey('nightscout-access-key-toggle')),
      );
      await tester.pump();
      expect(keyField().obscureText, isTrue);

      final connect = tester.getRect(
        find.byKey(const ValueKey('nightscout-connect')),
      );
      final link = tester.getRect(
        find.byKey(const ValueKey('nightscout-setup-guide-link')),
      );
      expect(find.text('How to set up Nightscout?'), findsOneWidget);
      expect(link.top, greaterThanOrEqualTo(connect.bottom));
    });

    testWidgets('empty fields are explained and nothing is sent', (
      tester,
    ) async {
      await _setSurface(tester);
      final repository = FakeNightscoutRepository();
      await tester.pumpWidget(_app(repository, page: _sourcesPage));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('nightscout-connect')));
      await tester.pumpAndSettle();

      expect(find.text('Enter your Nightscout URL.'), findsOneWidget);
      expect(find.text('Enter your access key.'), findsOneWidget);
      expect(repository.calls, isNot(contains('connect')));
    });

    testWidgets('connecting sends the trimmed URL and key, then shows the '
        'connected screen', (tester) async {
      await _setSurface(tester);
      final repository = FakeNightscoutRepository();
      await tester.pumpWidget(_app(repository, page: _sourcesPage));
      await tester.pumpAndSettle();

      await tester.enterText(
        find.byKey(const ValueKey('nightscout-site-url')),
        '  https://demo.eu.nightscoutpro.com  ',
      );
      await tester.enterText(
        find.byKey(const ValueKey('nightscout-access-key')),
        _key,
      );
      await tester.tap(find.byKey(const ValueKey('nightscout-connect')));
      await tester.pumpAndSettle();

      expect(repository.connectedSiteUrls, [
        'https://demo.eu.nightscoutpro.com',
      ]);
      expect(
        find.byKey(const ValueKey('nightscout-connected')),
        findsOneWidget,
      );
      expect(
        find.text(
          'Nightscout connected. The first sync may take a few minutes.',
        ),
        findsOneWidget,
      );
      expect(find.text('Syncing…'), findsOneWidget);
      expect(find.text('Not synced yet'), findsOneWidget);
      // The key is never rendered anywhere after connecting.
      expect(find.text(_key), findsNothing);
    });

    testWidgets('contract error codes are shown as clear messages', (
      tester,
    ) async {
      await _setSurface(tester);
      const cases = {
        NightscoutErrorKind.siteNotAllowed:
            'Only Nightscout Pro sites (HTTPS) are supported for now.',
        NightscoutErrorKind.accessKeyNotReadOnly:
            'This key can change data. Create a key with only the "readable" role.',
        NightscoutErrorKind.accessKeyRejected:
            "Nightscout didn't accept this access key. It may be wrong, revoked or expired.",
      };
      for (final MapEntry(key: kind, value: message) in cases.entries) {
        final repository = FakeNightscoutRepository(
          connectError: NightscoutException(kind),
        );
        await tester.pumpWidget(const SizedBox());
        await tester.pumpWidget(_app(repository, page: _sourcesPage));
        await tester.pumpAndSettle();

        await tester.enterText(
          find.byKey(const ValueKey('nightscout-site-url')),
          'https://demo.nightscoutpro.com',
        );
        await tester.enterText(
          find.byKey(const ValueKey('nightscout-access-key')),
          _key,
        );
        await tester.tap(find.byKey(const ValueKey('nightscout-connect')));
        await tester.pumpAndSettle();

        expect(
          find.descendant(
            of: find.byKey(const ValueKey('nightscout-connect-error')),
            matching: find.text(message),
          ),
          findsOneWidget,
          reason: kind.name,
        );
        expect(
          find.byKey(const ValueKey('nightscout-connected')),
          findsNothing,
        );
      }
    });

    testWidgets('the key field is cleared after a successful connect only', (
      tester,
    ) async {
      var accept = false;
      await tester.pumpWidget(
        _bare(
          NightscoutConnectForm(
            onSubmit: (_, _) async => accept,
            onOpenGuide: () {},
          ),
        ),
      );
      await tester.enterText(
        find.byKey(const ValueKey('nightscout-site-url')),
        'https://demo.nightscoutpro.com',
      );
      await tester.enterText(
        find.byKey(const ValueKey('nightscout-access-key')),
        _key,
      );
      TextEditingController? keyController() => tester
          .widget<TextField>(
            find.descendant(
              of: find.byKey(const ValueKey('nightscout-access-key')),
              matching: find.byType(TextField),
            ),
          )
          .controller;

      await tester.tap(find.byKey(const ValueKey('nightscout-connect')));
      await tester.pumpAndSettle();
      expect(keyController()?.text, _key);

      accept = true;
      await tester.tap(find.byKey(const ValueKey('nightscout-connect')));
      await tester.pumpAndSettle();
      expect(keyController()?.text, isEmpty);
    });

    testWidgets('404 shows "not available" without a form or retry loop', (
      tester,
    ) async {
      await _setSurface(tester);
      final repository = FakeNightscoutRepository(
        statusError: const NightscoutException(
          NightscoutErrorKind.notAvailable,
        ),
      );
      await tester.pumpWidget(_app(repository, page: _sourcesPage));
      await tester.pumpAndSettle();

      // Nightscout is off on this backend; the CSV import stays offered.
      expect(
        find.byKey(const ValueKey('nightscout-connect-form')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('carelink-import-entry')),
        findsOneWidget,
      );
      expect(find.text('Retry'), findsNothing);
      expect(find.text('Not connected'), findsOneWidget);
      expect(repository.calls, ['status']);
    });

    testWidgets('setup link opens the guide', (tester) async {
      await _setSurface(tester);
      final router = GoRouter(
        initialLocation: AppRoutes.devicesGlucoseInsightsSources,
        routes: [
          GoRoute(
            path: AppRoutes.devicesGlucoseInsightsSources,
            builder: (_, _) => const GlucoseDataSourcesPage(),
          ),
          GoRoute(
            path: AppRoutes.devicesGlucoseInsightsGuide,
            builder: (_, _) => const NightscoutSetupGuidePage(),
          ),
        ],
      );
      await tester.pumpWidget(
        _scope(
          FakeNightscoutRepository(),
          MaterialApp.router(
            routerConfig: router,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
          ),
        ),
      );
      await tester.pumpAndSettle();

      await tester.tap(
        find.byKey(const ValueKey('nightscout-setup-guide-link')),
      );
      await tester.pumpAndSettle();
      expect(find.byType(NightscoutSetupGuidePage), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
      await tester.pumpAndSettle();
      expect(find.byType(GlucoseDataSourcesPage), findsOneWidget);
    });
  });

  group('connected view', () {
    testWidgets('shows the latest reading with its measurement time, a '
        'separate last sync time, the chart and no statistics', (tester) async {
      await _setSurface(tester);
      final repository = FakeNightscoutRepository(
        statusJson: nightscoutStatus(),
        glucoseJson: nightscoutGlucose(_now),
      );
      await tester.pumpWidget(_app(repository));
      await tester.pumpAndSettle();

      // Overview: the latest reading and the chart.
      expect(find.byKey(const ValueKey('glucose-overview')), findsOneWidget);
      expect(find.text('128 mg/dL'), findsOneWidget);
      // A direction reported by the uploader is not computed or verified by
      // RepoCare, so no trend arrow or label is shown.
      expect(find.text('Steady'), findsNothing);
      expect(
        find.byKey(const ValueKey('nightscout-reading-current')),
        findsOneWidget,
      );
      expect(find.text('Current'), findsOneWidget);
      expect(find.text('6 minutes ago'), findsOneWidget);
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('nightscout-latest-time')))
            .data,
        startsWith('Measured '),
      );
      expect(find.byType(GlucoseChart), findsOneWidget);
      // The reading and the chart carry no statistics; evidence-based
      // highlights are a separate section below them.
      for (final word in ['Average', 'average', 'Time in range', '%']) {
        for (final key in ['nightscout-latest', 'glucose-history']) {
          expect(
            find.descendant(
              of: find.byKey(ValueKey(key)),
              matching: find.textContaining(word),
            ),
            findsNothing,
            reason: '$key: $word',
          );
        }
      }
      // The chart comes from the shared, source-aware history.
      expect(repository.calls, ['status']);

      // Data Sources: the separate last sync time, the site and the notices.
      await tester.pumpWidget(_app(repository, page: _sourcesPage));
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('nightscout-connected')),
        findsOneWidget,
      );
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('nightscout-last-sync')))
            .data,
        startsWith('Last successful sync '),
      );
      expect(find.text('demo.nightscoutpro.com'), findsOneWidget);
      expect(
        find.text('RepoCare also syncs automatically in the background.'),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('nightscout-safety-notice')),
        findsOneWidget,
      );
    });

    testWidgets('period choices reload the history', (tester) async {
      await _setSurface(tester);
      final repository = FakeNightscoutRepository(
        statusJson: nightscoutStatus(),
        glucoseJson: nightscoutGlucose(_now),
      );
      await tester.pumpWidget(_app(repository));
      await tester.pumpAndSettle();

      for (final label in ['3 h', '6 h', '12 h', '24 h']) {
        expect(find.text(label), findsOneWidget);
      }
      await tester.ensureVisible(
        find.byKey(const ValueKey('glucose-period-6h')),
      );
      await tester.tap(find.byKey(const ValueKey('glucose-period-6h')));
      await tester.pumpAndSettle();
      expect(_lastGlucose!.calls.last, 'history:6h');
      final periods = tester.widget<AppSegmentedTabs>(
        find.byKey(const ValueKey('glucose-periods')),
      );
      expect(
        periods.selectedIndex,
        GlucosePeriod.values.indexOf(GlucosePeriod.hours6),
      );
    });

    testWidgets('an old reading is marked not current, never as live', (
      tester,
    ) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _app(
          FakeNightscoutRepository(
            statusJson: nightscoutStatus(
              state: 'STALE',
              readingAt: '2026-12-01T09:30:00Z',
            ),
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(find.text('Not current'), findsOneWidget);
      expect(find.text('Current'), findsNothing);
      expect(find.text('26 minutes ago'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('nightscout-not-current-hint')),
        findsOneWidget,
      );
      // The connection state is stated on Overview next to the reading.
      expect(
        tester
            .widget<Text>(
              find.byKey(const ValueKey('glucose-overview-nightscout-stale')),
            )
            .data,
        'Nightscout: Connected, but the newest reading is not current',
      );
    });

    testWidgets('an older reading is not current even if the server still '
        'says SYNCED', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _app(
          FakeNightscoutRepository(
            statusJson: nightscoutStatus(readingAt: '2026-12-01T07:50:00Z'),
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(find.text('Not current'), findsOneWidget);
      expect(find.text('2 hours ago'), findsOneWidget);
    });

    testWidgets('a STALE state is not current even with a recent time', (
      tester,
    ) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _app(
          FakeNightscoutRepository(
            statusJson: nightscoutStatus(state: 'STALE'),
          ),
        ),
      );
      await tester.pumpAndSettle();
      expect(find.text('Not current'), findsOneWidget);
    });

    testWidgets('NO_DATA is shown honestly', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _app(
          FakeNightscoutRepository(
            statusJson: nightscoutStatus(state: 'NO_DATA', readingAt: null),
          ),
          glucose: FakeGlucoseDataRepository(),
        ),
      );
      await tester.pumpAndSettle();

      expect(find.byKey(const ValueKey('nightscout-no-data')), findsOneWidget);
      expect(find.text('No glucose readings in this period.'), findsOneWidget);
      // No value is shown or defaulted.
      expect(
        find.byKey(const ValueKey('nightscout-latest-value')),
        findsNothing,
      );
      expect(find.text('Current'), findsNothing);
      expect(find.byType(GlucoseChart), findsNothing);
    });

    testWidgets('AUTH_FAILED keeps the data and offers a reconnect form', (
      tester,
    ) async {
      await _setSurface(tester);
      final repository = FakeNightscoutRepository(
        statusJson: nightscoutStatus(state: 'AUTH_FAILED'),
        glucoseJson: nightscoutGlucose(_now),
        statusAfterConnect: nightscoutStatus(),
      );
      // Overview keeps the stored data visible.
      await tester.pumpWidget(_app(repository));
      await tester.pumpAndSettle();
      expect(find.text('128 mg/dL'), findsOneWidget);
      expect(find.byType(GlucoseChart), findsOneWidget);
      expect(
        find.byKey(const ValueKey('glucose-overview-nightscout-authFailed')),
        findsOneWidget,
      );

      await tester.pumpWidget(_app(repository, page: _sourcesPage));
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('nightscout-auth-failed')),
        findsOneWidget,
      );
      expect(find.text('Reconnect required'), findsOneWidget);
      final urlField = tester.widget<TextField>(
        find.descendant(
          of: find.byKey(const ValueKey('nightscout-site-url')),
          matching: find.byType(TextField),
        ),
      );
      expect(urlField.controller?.text, 'https://demo.nightscoutpro.com');
      final sync = tester.widget<FilledButton>(
        find.descendant(
          of: find.byKey(const ValueKey('nightscout-sync-now')),
          matching: find.byType(FilledButton),
        ),
      );
      expect(sync.onPressed, isNull);

      await tester.enterText(
        find.byKey(const ValueKey('nightscout-access-key')),
        _key,
      );
      await tester.tap(find.byKey(const ValueKey('nightscout-connect')));
      await tester.pumpAndSettle();

      expect(
        find.byKey(const ValueKey('nightscout-auth-failed')),
        findsNothing,
      );
      expect(find.text('Synced'), findsWidgets);
      expect(repository.calls, contains('connect'));
    });

    testWidgets('Sync now handles throttling with Retry-After and '
        'SYNC_IN_PROGRESS', (tester) async {
      await _setSurface(tester);
      final repository = FakeNightscoutRepository(
        statusJson: nightscoutStatus(),
        syncError: const NightscoutException(
          NightscoutErrorKind.throttled,
          retryAfter: Duration(seconds: 42),
        ),
      );
      await tester.pumpWidget(_app(repository, page: _sourcesPage));
      await tester.pumpAndSettle();

      await tester.ensureVisible(
        find.byKey(const ValueKey('nightscout-sync-now')),
      );
      await tester.tap(find.byKey(const ValueKey('nightscout-sync-now')));
      await tester.pumpAndSettle();
      expect(
        find.text('Please wait 42 seconds before syncing again.'),
        findsOneWidget,
      );

      repository.syncError = const NightscoutException(
        NightscoutErrorKind.syncInProgress,
      );
      await tester.tap(find.byKey(const ValueKey('nightscout-sync-now')));
      await tester.pumpAndSettle();
      expect(
        find.text('A sync is already running. Try again shortly.'),
        findsOneWidget,
      );

      repository.syncError = null;
      await tester.tap(find.byKey(const ValueKey('nightscout-sync-now')));
      await tester.pumpAndSettle();
      expect(find.text('Sync complete.'), findsOneWidget);
    });

    testWidgets('Sync now is disabled while running', (tester) async {
      await _setSurface(tester);
      final completer = Completer<void>();
      final repository = FakeNightscoutRepository(
        statusJson: nightscoutStatus(),
        syncCompleter: completer,
      );
      await tester.pumpWidget(_app(repository, page: _sourcesPage));
      await tester.pumpAndSettle();

      await tester.ensureVisible(
        find.byKey(const ValueKey('nightscout-sync-now')),
      );
      await tester.tap(find.byKey(const ValueKey('nightscout-sync-now')));
      await tester.pump();
      await tester.tap(find.byKey(const ValueKey('nightscout-sync-now')));
      await tester.pump();
      expect(repository.calls.where((c) => c == 'sync'), hasLength(1));

      completer.complete();
      await tester.pumpAndSettle();
    });

    testWidgets('disconnect asks for confirmation and keeps stored data', (
      tester,
    ) async {
      await _setSurface(tester);
      final repository = FakeNightscoutRepository(
        statusJson: nightscoutStatus(),
      );
      await tester.pumpWidget(_app(repository, page: _sourcesPage));
      await tester.pumpAndSettle();

      await tester.ensureVisible(
        find.byKey(const ValueKey('nightscout-disconnect')),
      );
      await tester.tap(find.byKey(const ValueKey('nightscout-disconnect')));
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('nightscout-disconnect-dialog')),
        findsOneWidget,
      );
      expect(
        find.text(
          'RepoCare will delete your access key and stop syncing. Glucose '
          'readings already stored stay in RepoCare.',
        ),
        findsOneWidget,
      );

      await tester.tap(
        find.byKey(const ValueKey('nightscout-disconnect-cancel')),
      );
      await tester.pumpAndSettle();
      expect(repository.calls, isNot(contains('disconnect')));
      expect(
        find.byKey(const ValueKey('nightscout-connected')),
        findsOneWidget,
      );

      await tester.tap(find.byKey(const ValueKey('nightscout-disconnect')));
      await tester.pumpAndSettle();
      await tester.tap(
        find.byKey(const ValueKey('nightscout-disconnect-confirm')),
      );
      await tester.pumpAndSettle();

      expect(repository.calls, contains('disconnect'));
      expect(find.byKey(const ValueKey('nightscout-connected')), findsNothing);
      expect(
        find.text(
          'Nightscout disconnected. Readings already stored stay in RepoCare.',
        ),
        findsOneWidget,
      );
      expect(find.text('Disconnected'), findsOneWidget);
      expect(
        find.byKey(const ValueKey('nightscout-connect-form')),
        findsOneWidget,
      );
    });

    testWidgets('Arabic connected view fits a narrow phone with large text', (
      tester,
    ) async {
      tester.view.physicalSize = const Size(320, 4000);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);

      await tester.pumpWidget(
        _app(
          FakeNightscoutRepository(
            statusJson: nightscoutStatus(state: 'AUTH_FAILED'),
            glucoseJson: nightscoutGlucose(_now),
          ),
          locale: const Locale('ar'),
          textScale: 1.3,
        ),
      );
      await tester.pumpAndSettle();

      expect(tester.takeException(), isNull);
      expect(find.text('رؤى الجلوكوز'), findsWidgets);
      expect(find.text('حالية'), findsOneWidget);
    });
  });

  test('every error kind has a message in both languages', () {
    for (final l10n in [AppLocalizationsEn(), AppLocalizationsAr()]) {
      for (final kind in NightscoutErrorKind.values) {
        expect(nightscoutErrorMessage(kind, l10n), isNotEmpty);
      }
    }
    final en = AppLocalizationsEn();
    final codeKinds = [
      NightscoutErrorKind.invalidSiteUrl,
      NightscoutErrorKind.siteNotAllowed,
      NightscoutErrorKind.invalidAccessKey,
      NightscoutErrorKind.accessKeyRejected,
      NightscoutErrorKind.accessKeyNotReadOnly,
      NightscoutErrorKind.permissionMissing,
      NightscoutErrorKind.unsupportedServer,
      NightscoutErrorKind.rateLimited,
      NightscoutErrorKind.upstreamUnavailable,
      NightscoutErrorKind.temporarilyUnavailable,
    ];
    expect(
      codeKinds.map((kind) => nightscoutErrorMessage(kind, en)).toSet(),
      hasLength(codeKinds.length),
    );
    expect(
      nightscoutErrorMessage(NightscoutErrorKind.throttled, en),
      'Please wait a minute before syncing again.',
    );
  });
}

Future<void> _setSurface(WidgetTester tester) async {
  tester.view.physicalSize = const Size(430, 2600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

FakeGlucoseDataRepository? _lastGlucose;

// Synthetic Nightscout readings of the last hour, through the shared history.
FakeGlucoseDataRepository _nightscoutHistory() => FakeGlucoseDataRepository(
  sourcesJson: {
    'sources': [
      {
        'provider': 'NIGHTSCOUT',
        'sourceId': 'site-1',
        'kind': 'SYNC',
        'readings': {
          'coverageFrom': _now
              .subtract(const Duration(hours: 1))
              .toIso8601String(),
          'coverageTo': _now
              .subtract(const Duration(minutes: 6))
              .toIso8601String(),
          'lastSuccessAt': '2026-12-01T09:55:10Z',
        },
      },
    ],
  },
  readings: [
    for (var i = 12; i >= 1; i--)
      (_now.subtract(Duration(minutes: 5 * i)), 110.0 + i, 'NIGHTSCOUT'),
  ],
  dataFrom: _now.subtract(const Duration(hours: 1)),
  dataTo: _now.subtract(const Duration(minutes: 5)),
);

Widget _scope(
  FakeNightscoutRepository repository,
  Widget child, {
  FakeGlucoseDataRepository? glucose,
}) {
  final glucoseRepository = glucose ?? _nightscoutHistory();
  _lastGlucose = glucoseRepository;
  return ProviderScope(
    overrides: [
      nightscoutRepositoryProvider.overrideWith((ref) => repository),
      glucoseDataRepositoryProvider.overrideWith((ref) => glucoseRepository),
      nightscoutUserIdProvider.overrideWith((ref) => 'user-1'),
      nightscoutClockProvider.overrideWith(
        (ref) =>
            () => _now,
      ),
      devicesRepositoryProvider.overrideWith((ref) => const _NoDevices()),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: child,
  );
}

Widget _app(
  FakeNightscoutRepository repository, {
  Locale? locale,
  double textScale = 1,
  FakeGlucoseDataRepository? glucose,
  Widget page = const GlucoseInsightsPage(),
}) {
  return _scope(
    repository,
    glucose: glucose,
    MaterialApp(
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

// Connection, sync and disconnect live on the Data Sources screen.
const _sourcesPage = GlucoseDataSourcesPage();

Widget _bare(Widget child) {
  return MaterialApp(
    localizationsDelegates: AppLocalizations.localizationsDelegates,
    supportedLocales: AppLocalizations.supportedLocales,
    home: Scaffold(body: SingleChildScrollView(child: child)),
  );
}

class _NoDevices implements DevicesRepository {
  const _NoDevices();

  @override
  Future<GetDevicesResponse> getDevices() async => const GetDevicesResponse();
}
