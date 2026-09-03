import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/authentication/presentation/pages/splash_page.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/main.dart' show RepoCareApp;

void main() {
  testWidgets('Splash page shows onboarding title', (tester) async {
    await tester.pumpWidget(
      const MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: SplashPage(),
      ),
    );

    expect(
      find.textContaining('Your health', findRichText: true),
      findsOneWidget,
    );
  });

  testWidgets('Auth onboarding navigation reaches dashboard', (tester) async {
    await tester.pumpWidget(const ProviderScope(child: RepoCareApp()));

    Future<void> tapVisibleText(String text) async {
      final finder = find.text(text);
      await tester.ensureVisible(finder);
      await tester.tap(finder);
      await tester.pumpAndSettle();
    }

    expect(
      find.textContaining('Your health', findRichText: true),
      findsOneWidget,
    );

    await tapVisibleText('I already have an account');
    expect(find.text('Welcome back'), findsOneWidget);

    await tapVisibleText('Create account');
    expect(find.text('STEP 1 OF 3'), findsOneWidget);

    await tapVisibleText('Continue');
    expect(find.text('STEP 2 OF 3'), findsOneWidget);

    await tapVisibleText('Continue');
    expect(find.text('STEP 3 OF 3'), findsOneWidget);

    await tapVisibleText('Continue');
    expect(find.text('Your data, your control'), findsOneWidget);

    await tapVisibleText('I agree, continue');
    expect(find.text('Dashboard'), findsOneWidget);
  });
}
