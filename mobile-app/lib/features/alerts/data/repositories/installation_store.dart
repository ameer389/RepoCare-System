import 'dart:math';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

abstract class InstallationStore {
  Future<String?> getInstallationId();
  Future<String> getOrCreateInstallationId();
  Future<String?> getRegisteredOwnerUid();
  Future<void> setRegisteredOwnerUid(String? uid);
  Future<bool> wasPermissionRequested();
  Future<void> markPermissionRequested();
}

class SecureInstallationStore implements InstallationStore {
  SecureInstallationStore(this._storage);

  static const _idKey = 'health_push_installation_id';
  static const _ownerKey = 'health_push_registered_owner_uid';
  static const _permissionKey = 'health_push_permission_requested';

  final FlutterSecureStorage _storage;
  Future<String>? _pendingId;

  @override
  Future<String?> getInstallationId() => _storage.read(key: _idKey);

  @override
  Future<String> getOrCreateInstallationId() {
    return _pendingId ??= _readOrCreate().whenComplete(() => _pendingId = null);
  }

  Future<String> _readOrCreate() async {
    final existing = await getInstallationId();
    if (existing != null && existing.isNotEmpty) return existing;

    final random = Random.secure();
    final id =
        'installation_${List<int>.generate(16, (_) => random.nextInt(256)).map((byte) => byte.toRadixString(16).padLeft(2, '0')).join()}';
    await _storage.write(key: _idKey, value: id);
    return id;
  }

  @override
  Future<String?> getRegisteredOwnerUid() => _storage.read(key: _ownerKey);

  @override
  Future<void> setRegisteredOwnerUid(String? uid) => uid == null
      ? _storage.delete(key: _ownerKey)
      : _storage.write(key: _ownerKey, value: uid);

  @override
  Future<bool> wasPermissionRequested() async =>
      await _storage.read(key: _permissionKey) == 'true';

  @override
  Future<void> markPermissionRequested() =>
      _storage.write(key: _permissionKey, value: 'true');
}
