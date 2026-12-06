import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/locale/app_language_refresh.dart';
import 'package:mobile/core/locale/app_locale_controller.dart';
import 'package:mobile/core/network/effective_app_locale.dart';
import 'package:mobile/features/alerts/presentation/providers/health_push_providers.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/data/repositories/meal_analysis_repository.dart';
import 'package:mobile/features/meal_analysis/presentation/providers/meal_providers.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/main.dart';

import 'fake_app_locale_store.dart';

void main() {
  group('RepoCareApp follows the language preference', () {
    for (final (preference, deviceLocale, expectedLocale, expectedDirection)
        in [
          (
            AppLocalePreference.system,
            const Locale('ar'),
            null,
            TextDirection.rtl,
          ),
          (
            AppLocalePreference.system,
            const Locale('en'),
            null,
            TextDirection.ltr,
          ),
          (
            AppLocalePreference.ar,
            const Locale('en'),
            const Locale('ar'),
            TextDirection.rtl,
          ),
          (
            AppLocalePreference.en,
            const Locale('ar'),
            const Locale('en'),
            TextDirection.ltr,
          ),
        ]) {
      testWidgets('${preference.name} on a ${deviceLocale.languageCode} '
          'device', (tester) async {
        await _pumpApp(tester, initial: preference, deviceLocale: deviceLocale);

        expect(
          tester.widget<MaterialApp>(find.byType(MaterialApp)).locale,
          expectedLocale,
        );
        expect(_direction(tester), expectedDirection);
        final language = expectedDirection == TextDirection.rtl ? 'ar' : 'en';
        expect(
          find.text(lookupAppLocalizations(Locale(language)).language),
          findsOneWidget,
        );
        // Requests follow the language the app shows.
        expect(EffectiveAppLocale.current.languageCode, language);
      });
    }
  });

  testWidgets('a change rebuilds right away (no restart), flips the '
      'direction and is saved', (tester) async {
    final store = FakeAppLocaleStore();
    final refresher = _CountingRefresher();
    await _pumpApp(
      tester,
      deviceLocale: const Locale('ar'),
      store: store,
      refresher: refresher,
    );
    expect(_direction(tester), TextDirection.rtl);

    await _select(tester, AppLocalePreference.en);
    expect(_direction(tester), TextDirection.ltr);
    expect(find.text('Language'), findsOneWidget);
    expect(EffectiveAppLocale.current.languageCode, 'en');
    expect(store.writes, [AppLocalePreference.en]);

    await _select(tester, AppLocalePreference.ar);
    expect(_direction(tester), TextDirection.rtl);
    expect(find.text('اللغة'), findsOneWidget);
    expect(store.writes, [AppLocalePreference.en, AppLocalePreference.ar]);
  });

  testWidgets('server texts refresh once per language change, after the new '
      'locale is applied', (tester) async {
    final refresher = _CountingRefresher();
    await _pumpApp(
      tester,
      deviceLocale: const Locale('ar'),
      refresher: refresher,
    );
    expect(refresher.languages, isEmpty);

    await _select(tester, AppLocalePreference.en);
    // The refresh sees the new language, so its requests carry it.
    expect(refresher.languages, ['en']);

    // "Auto" on an Arabic device is a change back to Arabic.
    await _select(tester, AppLocalePreference.system);
    expect(refresher.languages, ['en', 'ar']);

    // Arabic while already showing Arabic: nothing to reload.
    await _select(tester, AppLocalePreference.ar);
    expect(refresher.languages, ['en', 'ar']);
  });

  test('the refresher reloads language-dependent data and starts nothing '
      'new', () async {
    final meals = _CountingMealRepository();
    final container = ProviderContainer.test(
      overrides: [mealRepositoryProvider.overrideWithValue(meals)],
    );
    final subscription = container.listen(
      mealHistoryProvider('uid-1'),
      (_, _) {},
    );
    addTearDown(subscription.close);
    await container.read(mealHistoryProvider('uid-1').future);
    expect(meals.listCalls, 1);

    container.read(languageDataRefresherProvider).refresh();
    await container.read(mealHistoryProvider('uid-1').future);

    expect(meals.listCalls, 2);
    // Controllers nobody had loaded are not created by the refresh.
    expect(container.exists(reportsControllerProvider), isFalse);
  });
}

Future<void> _pumpApp(
  WidgetTester tester, {
  AppLocalePreference initial = AppLocalePreference.system,
  Locale deviceLocale = const Locale('en'),
  FakeAppLocaleStore? store,
  LanguageDataRefresher? refresher,
}) async {
  tester.platformDispatcher.localesTestValue = [deviceLocale];
  tester.platformDispatcher.localeTestValue = deviceLocale;
  addTearDown(tester.platformDispatcher.clearLocalesTestValue);
  addTearDown(tester.platformDispatcher.clearLocaleTestValue);

  final router = GoRouter(
    routes: [GoRoute(path: '/', builder: (_, _) => const _Probe())],
  );
  addTearDown(router.dispose);

  await tester.pumpWidget(
    ProviderScope(
      overrides: [
        initialAppLocalePreferenceProvider.overrideWithValue(initial),
        appLocaleStoreProvider.overrideWithValue(store ?? FakeAppLocaleStore()),
        healthPushCoordinatorProvider.overrideWithValue(null),
        authStateChangesProvider.overrideWith((ref) => const Stream.empty()),
        languageDataRefresherProvider.overrideWithValue(
          refresher ?? _CountingRefresher(),
        ),
      ],
      child: RepoCareApp(router: router),
    ),
  );
  await tester.pumpAndSettle();
}

Future<void> _select(
  WidgetTester tester,
  AppLocalePreference preference,
) async {
  final container = ProviderScope.containerOf(
    tester.element(find.byType(_Probe)),
  );
  await container.read(appLocaleControllerProvider.notifier).select(preference);
  await tester.pumpAndSettle();
}

TextDirection _direction(WidgetTester tester) =>
    Directionality.of(tester.element(find.byType(_Probe)));

class _Probe extends StatelessWidget {
  const _Probe();

  @override
  Widget build(BuildContext context) {
    return Scaffold(body: Text(AppLocalizations.of(context).language));
  }
}

/// Records the language requests would use at each refresh.
class _CountingRefresher implements LanguageDataRefresher {
  final languages = <String>[];

  @override
  void refresh() => languages.add(EffectiveAppLocale.current.languageCode);

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

class _CountingMealRepository implements MealAnalysisRepository {
  int listCalls = 0;

  @override
  Future<List<MealAnalysis>> list() async {
    listCalls += 1;
    return const [];
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}
