import 'dart:io';

import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/features/authentication/data/repositories/auth_repository.dart';
import 'package:mobile/features/authentication/presentation/pages/consent_page.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/legal/presentation/pages/privacy_policy_page.dart';
import 'package:mobile/features/legal/presentation/privacy_policy_document.dart';
import 'package:mobile/l10n/app_localizations.dart';

const _email = 'ameeralghamdi400@gmail.com';

void main() {
  group('PrivacyPolicyDocument', () {
    test('picks the Arabic file for Arabic, English otherwise', () {
      expect(PrivacyPolicyAssets.forLanguage('ar'), PrivacyPolicyAssets.arabic);
      expect(
        PrivacyPolicyAssets.forLanguage('en'),
        PrivacyPolicyAssets.english,
      );
      expect(
        PrivacyPolicyAssets.forLanguage('fr'),
        PrivacyPolicyAssets.english,
      );
    });

    for (final (path, title, updated) in [
      (
        PrivacyPolicyAssets.english,
        'RepoCare Privacy Policy',
        'Last updated: December 2026',
      ),
      (
        PrivacyPolicyAssets.arabic,
        'سياسة الخصوصية في RepoCare',
        'آخر تحديث: ديسمبر 2026',
      ),
    ]) {
      test('splits $path: title and "last updated" out of the body, the '
          'email linked', () {
        final document = PrivacyPolicyDocument.parse(
          File(path).readAsStringSync(),
        );
        expect(document.title, title);
        expect(document.lastUpdated, updated);
        expect(document.body, isNot(contains('# $title')));
        expect(document.body, isNot(contains(updated)));
        expect(document.body.trimLeft(), isNot(startsWith('#')));
        expect(document.body, contains('[$_email](mailto:$_email)'));
        // Everything else is the file's own wording.
        expect(document.body, contains('## 9.'));
      });
    }

    test('only bare addresses become links', () {
      expect(
        PrivacyPolicyDocument.linkEmails('Write to a.b@x.org.'),
        'Write to [a.b@x.org](mailto:a.b@x.org).',
      );
      const linked = '[a@x.org](mailto:a@x.org)';
      expect(PrivacyPolicyDocument.linkEmails(linked), linked);
    });
  });

  group('PrivacyPolicyPage', () {
    for (final (locale, heading, otherHeading, direction) in [
      (
        const Locale('ar'),
        '1. المعلومات التي نجمعها',
        '1. Information we collect',
        TextDirection.rtl,
      ),
      (
        const Locale('en'),
        '1. Information we collect',
        '1. المعلومات التي نجمعها',
        TextDirection.ltr,
      ),
    ]) {
      testWidgets('${locale.languageCode}: shows its own file, title in the '
          'header only, last-updated chip', (tester) async {
        await _pumpPolicy(tester, locale: locale);
        final l10n = lookupAppLocalizations(locale);

        expect(_bodyText(tester), contains(heading));
        expect(_bodyText(tester), isNot(contains(otherHeading)));
        expect(
          Directionality.of(
            tester.element(find.byKey(PrivacyPolicyPage.bodyKey)),
          ),
          direction,
        );

        final header = find.byKey(PrivacyPolicyPage.headerKey);
        expect(
          find.descendant(of: header, matching: find.text(l10n.privacyPolicy)),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('app-page-header-back')),
          findsOneWidget,
        );
        // The document's own "# title" is not repeated in the body.
        final title = locale.languageCode == 'ar'
            ? 'سياسة الخصوصية في RepoCare'
            : 'RepoCare Privacy Policy';
        expect(_bodyText(tester), isNot(contains(title)));

        final chip = find.byKey(PrivacyPolicyPage.lastUpdatedKey);
        expect(chip, findsOneWidget);
        expect(
          find.descendant(
            of: chip,
            matching: find.text(
              locale.languageCode == 'ar'
                  ? 'آخر تحديث: ديسمبر 2026'
                  : 'Last updated: December 2026',
            ),
          ),
          findsOneWidget,
        );
        expect(_bodyText(tester), isNot(contains('Last updated')));
        expect(
          tester.getTopLeft(chip).dy,
          lessThan(tester.getTopLeft(find.byKey(PrivacyPolicyPage.bodyKey)).dy),
        );
      });
    }

    testWidgets('the email opens a mailto: link', (tester) async {
      final opened = <Uri>[];
      await _pumpPolicy(
        tester,
        launcher: (uri) async {
          opened.add(uri);
          return true;
        },
      );

      await _tapEmail(tester);

      expect(opened, [Uri.parse('mailto:$_email')]);
      expect(find.byType(SnackBar), findsNothing);
    });

    testWidgets('with no mail app the email is copied instead', (tester) async {
      final clipboard = <String>[];
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        SystemChannels.platform,
        (call) async {
          if (call.method == 'Clipboard.setData') {
            clipboard.add((call.arguments as Map)['text'] as String);
          }
          return null;
        },
      );
      addTearDown(
        () => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          SystemChannels.platform,
          null,
        ),
      );
      await _pumpPolicy(tester, launcher: (_) async => false);

      await _tapEmail(tester);

      expect(clipboard, [_email]);
      expect(find.text('Email address copied'), findsOneWidget);
    });

    testWidgets('signed out: Consent opens the policy and back returns to '
        'Consent', (tester) async {
      await _pumpPolicy(tester, initialLocation: AppRoutes.consent);

      final link = find.byKey(const ValueKey('consent-privacy-link'));
      await tester.ensureVisible(link);
      await tester.tap(link);
      await tester.pumpAndSettle();

      expect(find.byType(PrivacyPolicyPage), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
      await tester.pumpAndSettle();
      expect(find.byType(ConsentPage), findsOneWidget);
    });

    testWidgets('signed out: the route opens directly', (tester) async {
      await _pumpPolicy(tester);
      expect(find.byType(PrivacyPolicyPage), findsOneWidget);
      expect(find.byKey(PrivacyPolicyPage.bodyKey), findsOneWidget);
    });

    test('the app router registers the route without an auth redirect', () {
      final route = appRouter.configuration.routes
          .whereType<GoRoute>()
          .singleWhere((route) => route.path == AppRoutes.privacyPolicy);
      expect(route.path, '/privacy-policy');
      expect(route.redirect, isNull);
    });
  });
}

String _bodyText(WidgetTester tester) {
  return tester
      .widgetList<RichText>(
        find.descendant(
          of: find.byKey(PrivacyPolicyPage.bodyKey),
          matching: find.byType(RichText),
        ),
      )
      .map((text) => text.text.toPlainText())
      .join('\n');
}

/// Taps the email link: invokes the recognizer of the span that shows it.
Future<void> _tapEmail(WidgetTester tester) async {
  final body = find.byKey(PrivacyPolicyPage.bodyKey);
  await tester.scrollUntilVisible(
    find.descendant(
      of: body,
      matching: find.byWidgetPredicate(
        (widget) =>
            widget is RichText && widget.text.toPlainText().contains(_email),
      ),
    ),
    300,
    scrollable: find.byType(Scrollable).first,
  );
  TapGestureRecognizer? recognizer;
  for (final text in tester.widgetList<RichText>(
    find.descendant(of: body, matching: find.byType(RichText)),
  )) {
    text.text.visitChildren((span) {
      if (span is TextSpan &&
          (span.text?.contains(_email) ?? false) &&
          span.recognizer is TapGestureRecognizer) {
        recognizer = span.recognizer! as TapGestureRecognizer;
        return false;
      }
      return true;
    });
  }
  expect(recognizer, isNotNull, reason: 'the email is a link');
  recognizer!.onTap!();
  await tester.pumpAndSettle();
}

Future<void> _pumpPolicy(
  WidgetTester tester, {
  Locale locale = const Locale('en'),
  String initialLocation = AppRoutes.privacyPolicy,
  Future<bool> Function(Uri)? launcher,
}) async {
  tester.view.physicalSize = const Size(400, 900);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);

  final router = GoRouter(
    initialLocation: initialLocation,
    routes: [
      GoRoute(path: AppRoutes.splash, builder: (_, _) => const SizedBox()),
      GoRoute(path: AppRoutes.consent, builder: (_, _) => const ConsentPage()),
      GoRoute(
        path: AppRoutes.privacyPolicy,
        builder: (_, _) => const PrivacyPolicyPage(),
      ),
    ],
  );
  addTearDown(router.dispose);

  await tester.pumpWidget(
    ProviderScope(
      overrides: [
        // No Firebase session: everything here works signed out.
        authRepositoryProvider.overrideWithValue(_SignedOutAuthRepository()),
        if (launcher != null)
          privacyPolicyLinkLauncherProvider.overrideWithValue(launcher),
      ],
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

class _SignedOutAuthRepository implements AuthRepository {
  @override
  dynamic noSuchMethod(Invocation invocation) => null;
}
