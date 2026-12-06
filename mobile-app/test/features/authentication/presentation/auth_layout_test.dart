import 'dart:ui' show Tristate;

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/core/widgets/app_choice_chip.dart';
import 'package:mobile/core/widgets/app_page_header.dart';
import 'package:mobile/core/widgets/app_text_field.dart';
import 'package:mobile/features/authentication/data/repositories/auth_repository.dart';
import 'package:mobile/features/authentication/presentation/pages/consent_page.dart';
import 'package:mobile/features/authentication/presentation/pages/login_page.dart';
import 'package:mobile/features/authentication/presentation/pages/register_account_page.dart';
import 'package:mobile/features/authentication/presentation/pages/register_health_page.dart';
import 'package:mobile/features/authentication/presentation/pages/register_personal_page.dart';
import 'package:mobile/features/authentication/presentation/pages/splash_page.dart';
import 'package:mobile/features/authentication/presentation/providers/auth_providers.dart';
import 'package:mobile/features/authentication/presentation/widgets/auth_header.dart';
import 'package:mobile/features/authentication/presentation/widgets/auth_scaffold.dart';
import 'package:mobile/features/authentication/presentation/widgets/auth_step_indicator.dart';
import 'package:mobile/features/profile/presentation/health_profile_labels.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../../../core/widgets/widget_test_harness.dart';

// Layout checks for the auth screens in both directions. The sign-in and
// registration flow itself is covered by test/widget_test.dart.
void main() {
  for (final direction in bothDirections) {
    final rtl = direction == TextDirection.rtl;
    final l10n = lookupAppLocalizations(Locale(rtl ? 'ar' : 'en'));

    group('${direction.name}:', () {
      testWidgets('header shows a back button that points to the start edge '
          'and the 40px logo', (tester) async {
        await _pumpAuth(tester, AppRoutes.login, direction);

        final back = find.byKey(const ValueKey('app-page-header-back'));
        expect(back, findsOneWidget);
        final backIcon = find.descendant(
          of: back,
          matching: find.byIcon(AppPageHeader.backIcon),
        );
        expect(backIcon, findsOneWidget);
        // Mirrored by Flutter only in RTL: never flipped twice.
        expect(isIconMirrored(tester, backIcon), rtl);
        expect(find.byIcon(Icons.arrow_forward_ios_rounded), findsNothing);

        final logo = find.byKey(AuthHeader.logoKey);
        expect(tester.getSize(logo), const Size(40, 40));
        final backX = tester.getCenter(back).dx;
        final logoX = tester.getCenter(logo).dx;
        expect(rtl ? backX > logoX : backX < logoX, isTrue);

        await tester.tap(back);
        await tester.pumpAndSettle();
        expect(find.byType(SplashPage), findsOneWidget);
      });

      testWidgets('login fields: labels above, one mail icon, lock + eye on '
          'the password, sticky button and link', (tester) async {
        await _pumpAuth(tester, AppRoutes.login, direction);

        final email = find.byKey(const ValueKey('login-email-field'));
        final password = find.byKey(const ValueKey('login-password-field'));
        expect(
          find.descendant(
            of: email,
            matching: find.byKey(AppTextField.labelAboveKey),
          ),
          findsOneWidget,
        );
        expect(_iconsIn(tester, email), [Icons.mail_outline_rounded]);
        expect(_iconsIn(tester, password), [
          Icons.lock_outline_rounded,
          Icons.visibility_outlined,
        ]);
        expect(find.byIcon(Icons.copy_rounded), findsNothing);
        expect(find.byIcon(Icons.content_copy_rounded), findsNothing);

        // The email is always typed and shown left to right.
        final emailField = tester.widget<TextField>(
          find.descendant(of: email, matching: find.byType(TextField)),
        );
        expect(emailField.textDirection, TextDirection.ltr);

        // The lock sits at the start edge, the eye at the end edge.
        final lockX = tester
            .getCenter(
              find.descendant(
                of: password,
                matching: find.byIcon(Icons.lock_outline_rounded),
              ),
            )
            .dx;
        final eyeX = tester
            .getCenter(
              find.descendant(
                of: password,
                matching: find.byIcon(Icons.visibility_outlined),
              ),
            )
            .dx;
        expect(rtl ? lockX > eyeX : lockX < eyeX, isTrue);

        final bar = find.byKey(AuthScaffold.bottomBarKey);
        for (final key in ['login-submit-button', 'login-create-account']) {
          expect(
            find.descendant(of: bar, matching: find.byKey(ValueKey(key))),
            findsOneWidget,
          );
        }
        expect(
          tester
              .getTopLeft(find.byKey(const ValueKey('login-create-account')))
              .dy,
          greaterThan(
            tester
                .getTopLeft(find.byKey(const ValueKey('login-submit-button')))
                .dy,
          ),
        );
        expect(
          find.byKey(const ValueKey('login-forgot-password')),
          findsOneWidget,
        );
      });

      testWidgets('login validation shows the existing messages', (
        tester,
      ) async {
        await _pumpAuth(tester, AppRoutes.login, direction);

        await tester.tap(find.byKey(const ValueKey('login-submit-button')));
        await tester.pumpAndSettle();

        expect(find.text(l10n.validationEmailRequired), findsOneWidget);
        expect(find.text(l10n.validationPasswordRequired), findsOneWidget);
      });

      testWidgets('register account: step 1, four fields with icons and the '
          'existing validation', (tester) async {
        await _pumpAuth(tester, AppRoutes.registerAccount, direction);

        expect(find.text(l10n.registerStepLabel(1, 3)), findsOneWidget);
        for (final key in [
          'register-full-name-field',
          'register-email-field',
          'register-password-field',
          'register-confirm-password-field',
        ]) {
          expect(find.byKey(ValueKey(key)), findsOneWidget);
        }
        expect(
          _iconsIn(tester, find.byKey(const ValueKey('register-email-field'))),
          [Icons.mail_outline_rounded],
        );
        for (final key in [
          'register-password-field',
          'register-confirm-password-field',
        ]) {
          expect(_iconsIn(tester, find.byKey(ValueKey(key))), [
            Icons.lock_outline_rounded,
            Icons.visibility_outlined,
          ]);
        }

        await tester.tap(find.byKey(const ValueKey('register-next-button')));
        await tester.pumpAndSettle();
        expect(find.text(l10n.validationFullNameRequired), findsOneWidget);
        expect(find.text(l10n.validationEmailRequired), findsOneWidget);
      });

      testWidgets('step indicator: done step has a check, current label is '
          'brand 600, lines brand up to the current step', (tester) async {
        await _pumpAuth(tester, AppRoutes.registerPersonal, direction);

        expect(
          find.descendant(
            of: find.byKey(AuthStepIndicator.stepKey(1)),
            matching: find.byIcon(Icons.check_rounded),
          ),
          findsOneWidget,
        );
        expect(
          find.descendant(
            of: find.byKey(AuthStepIndicator.stepKey(2)),
            matching: find.text('2'),
          ),
          findsOneWidget,
        );
        expect(
          find.descendant(
            of: find.byKey(AuthStepIndicator.stepKey(3)),
            matching: find.text('3'),
          ),
          findsOneWidget,
        );

        final current = tester.widget<Text>(
          find.byKey(const ValueKey('auth-step-label-2')),
        );
        expect(current.style?.color, AppColors.brand);
        expect(current.style?.fontWeight, FontWeight.w600);
        expect(current.style?.fontSize, 12);
        final upcoming = tester.widget<Text>(
          find.byKey(const ValueKey('auth-step-label-3')),
        );
        expect(upcoming.style?.color, isNot(AppColors.brand));

        Color lineColor(int step) {
          final line = tester.widget<Container>(
            find.byKey(AuthStepIndicator.lineKey(step)),
          );
          return line.color!;
        }

        expect(lineColor(2), AppColors.brand);
        expect(lineColor(3), AppColors.segmentedTrack);

        // Steps run from the start edge.
        final first = tester.getCenter(
          find.byKey(AuthStepIndicator.stepKey(1)),
        );
        final last = tester.getCenter(find.byKey(AuthStepIndicator.stepKey(3)));
        expect(rtl ? first.dx > last.dx : first.dx < last.dx, isTrue);
      });

      testWidgets('personal step: unit suffixes, gender cards default to '
          'female and switch', (tester) async {
        await _pumpAuth(tester, AppRoutes.registerPersonal, direction);

        expect(find.text(l10n.yearsUnit), findsOneWidget);
        expect(find.text(l10n.centimetersUnit), findsOneWidget);
        expect(find.text(l10n.kilogramsUnit), findsOneWidget);

        final female = find.byKey(const ValueKey('register-gender-FEMALE'));
        final male = find.byKey(const ValueKey('register-gender-MALE'));
        expect(_isSelected(tester, female), isTrue);
        expect(_isSelected(tester, male), isFalse);

        await tester.ensureVisible(male);
        await tester.tap(male);
        await tester.pumpAndSettle();
        expect(_isSelected(tester, female), isFalse);
        expect(_isSelected(tester, male), isTrue);

        await tester.tap(find.byKey(const ValueKey('register-next-button')));
        await tester.pumpAndSettle();
        expect(find.text(l10n.validationAgeRequired), findsOneWidget);
        expect(find.byType(RegisterPersonalPage), findsOneWidget);
      });

      testWidgets('health step: shared labels, "Other" opens the add sheet '
          'with the existing rules', (tester) async {
        await _pumpAuth(tester, AppRoutes.registerHealth, direction);

        final labels = conditionOptionLabels(l10n);
        expect(
          find.descendant(
            of: find.byKey(const ValueKey('register-condition-Diabetes')),
            matching: find.text(labels['Diabetes']!),
          ),
          findsOneWidget,
        );
        final goalLabels = goalOptionLabels(l10n);
        final goal = find.byKey(
          const ValueKey('register-goal-Control Blood Sugar'),
        );
        expect(
          find.descendant(
            of: goal,
            matching: find.text(goalLabels['Control Blood Sugar']!),
          ),
          findsOneWidget,
        );

        final other = find.byKey(const ValueKey('register-condition-Other'));
        await tester.ensureVisible(other);
        await tester.tap(other);
        await tester.pumpAndSettle();

        final field = find.byKey(
          const ValueKey('register-other-condition-field'),
        );
        final confirm = find.byKey(
          const ValueKey('register-other-condition-confirm'),
        );
        expect(field, findsOneWidget);

        // A known option typed again is a duplicate (case-insensitive).
        await tester.enterText(
          find.descendant(of: field, matching: find.byType(TextField)),
          'diabetes',
        );
        await tester.tap(confirm);
        await tester.pumpAndSettle();
        expect(find.text(l10n.validationListDuplicate), findsOneWidget);

        await tester.enterText(
          find.descendant(of: field, matching: find.byType(TextField)),
          '  Asthma  ',
        );
        await tester.tap(confirm);
        await tester.pumpAndSettle();

        expect(field, findsNothing);
        final added = find.byKey(const ValueKey('register-condition-Asthma'));
        expect(added, findsOneWidget);
        // Selected right away: tinted fill, brand border and the check mark.
        expect(_isSelected(tester, added), isTrue);
        expect(
          find.descendant(
            of: added,
            matching: find.byKey(AppChoiceChip.checkKey),
          ),
          findsOneWidget,
        );
        final addedShape = tester.widget<Material>(
          find.descendant(of: added, matching: find.byType(Material)).first,
        );
        expect(addedShape.color, AppColors.brandTint);
        expect(
          (addedShape.shape! as RoundedRectangleBorder).side.color,
          AppColors.brand,
        );
      });

      testWidgets('health step: option chips have no icon; both "Other" '
          'chips are outline chips with a leading "+"', (tester) async {
        await _pumpAuth(tester, AppRoutes.registerHealth, direction);

        for (final key in [
          'register-condition-Diabetes',
          'register-condition-Thyroid Disorder',
          'register-goal-Control Blood Sugar',
          'register-goal-Understand Medical Reports',
        ]) {
          expect(
            find.descendant(
              of: find.byKey(ValueKey(key)),
              matching: find.byType(Icon),
            ),
            findsNothing,
            reason: key,
          );
        }

        for (final (group, option) in [
          ('register-condition', HealthProfileOptions.conditionOther),
          ('register-goal', HealthProfileOptions.goalOther),
        ]) {
          final chip = find.byKey(ValueKey('$group-$option'));
          await tester.ensureVisible(chip);
          expect(
            find.descendant(of: chip, matching: find.text(l10n.conditionOther)),
            findsOneWidget,
          );
          final icons = tester
              .widgetList<Icon>(
                find.descendant(of: chip, matching: find.byType(Icon)),
              )
              .toList();
          expect(icons.map((icon) => icon.icon), [Icons.add_rounded]);
          expect(icons.single.key, ValueKey('$group-$option-add-icon'));
          final material = tester.widget<Material>(
            find.descendant(of: chip, matching: find.byType(Material)).first,
          );
          expect(material.color, AppColors.surface);
          // The "+" sits at the start edge, before the label.
          final iconX = tester
              .getCenter(find.byKey(ValueKey('$group-$option-add-icon')))
              .dx;
          final labelX = tester
              .getCenter(
                find.descendant(
                  of: chip,
                  matching: find.text(l10n.conditionOther),
                ),
              )
              .dx;
          expect(rtl ? iconX > labelX : iconX < labelX, isTrue);
        }
        expect(find.textContaining('+ '), findsNothing);
      });

      testWidgets('health step: a custom goal is selected right away', (
        tester,
      ) async {
        await _pumpAuth(tester, AppRoutes.registerHealth, direction);

        final other = find.byKey(const ValueKey('register-goal-+ Other'));
        await tester.ensureVisible(other);
        await tester.tap(other);
        await tester.pumpAndSettle();
        await tester.enterText(
          find.descendant(
            of: find.byKey(const ValueKey('register-other-goal-field')),
            matching: find.byType(TextField),
          ),
          'Sleep 8h',
        );
        await tester.tap(
          find.byKey(const ValueKey('register-other-goal-confirm')),
        );
        await tester.pumpAndSettle();

        final added = find.byKey(const ValueKey('register-goal-Sleep 8h'));
        expect(added, findsOneWidget);
        expect(_isSelected(tester, added), isTrue);
        expect(
          find
              .descendant(of: added, matching: find.byType(Icon))
              .evaluate()
              .map((element) => (element.widget as Icon).icon),
          [AppChoiceChip.checkIcon],
        );
      });

      testWidgets('consent: two switch cards, button stays enabled and the '
          'required error shows', (tester) async {
        await _pumpAuth(tester, AppRoutes.consent, direction);

        final process = find.byKey(const ValueKey('consent-process-toggle'));
        final share = find.byKey(const ValueKey('consent-share-toggle'));
        expect(tester.widget<Switch>(process).value, isTrue);
        expect(tester.widget<Switch>(share).value, isFalse);

        await tester.tap(process);
        await tester.pumpAndSettle();
        expect(tester.widget<Switch>(process).value, isFalse);

        final button = find.byKey(const ValueKey('consent-continue-button'));
        expect(tester.widget<AppButton>(button).onPressed, isNotNull);
        await tester.tap(button);
        await tester.pumpAndSettle();
        expect(find.text(l10n.processHealthDataError), findsOneWidget);
        expect(find.byType(ConsentPage), findsOneWidget);

        await tester.tap(share);
        await tester.pumpAndSettle();
        expect(tester.widget<Switch>(share).value, isTrue);
      });

      testWidgets('keyboard: the sticky button sits above it and the focused '
          'field is scrolled into view', (tester) async {
        await _pumpAuth(tester, AppRoutes.registerAccount, direction);

        final confirmField = find.descendant(
          of: find.byKey(const ValueKey('register-confirm-password-field')),
          matching: find.byType(TextField),
        );
        await tester.showKeyboard(confirmField);
        tester.view.viewInsets = const FakeViewPadding(bottom: 300);
        addTearDown(tester.view.resetViewInsets);
        await tester.pumpAndSettle();

        const keyboardTop = 900.0 - 300.0;
        final button = find.byKey(const ValueKey('register-next-button'));
        expect(tester.getBottomLeft(button).dy, lessThanOrEqualTo(keyboardTop));
        final barTop = tester
            .getTopLeft(find.byKey(AuthScaffold.bottomBarKey))
            .dy;
        expect(
          tester.getBottomLeft(confirmField).dy,
          lessThanOrEqualTo(barTop),
        );
        expect(tester.getTopLeft(confirmField).dy, greaterThanOrEqualTo(0));
      });

      testWidgets('splash: entrance plays once, and shows at rest with '
          'reduced motion', (tester) async {
        await _pumpAuth(tester, AppRoutes.splash, direction, settle: false);
        await tester.pump();
        double opacity() => tester
            .widget<FadeTransition>(
              find
                  .descendant(
                    of: find.byKey(const ValueKey('splash-entrance')),
                    matching: find.byType(FadeTransition),
                  )
                  .first,
            )
            .opacity
            .value;

        expect(opacity(), lessThan(1));
        await tester.pumpAndSettle();
        expect(opacity(), 1);
        expect(
          find.byKey(const ValueKey('splash-get-started')),
          findsOneWidget,
        );
        expect(find.byKey(const ValueKey('splash-login')), findsOneWidget);
        expect(tester.takeException(), isNull);

        await _pumpAuth(
          tester,
          AppRoutes.splash,
          direction,
          settle: false,
          reduceMotion: true,
          key: UniqueKey(),
        );
        await tester.pump();
        expect(opacity(), 1);
      });
    });
  }
}

/// The icons inside the field found by [field], in reading order.
List<IconData?> _iconsIn(WidgetTester tester, Finder field) {
  final icons = tester
      .widgetList<Icon>(find.descendant(of: field, matching: find.byType(Icon)))
      .toList();
  return [for (final icon in icons) icon.icon];
}

bool _isSelected(WidgetTester tester, Finder chip) {
  final semantics = tester.getSemantics(chip);
  return semantics.flagsCollection.isSelected == Tristate.isTrue;
}

Future<void> _pumpAuth(
  WidgetTester tester,
  String location,
  TextDirection direction, {
  bool settle = true,
  bool reduceMotion = false,
  Key? key,
}) async {
  tester.view.physicalSize = const Size(400, 900);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  if (reduceMotion) {
    tester.platformDispatcher.accessibilityFeaturesTestValue =
        const FakeAccessibilityFeatures(disableAnimations: true);
    addTearDown(tester.platformDispatcher.clearAccessibilityFeaturesTestValue);
  }

  final router = GoRouter(
    initialLocation: location,
    routes: [
      GoRoute(path: AppRoutes.splash, builder: (_, _) => const SplashPage()),
      GoRoute(path: AppRoutes.login, builder: (_, _) => const LoginPage()),
      GoRoute(
        path: AppRoutes.registerAccount,
        builder: (_, _) => const RegisterAccountPage(),
      ),
      GoRoute(
        path: AppRoutes.registerPersonal,
        builder: (_, _) => const RegisterPersonalPage(),
      ),
      GoRoute(
        path: AppRoutes.registerHealth,
        builder: (_, _) => const RegisterHealthPage(),
      ),
      GoRoute(path: AppRoutes.consent, builder: (_, _) => const ConsentPage()),
    ],
  );
  addTearDown(router.dispose);

  await tester.pumpWidget(
    ProviderScope(
      key: key,
      overrides: [
        authRepositoryProvider.overrideWith(
          (ref) => _SignedOutAuthRepository(),
        ),
      ],
      child: MaterialApp.router(
        locale: Locale(direction == TextDirection.rtl ? 'ar' : 'en'),
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        routerConfig: router,
      ),
    ),
  );
  if (settle) await tester.pumpAndSettle();
}

/// No Firebase session: the splash stays on its entry actions. Nothing else
/// is called by these layout tests.
class _SignedOutAuthRepository implements AuthRepository {
  @override
  dynamic noSuchMethod(Invocation invocation) => null;
}
