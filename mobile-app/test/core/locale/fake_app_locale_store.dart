import 'package:mobile/core/locale/app_locale_controller.dart';

/// In-memory [AppLocaleStore] that records every write.
class FakeAppLocaleStore implements AppLocaleStore {
  FakeAppLocaleStore([this.saved = AppLocalePreference.system]);

  AppLocalePreference saved;
  final writes = <AppLocalePreference>[];
  bool failWrites = false;

  @override
  Future<AppLocalePreference> read() async => saved;

  @override
  Future<void> write(AppLocalePreference preference) async {
    if (failWrites) throw Exception('storage unavailable');
    writes.add(preference);
    saved = preference;
  }
}
