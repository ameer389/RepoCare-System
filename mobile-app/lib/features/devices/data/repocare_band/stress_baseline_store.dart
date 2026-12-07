import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../domain/repocare_band_stress.dart';

// Persists the personal stress baseline (resting RMSSD + HR). It is personal
// physiological data, so it is kept per signed-in account and in secure
// storage: another account on the same phone never sees it.
abstract class StressBaselineStore {
  Future<StressBaseline?> load(String uid);

  // Saves [baseline], or clears it when null. Returns false on failure; the
  // baseline then lives in memory for this connection only.
  Future<bool> save(String uid, StressBaseline? baseline);
}

class SecureStressBaselineStore implements StressBaselineStore {
  const SecureStressBaselineStore(this._storage);

  // Same key generation as the firmware dashboard (v3), scoped per account.
  static String keyFor(String uid) => 'repocare.band.v1.stressBaseline.v3.$uid';

  final FlutterSecureStorage _storage;

  @override
  Future<StressBaseline?> load(String uid) async {
    try {
      final raw = await _storage.read(key: keyFor(uid));
      return raw == null ? null : StressBaseline.fromJson(jsonDecode(raw));
    } on Object catch (error) {
      debugPrint('RepoCare Band: stress baseline unreadable: $error');
      return null;
    }
  }

  @override
  Future<bool> save(String uid, StressBaseline? baseline) async {
    try {
      if (baseline == null) {
        await _storage.delete(key: keyFor(uid));
      } else {
        await _storage.write(
          key: keyFor(uid),
          value: jsonEncode(baseline.toJson()),
        );
      }
      return true;
    } on Object catch (error) {
      debugPrint('RepoCare Band: stress baseline not saved: $error');
      return false;
    }
  }
}

// Used by the emulator demo (fake values must never become the user's real
// baseline) and by tests.
class MemoryStressBaselineStore implements StressBaselineStore {
  final Map<String, StressBaseline> _values = {};

  @override
  Future<StressBaseline?> load(String uid) async => _values[uid];

  @override
  Future<bool> save(String uid, StressBaseline? baseline) async {
    if (baseline == null) {
      _values.remove(uid);
    } else {
      _values[uid] = baseline;
    }
    return true;
  }
}
