import 'dart:async';

import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../../../core/network/dio_client_provider.dart';
import '../../../../core/routing/app_router.dart';
import '../../../authentication/presentation/providers/auth_providers.dart';
import '../../data/datasources/notification_registration_remote_datasource.dart';
import '../../data/repositories/installation_store.dart';
import '../../data/repositories/notification_registration_repository.dart';
import 'alerts_providers.dart';
import '../services/foreground_push_display.dart';
import '../services/health_push_coordinator.dart';
import '../services/push_messaging_client.dart';

bool get androidPushAvailable =>
    !kIsWeb &&
    defaultTargetPlatform == TargetPlatform.android &&
    Firebase.apps.isNotEmpty;

final healthPushCoordinatorProvider = Provider<HealthPushCoordinator?>((ref) {
  if (!androidPushAvailable) return null;

  final auth = ref.read(authRepositoryProvider);
  final remote = NotificationRegistrationRemoteDatasource(
    ref.read(dioClientProvider),
  );
  final coordinator = HealthPushCoordinator(
    messaging: FirebasePushMessagingClient(FirebaseMessaging.instance),
    display: AndroidForegroundPushDisplay(FlutterLocalNotificationsPlugin()),
    installationStore: SecureInstallationStore(const FlutterSecureStorage()),
    registrationRepository: NotificationRegistrationRepository(remote),
    authChanges: auth.authStateChanges().map((user) => user?.uid),
    currentUid: () => auth.getCurrentFirebaseUser()?.uid,
    canOpenAlerts: () {
      final path = appRouter.routerDelegate.currentConfiguration.uri.path;
      return path == AppRoutes.dashboard ||
          path == AppRoutes.alerts ||
          path.startsWith('/reports') ||
          path.startsWith('/profile');
    },
    openAlerts: (alertId) {
      final uri = Uri(
        path: AppRoutes.alerts,
        queryParameters: alertId == null ? null : {'alertId': alertId},
      );
      appRouter.go(uri.toString());
    },
    refreshAlerts: () => ref.read(alertsControllerProvider.notifier).refresh(),
    clearAlerts: () => ref.invalidate(alertsControllerProvider),
  );
  ref.onDispose(() => unawaited(coordinator.dispose()));
  return coordinator;
});
