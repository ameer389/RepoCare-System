import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// The app language the user picked in Profile: follow the device
/// ([system], the default) or always use Arabic or English.
enum AppLocalePreference {
  system,
  ar,
  en;

  /// The locale MaterialApp is forced to; null follows the device.
  Locale? get locale => switch (this) {
    AppLocalePreference.system => null,
    AppLocalePreference.ar => const Locale('ar'),
    AppLocalePreference.en => const Locale('en'),
  };

  /// Stored form of the preference ([name]); unknown or missing values read
  /// as [system].
  static AppLocalePreference fromStorage(String? value) {
    for (final preference in values) {
      if (preference.name == value) return preference;
    }
    return AppLocalePreference.system;
  }
}

/// Persists the [AppLocalePreference].
abstract class AppLocaleStore {
  Future<AppLocalePreference> read();
  Future<void> write(AppLocalePreference preference);
}

/// [AppLocaleStore] on the app's secure storage (one key).
class SecureAppLocaleStore implements AppLocaleStore {
  const SecureAppLocaleStore(this._storage);

  static const storageKey = 'app_locale_preference';

  final FlutterSecureStorage _storage;

  @override
  Future<AppLocalePreference> read() async {
    return AppLocalePreference.fromStorage(
      await _storage.read(key: storageKey),
    );
  }

  @override
  Future<void> write(AppLocalePreference preference) {
    return preference == AppLocalePreference.system
        ? _storage.delete(key: storageKey)
        : _storage.write(key: storageKey, value: preference.name);
  }
}

/// Reads the saved preference for startup; any storage failure falls back
/// to [AppLocalePreference.system] so the first frame is never blocked.
Future<AppLocalePreference> loadAppLocalePreference(
  AppLocaleStore store,
) async {
  try {
    return await store.read();
  } on Object catch (error) {
    if (kDebugMode) debugPrint('App language preference not read: $error');
    return AppLocalePreference.system;
  }
}

final appLocaleStoreProvider = Provider<AppLocaleStore>((ref) {
  return const SecureAppLocaleStore(FlutterSecureStorage());
});

/// The preference loaded before the first frame (`main.dart` overrides it
/// with the stored value). Defaults to following the device.
final initialAppLocalePreferenceProvider = Provider<AppLocalePreference>((ref) {
  return AppLocalePreference.system;
});

/// The current app language preference. MaterialApp reads it for its
/// `locale`; Profile changes it with [AppLocaleController.select].
final appLocaleControllerProvider =
    NotifierProvider<AppLocaleController, AppLocalePreference>(
      AppLocaleController.new,
    );

class AppLocaleController extends Notifier<AppLocalePreference> {
  @override
  AppLocalePreference build() => ref.read(initialAppLocalePreferenceProvider);

  /// Applies [preference] right away (the app rebuilds in that language) and
  /// saves it. A failed save keeps the choice for this session.
  Future<void> select(AppLocalePreference preference) async {
    if (preference == state) return;
    state = preference;
    try {
      await ref.read(appLocaleStoreProvider).write(preference);
    } on Object catch (error) {
      if (kDebugMode) debugPrint('App language preference not saved: $error');
    }
  }
}
