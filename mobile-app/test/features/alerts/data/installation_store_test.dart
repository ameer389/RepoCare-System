import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_secure_storage/test/test_flutter_secure_storage_platform.dart';
import 'package:flutter_secure_storage_platform_interface/flutter_secure_storage_platform_interface.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/alerts/data/repositories/installation_store.dart';

void main() {
  test(
    'installation ID survives store recreation and concurrent reads',
    () async {
      final previousPlatform = FlutterSecureStoragePlatform.instance;
      FlutterSecureStoragePlatform.instance = TestFlutterSecureStoragePlatform(
        {},
      );
      addTearDown(
        () => FlutterSecureStoragePlatform.instance = previousPlatform,
      );

      final firstStore = SecureInstallationStore(const FlutterSecureStorage());
      final ids = await Future.wait([
        firstStore.getOrCreateInstallationId(),
        firstStore.getOrCreateInstallationId(),
      ]);
      final nextStore = SecureInstallationStore(const FlutterSecureStorage());

      expect(ids.first, matches(RegExp(r'^installation_[0-9a-f]{32}$')));
      expect(ids[1], ids.first);
      expect(await nextStore.getOrCreateInstallationId(), ids.first);

      await firstStore.setRegisteredOwnerUid('account-1');
      await firstStore.markPermissionRequested();
      expect(await nextStore.getRegisteredOwnerUid(), 'account-1');
      expect(await nextStore.wasPermissionRequested(), isTrue);

      await nextStore.setRegisteredOwnerUid(null);
      expect(await firstStore.getRegisteredOwnerUid(), isNull);
      expect(await firstStore.getInstallationId(), ids.first);
    },
  );
}
