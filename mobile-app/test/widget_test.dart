import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/authentication/presentation/pages/splash_page.dart';

void main() {
  testWidgets('Splash page shows its name', (tester) async {
    await tester.pumpWidget(const MaterialApp(home: SplashPage()));

    expect(find.text('Splash'), findsOneWidget);
  });
}
