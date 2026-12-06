import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/authentication/data/repositories/auth_repository.dart';
import 'package:mobile/features/authentication/presentation/pages/login_page.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/authentication/presentation/widgets/forgot_password_sheet.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  for (final locale in const [Locale('en'), Locale('ar')]) {
    final l10n = lookupAppLocalizations(locale);

    group('${locale.languageCode}:', () {
      testWidgets('"Forgot password?" opens the sheet even with an empty '
          'login email', (tester) async {
        final repository = _ResetAuthRepository();
        await _pumpLogin(tester, repository, locale);

        await _openSheet(tester);

        expect(find.byType(ForgotPasswordSheet), findsOneWidget);
        expect(find.text(l10n.forgotPasswordTitle), findsOneWidget);
        expect(find.text(l10n.forgotPasswordSubtitle), findsOneWidget);
        expect(find.text(l10n.forgotPasswordSend), findsOneWidget);
        // Nothing is sent and no login error appears.
        expect(repository.sentTo, isEmpty);
        expect(find.byKey(const ValueKey('login-auth-error')), findsNothing);

        final field = tester.widget<TextField>(_emailInput);
        expect(field.controller!.text, isEmpty);
        expect(field.textDirection, TextDirection.ltr);
        expect(field.keyboardType, TextInputType.emailAddress);
      });

      testWidgets('prefills a valid login email, not an invalid one', (
        tester,
      ) async {
        await _pumpLogin(tester, _ResetAuthRepository(), locale);

        await tester.enterText(_loginEmail, '  sara@example.com ');
        await _openSheet(tester);
        expect(
          tester.widget<TextField>(_emailInput).controller!.text,
          'sara@example.com',
        );
        await tester.tapAt(const Offset(10, 10));
        await tester.pumpAndSettle();

        await tester.enterText(_loginEmail, 'sara@');
        await _openSheet(tester);
        expect(tester.widget<TextField>(_emailInput).controller!.text, isEmpty);
      });

      testWidgets('validates with the login messages and sends nothing', (
        tester,
      ) async {
        final repository = _ResetAuthRepository();
        await _pumpLogin(tester, repository, locale);
        await _openSheet(tester);

        await tester.tap(find.byKey(ForgotPasswordSheet.sendKey));
        await tester.pumpAndSettle();
        expect(find.text(l10n.validationEmailRequired), findsOneWidget);

        await tester.enterText(_emailInput, 'not-an-email');
        await tester.tap(find.byKey(ForgotPasswordSheet.sendKey));
        await tester.pumpAndSettle();
        expect(find.text(l10n.validationInvalidEmail), findsOneWidget);
        expect(repository.sentTo, isEmpty);
      });

      testWidgets('shows a spinner while sending, then the success state; the '
          'repository is called once with the trimmed email', (tester) async {
        final gate = Completer<void>();
        final repository = _ResetAuthRepository(gate: gate);
        await _pumpLogin(tester, repository, locale);
        await _openSheet(tester);

        await tester.enterText(_emailInput, '  sara@example.com  ');
        await tester.tap(find.byKey(ForgotPasswordSheet.sendKey));
        await tester.pump();

        expect(
          tester
              .widget<AppButton>(find.byKey(ForgotPasswordSheet.sendKey))
              .isLoading,
          isTrue,
        );
        // A second tap while sending does not send again.
        await tester.tap(find.byKey(ForgotPasswordSheet.sendKey));
        await tester.pump();
        expect(repository.sentTo, ['sara@example.com']);

        gate.complete();
        await tester.pumpAndSettle();

        final success = find.byKey(ForgotPasswordSheet.successKey);
        expect(success, findsOneWidget);
        expect(find.byKey(ForgotPasswordSheet.sendKey), findsNothing);
        expect(
          find.descendant(
            of: success,
            matching: find.text(l10n.forgotPasswordSuccessTitle),
          ),
          findsOneWidget,
        );
        expect(
          find.descendant(
            of: success,
            matching: find.text(
              l10n.forgotPasswordSuccessBody(
                bidiLtrIsolate('sara@example.com'),
              ),
            ),
          ),
          findsOneWidget,
        );
        expect(
          find.descendant(
            of: success,
            matching: find.byIcon(Icons.check_rounded),
          ),
          findsOneWidget,
        );
        expect(repository.sentTo, ['sara@example.com']);

        await tester.tap(find.byKey(ForgotPasswordSheet.doneKey));
        await tester.pumpAndSettle();
        expect(find.byType(ForgotPasswordSheet), findsNothing);
        expect(find.byType(LoginPage), findsOneWidget);
      });

      testWidgets('a failure shows the auth error inside the sheet and allows '
          'another try', (tester) async {
        final repository = _ResetAuthRepository(
          error: FirebaseAuthException(code: 'user-not-found'),
        );
        await _pumpLogin(tester, repository, locale);
        await tester.enterText(_loginEmail, 'sara@example.com');
        await _openSheet(tester);

        await tester.tap(find.byKey(ForgotPasswordSheet.sendKey));
        await tester.pumpAndSettle();

        final error = find.byKey(ForgotPasswordSheet.errorKey);
        expect(
          find.descendant(
            of: find.byType(ForgotPasswordSheet),
            matching: error,
          ),
          findsOneWidget,
        );
        expect(find.text(l10n.authErrorUserNotFound), findsOneWidget);
        expect(find.byKey(ForgotPasswordSheet.successKey), findsNothing);
        expect(find.byKey(const ValueKey('login-auth-error')), findsNothing);
        expect(
          tester
              .widget<AppButton>(find.byKey(ForgotPasswordSheet.sendKey))
              .isLoading,
          isFalse,
        );

        repository.error = null;
        await tester.tap(find.byKey(ForgotPasswordSheet.sendKey));
        await tester.pumpAndSettle();
        expect(find.byKey(ForgotPasswordSheet.successKey), findsOneWidget);
        expect(repository.sentTo, ['sara@example.com', 'sara@example.com']);
      });
    });
  }
}

final _loginEmail = find.descendant(
  of: find.byKey(const ValueKey('login-email-field')),
  matching: find.byType(TextField),
);

final _emailInput = find.descendant(
  of: find.byKey(ForgotPasswordSheet.emailFieldKey),
  matching: find.byType(TextField),
);

Future<void> _openSheet(WidgetTester tester) async {
  final link = find.byKey(const ValueKey('login-forgot-password'));
  await tester.ensureVisible(link);
  await tester.tap(link);
  await tester.pumpAndSettle();
}

Future<void> _pumpLogin(
  WidgetTester tester,
  AuthRepository repository,
  Locale locale,
) async {
  tester.view.physicalSize = const Size(400, 900);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);

  final router = GoRouter(
    initialLocation: AppRoutes.login,
    routes: [
      GoRoute(path: AppRoutes.login, builder: (_, _) => const LoginPage()),
      GoRoute(path: AppRoutes.splash, builder: (_, _) => const SizedBox()),
    ],
  );
  addTearDown(router.dispose);

  await tester.pumpWidget(
    ProviderScope(
      overrides: [authRepositoryProvider.overrideWithValue(repository)],
      child: MaterialApp.router(
        locale: locale,
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        routerConfig: router,
      ),
    ),
  );
  await tester.pumpAndSettle();
}

/// Records password reset requests; optionally waits on [gate] or fails.
class _ResetAuthRepository implements AuthRepository {
  _ResetAuthRepository({this.gate, this.error});

  final Completer<void>? gate;
  Object? error;
  final sentTo = <String>[];

  @override
  Future<void> sendPasswordResetEmail({required String email}) async {
    sentTo.add(email);
    final pending = gate;
    if (pending != null) await pending.future;
    final failure = error;
    if (failure != null) throw failure;
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => null;
}
