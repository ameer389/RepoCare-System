import 'dart:async';

import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'core/routing/app_router.dart';
import 'core/network/effective_app_locale.dart';
import 'core/theme/app_theme.dart';
import 'features/alerts/presentation/providers/health_push_providers.dart';
import 'features/alerts/presentation/services/push_messaging_client.dart';
import 'features/authentication/presentation/providers/auth_providers.dart';
import 'features/dashboard/presentation/providers/dashboard_providers.dart';
import 'l10n/app_localizations.dart';

Future<void> main() async {
  // Starts Flutter before any plugin or Firebase setup runs.
  WidgetsFlutterBinding.ensureInitialized();

  await _initializeFirebaseSafely();

  if (androidPushAvailable) {
    FirebaseMessaging.onBackgroundMessage(healthPushBackgroundHandler);
  }

  // ProviderScope makes Riverpod providers available to the whole app.
  runApp(const ProviderScope(child: RepoCareApp()));
}

// Initializes Firebase when configuration is available for this platform.
Future<void> _initializeFirebaseSafely() async {
  if (kIsWeb) {
    if (kDebugMode) {
      debugPrint(
        'Firebase initialization skipped on web: configuration is pending.',
      );
    }
    return;
  }

  try {
    await Firebase.initializeApp();
  } on Object catch (error) {
    if (kDebugMode) {
      debugPrint('Firebase initialization skipped: $error');
    }
  }
}

class RepoCareApp extends ConsumerStatefulWidget {
  const RepoCareApp({super.key});

  @override
  ConsumerState<RepoCareApp> createState() => _RepoCareAppState();
}

class _RepoCareAppState extends ConsumerState<RepoCareApp>
    with WidgetsBindingObserver {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    appRouter.routerDelegate.addListener(_onRouteChanged);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      final coordinator = ref.read(healthPushCoordinatorProvider);
      if (coordinator != null) {
        unawaited(coordinator.start().catchError((Object _) {}));
      }
    });
  }

  void _onRouteChanged() {
    ref.read(healthPushCoordinatorProvider)?.onRouteChanged();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      final coordinator = ref.read(healthPushCoordinatorProvider);
      if (coordinator != null) unawaited(coordinator.reconcile());
    }
  }

  @override
  void dispose() {
    appRouter.routerDelegate.removeListener(_onRouteChanged);
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    ref.listen(authStateChangesProvider, (previous, next) {
      if (previous?.hasValue == true &&
          next.hasValue &&
          previous!.requireValue?.uid != next.requireValue?.uid) {
        ref.invalidate(dashboardControllerProvider);
      }
    });
    // Builds the main RepoCare app with routing, theme, and localization support.
    return MaterialApp.router(
      onGenerateTitle: (context) => AppLocalizations.of(context).appTitle,
      debugShowCheckedModeBanner: false,
      // Applies the shared visual theme and generated localization delegates.
      theme: AppTheme.light,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      builder: (context, child) {
        EffectiveAppLocale.setFromContext(context);
        return child ?? const SizedBox.shrink();
      },
      routerConfig: appRouter,
    );
  }
}
