import 'package:firebase_core/firebase_core.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'core/routing/app_router.dart';
import 'core/theme/app_theme.dart';
import 'l10n/app_localizations.dart';

Future<void> main() async {
  // Starts Flutter before any plugin or Firebase setup runs.
  WidgetsFlutterBinding.ensureInitialized();

  await _initializeFirebaseSafely();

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

class RepoCareApp extends StatelessWidget {
  const RepoCareApp({super.key});

  @override
  Widget build(BuildContext context) {
    // Builds the main RepoCare app with routing, theme, and localization support.
    return MaterialApp.router(
      onGenerateTitle: (context) => AppLocalizations.of(context).appTitle,
      debugShowCheckedModeBanner: false,
      // Applies the shared visual theme and generated localization delegates.
      theme: AppTheme.light,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      routerConfig: appRouter,
    );
  }
}
