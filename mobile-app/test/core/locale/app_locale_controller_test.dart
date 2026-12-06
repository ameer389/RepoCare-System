import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_secure_storage/test/test_flutter_secure_storage_platform.dart';
import 'package:flutter_secure_storage_platform_interface/flutter_secure_storage_platform_interface.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/locale/app_locale_controller.dart';

import 'fake_app_locale_store.dart';

void main() {
  group('SecureAppLocaleStore', () {
    late Map<String, String> data;

    setUp(() {
      final previous = FlutterSecureStoragePlatform.instance;
      data = {};
      FlutterSecureStoragePlatform.instance = TestFlutterSecureStoragePlatform(
        data,
      );
      addTearDown(() => FlutterSecureStoragePlatform.instance = previous);
    });

    test('nothing saved reads as system', () async {
      const store = SecureAppLocaleStore(FlutterSecureStorage());
      expect(await store.read(), AppLocalePreference.system);
    });

    test('writes one key and reads it back in a new store', () async {
      const store = SecureAppLocaleStore(FlutterSecureStorage());
      await store.write(AppLocalePreference.en);
      expect(data, {SecureAppLocaleStore.storageKey: 'en'});
      expect(SecureAppLocaleStore.storageKey, 'app_locale_preference');

      const next = SecureAppLocaleStore(FlutterSecureStorage());
      expect(await next.read(), AppLocalePreference.en);

      await next.write(AppLocalePreference.ar);
      expect(await store.read(), AppLocalePreference.ar);

      // Back to "Auto" clears the key.
      await store.write(AppLocalePreference.system);
      expect(data, isEmpty);
      expect(await next.read(), AppLocalePreference.system);
    });

    test('an unknown stored value reads as system', () async {
      data[SecureAppLocaleStore.storageKey] = 'fr';
      const store = SecureAppLocaleStore(FlutterSecureStorage());
      expect(await store.read(), AppLocalePreference.system);
    });
  });

  test('each preference maps to its MaterialApp locale', () {
    expect(AppLocalePreference.system.locale, isNull);
    expect(AppLocalePreference.ar.locale, const Locale('ar'));
    expect(AppLocalePreference.en.locale, const Locale('en'));
  });

  test('startup load falls back to system when storage fails', () async {
    expect(
      await loadAppLocalePreference(_ThrowingStore()),
      AppLocalePreference.system,
    );
    expect(
      await loadAppLocalePreference(FakeAppLocaleStore(AppLocalePreference.ar)),
      AppLocalePreference.ar,
    );
  });

  group('AppLocaleController', () {
    test('defaults to system', () {
      final container = ProviderContainer.test(
        overrides: [
          appLocaleStoreProvider.overrideWithValue(FakeAppLocaleStore()),
        ],
      );
      expect(
        container.read(appLocaleControllerProvider),
        AppLocalePreference.system,
      );
    });

    test('starts from the preference loaded at startup', () {
      final container = ProviderContainer.test(
        overrides: [
          initialAppLocalePreferenceProvider.overrideWithValue(
            AppLocalePreference.en,
          ),
          appLocaleStoreProvider.overrideWithValue(FakeAppLocaleStore()),
        ],
      );
      expect(
        container.read(appLocaleControllerProvider),
        AppLocalePreference.en,
      );
    });

    test('select applies right away and persists; the same value is a '
        'no-op', () async {
      final store = FakeAppLocaleStore();
      final container = ProviderContainer.test(
        overrides: [appLocaleStoreProvider.overrideWithValue(store)],
      );
      final notifier = container.read(appLocaleControllerProvider.notifier);

      final pending = notifier.select(AppLocalePreference.ar);
      expect(
        container.read(appLocaleControllerProvider),
        AppLocalePreference.ar,
      );
      await pending;
      expect(store.writes, [AppLocalePreference.ar]);

      await notifier.select(AppLocalePreference.ar);
      expect(store.writes, [AppLocalePreference.ar]);

      await notifier.select(AppLocalePreference.system);
      expect(store.writes, [
        AppLocalePreference.ar,
        AppLocalePreference.system,
      ]);
    });

    test('a failed save keeps the choice for the session', () async {
      final store = FakeAppLocaleStore()..failWrites = true;
      final container = ProviderContainer.test(
        overrides: [appLocaleStoreProvider.overrideWithValue(store)],
      );
      await container
          .read(appLocaleControllerProvider.notifier)
          .select(AppLocalePreference.en);
      expect(
        container.read(appLocaleControllerProvider),
        AppLocalePreference.en,
      );
    });
  });
}

class _ThrowingStore implements AppLocaleStore {
  @override
  Future<AppLocalePreference> read() => Future.error(Exception('locked'));

  @override
  Future<void> write(AppLocalePreference preference) async {}
}
