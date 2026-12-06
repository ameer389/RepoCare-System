import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';
import 'dart:ui' show Tristate;

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/locale/app_locale_controller.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/core/widgets/app_choice_chip.dart';
import 'package:mobile/core/widgets/app_confirm_dialog.dart';
import 'package:mobile/core/widgets/app_hero_card.dart';
import 'package:mobile/core/widgets/app_icon_tile.dart';
import 'package:mobile/core/widgets/app_info_note.dart';
import 'package:mobile/core/widgets/app_skeleton.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/authentication/data/models/complete_registration_request_model.dart';
import 'package:mobile/features/authentication/data/models/complete_registration_response_model.dart';
import 'package:mobile/features/authentication/data/models/current_user_model.dart';
import 'package:mobile/features/authentication/data/repositories/auth_repository.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import 'package:mobile/features/profile/data/models/profile_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_request_model.dart';
import 'package:mobile/features/profile/data/models/update_profile_response_model.dart';
import 'package:mobile/features/profile/data/repositories/profile_repository.dart';
import 'package:mobile/features/profile/presentation/pages/profile_page.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../../../core/locale/fake_app_locale_store.dart';

void main() {
  group('identity card', () {
    testWidgets('shows avatar initial, name, LTR email and age pill (en)', (
      tester,
    ) async {
      await _pumpProfile(tester, _profile());

      final card = find.byKey(const ValueKey('profile-identity-card'));
      expect(card, findsOneWidget);
      expect(find.byType(AppHeroCard), findsOneWidget);
      expect(
        find.descendant(of: card, matching: find.text('A')),
        findsOneWidget,
      );
      expect(find.text('Ahmed'), findsOneWidget);

      final email = tester.widget<Text>(
        find.byKey(const ValueKey('profile-identity-email')),
      );
      expect(email.data, 'ahmed@example.com');
      expect(email.textDirection, TextDirection.ltr);
      expect(email.style?.color, AppColors.onDarkSecondary);

      final age = tester.widget<AppStatusChip>(
        find.byKey(const ValueKey('profile-identity-age')),
      );
      expect(age.onDark, isTrue);
      expect(age.label, bidiValueUnit('32', 'yrs'));
    });

    testWidgets('keeps the email left to right in Arabic', (tester) async {
      await _pumpProfile(tester, _profile(), locale: const Locale('ar'));

      final email = tester.widget<Text>(
        find.byKey(const ValueKey('profile-identity-email')),
      );
      expect(email.textDirection, TextDirection.ltr);
      expect(email.textAlign, TextAlign.right);
      final age = tester.widget<AppStatusChip>(
        find.byKey(const ValueKey('profile-identity-age')),
      );
      expect(age.label, bidiValueUnit('32', 'سنة'));
    });

    testWidgets('hides the age pill when the age is not set', (tester) async {
      await _pumpProfile(tester, _profile(age: null));

      expect(find.byKey(const ValueKey('profile-identity-age')), findsNothing);
    });
  });

  group('health tiles', () {
    testWidgets('2×2 tiles show values with units (en)', (tester) async {
      await _pumpProfile(tester, _profile());

      final grid = find.byKey(const ValueKey('profile-health-grid'));
      expect(grid, findsOneWidget);
      for (final id in ['age', 'gender', 'height', 'weight']) {
        expect(find.byKey(ValueKey('profile-tile-$id')), findsOneWidget);
        expect(find.byKey(ValueKey('profile-tile-$id-add')), findsNothing);
      }
      expect(_tileRich(tester, 'age'), bidiValueUnit('32', 'yrs'));
      expect(_tileRich(tester, 'height'), bidiValueUnit('174', 'cm'));
      expect(_tileRich(tester, 'weight'), bidiValueUnit('68.5', 'kg'));
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('profile-tile-gender')),
          matching: find.text('Male', findRichText: true),
        ),
        findsOneWidget,
      );

      // Age and gender on the first row, height and weight on the second.
      final age = tester.getTopLeft(
        find.byKey(const ValueKey('profile-tile-age')),
      );
      final gender = tester.getTopLeft(
        find.byKey(const ValueKey('profile-tile-gender')),
      );
      final height = tester.getTopLeft(
        find.byKey(const ValueKey('profile-tile-height')),
      );
      expect(age.dy, gender.dy);
      expect(height.dy, greaterThan(age.dy));
      expect(age.dx, lessThan(gender.dx));
    });

    testWidgets('Arabic tiles use Arabic units and mirror the grid', (
      tester,
    ) async {
      await _pumpProfile(tester, _profile(), locale: const Locale('ar'));

      expect(_tileRich(tester, 'height'), bidiValueUnit('174', 'سم'));
      expect(_tileRich(tester, 'weight'), bidiValueUnit('68.5', 'كجم'));
      final age = tester.getTopLeft(
        find.byKey(const ValueKey('profile-tile-age')),
      );
      final gender = tester.getTopLeft(
        find.byKey(const ValueKey('profile-tile-gender')),
      );
      expect(age.dx, greaterThan(gender.dx));
    });

    testWidgets('missing values show a dash and an Add button to edit', (
      tester,
    ) async {
      await _pumpProfile(
        tester,
        _profile(age: null, gender: '', heightCm: null, weightKg: null),
      );

      for (final id in ['age', 'gender', 'height', 'weight']) {
        expect(find.byKey(ValueKey('profile-tile-$id-add')), findsOneWidget);
      }
      expect(find.textContaining('—', findRichText: true), findsNWidgets(4));

      await tester.tap(find.byKey(const ValueKey('profile-tile-height-add')));
      await tester.pumpAndSettle();
      expect(find.text('Edit profile destination'), findsOneWidget);
    });
  });

  group('completion hint', () {
    testWidgets('amber note with an action when optional details miss', (
      tester,
    ) async {
      await _pumpProfile(tester, _profile(allergies: const []));

      final hint = find.byKey(const ValueKey('profile-completion-hint'));
      expect(hint, findsOneWidget);
      expect(tester.widget<AppInfoNote>(hint).tone, AppInfoNoteTone.warning);
      expect(
        find.text('Add allergies and medications when available.'),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('profile-optional-details-badge')),
        findsOneWidget,
      );

      await tester.tap(find.byKey(const ValueKey('profile-complete-button')));
      await tester.pumpAndSettle();
      expect(find.text('Edit profile destination'), findsOneWidget);
    });

    testWidgets('hidden when the profile is complete', (tester) async {
      await _pumpProfile(tester, _profile());

      expect(
        find.byKey(const ValueKey('profile-completion-hint')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('profile-optional-details-badge')),
        findsNothing,
      );
    });

    testWidgets('missing medications also show the badge', (tester) async {
      await _pumpProfile(tester, _profile(medications: const []));

      expect(
        find.byKey(const ValueKey('profile-optional-details-badge')),
        findsOneWidget,
      );
    });
  });

  group('lists', () {
    testWidgets('known conditions and goals are localized, coloured and '
        'have no icon (ar)', (tester) async {
      await _pumpProfile(
        tester,
        _profile(goals: const ['Control Blood Sugar', 'Sleep 8h']),
        locale: const Locale('ar'),
      );

      final condition = find.byKey(
        const ValueKey('profile-chip-conditions-Heart Disease'),
      );
      await tester.scrollUntilVisible(condition, 200, scrollable: _scrollable);
      expect(
        find.descendant(of: condition, matching: find.text('أمراض القلب')),
        findsOneWidget,
      );
      final goal = find.byKey(
        const ValueKey('profile-chip-goals-Control Blood Sugar'),
      );
      expect(
        find.descendant(of: goal, matching: find.text('التحكم بسكر الدم')),
        findsOneWidget,
      );
      final custom = find.byKey(const ValueKey('profile-chip-goals-Sleep 8h'));
      // Built-in and custom values look the same: no leading icon.
      for (final chip in [condition, goal, custom]) {
        expect(
          find.descendant(of: chip, matching: find.byType(Icon)),
          findsNothing,
        );
      }

      Color textColor(Finder chip, String label) => tester
          .widget<Text>(find.descendant(of: chip, matching: find.text(label)))
          .style!
          .color!;
      Color fill(Finder chip) => tester
          .widget<Material>(
            find.descendant(of: chip, matching: find.byType(Material)).first,
          )
          .color!;
      expect(fill(condition), AppColors.lowTint);
      expect(textColor(condition, 'أمراض القلب'), AppColors.lowText);
      expect(fill(goal), AppColors.brandTint);
      expect(textColor(goal, 'التحكم بسكر الدم'), AppColors.brandDark);
      expect(fill(custom), AppColors.brandTint);
      expect(textColor(custom, bidiIsolate('Sleep 8h')), AppColors.brandDark);
      // The stored English value is never shown for a known option.
      expect(find.text('Heart Disease'), findsNothing);
    });

    testWidgets('custom values are shown as typed, isolated', (tester) async {
      await _pumpProfile(
        tester,
        _profile(
          conditions: const ['blood'],
          allergies: const ['pollen'],
          medications: const ['vitamin D'],
        ),
        locale: const Locale('ar'),
      );

      await tester.scrollUntilVisible(
        find.byKey(const ValueKey('profile-chip-medications-vitamin D')),
        200,
        scrollable: _scrollable,
      );
      expect(find.text(bidiIsolate('blood')), findsOneWidget);
      expect(find.text(bidiIsolate('pollen')), findsOneWidget);
      expect(find.text(bidiIsolate('vitamin D')), findsOneWidget);
    });

    testWidgets('each list has its own chip palette (en)', (tester) async {
      await _pumpProfile(tester, _profile());

      await tester.scrollUntilVisible(
        find.byKey(const ValueKey('profile-chip-medications-Amlodipine')),
        200,
        scrollable: _scrollable,
      );
      AppStatusTone? toneOf(String key) => tester
          .widget<AppChoiceChip>(
            find.descendant(
              of: find.byKey(ValueKey(key)),
              matching: find.byType(AppChoiceChip),
            ),
          )
          .tone;

      expect(
        toneOf('profile-chip-conditions-Heart Disease'),
        AppStatusTone.low,
      );
      expect(
        toneOf('profile-chip-goals-Control Blood Sugar'),
        AppStatusTone.info,
      );
      expect(toneOf('profile-chip-allergies-Penicillin'), AppStatusTone.high);
      expect(
        toneOf('profile-chip-medications-Amlodipine'),
        AppStatusTone.normal,
      );
      expect(AppStatusColors.of(AppStatusTone.low).tint, AppColors.lowTint);
    });

    testWidgets('empty conditions and goals show None with Add', (
      tester,
    ) async {
      await _pumpProfile(
        tester,
        _profile(conditions: const [], goals: const []),
      );

      await _reveal(tester, find.byKey(const ValueKey('profile-add-goals')));
      expect(find.text('None'), findsNWidgets(2));
      await tester.tap(find.byKey(const ValueKey('profile-add-goals')));
      await tester.pumpAndSettle();
      expect(find.text('Edit profile destination'), findsOneWidget);
    });

    testWidgets('missing allergies and medications are small amber lines', (
      tester,
    ) async {
      await _pumpProfile(
        tester,
        _profile(allergies: const [], medications: const []),
      );

      for (final entry in {
        'missing-allergies-warning': 'No allergies added',
        'missing-medications-warning': 'No medications added',
      }.entries) {
        final line = find.byKey(ValueKey(entry.key));
        await tester.scrollUntilVisible(line, 200, scrollable: _scrollable);
        final text = tester.widget<Text>(
          find.descendant(of: line, matching: find.text(entry.value)),
        );
        expect(text.style?.color, AppColors.lowText);
        expect(text.style?.fontSize, lessThanOrEqualTo(12));
      }
    });
  });

  group('settings and language', () {
    testWidgets('settings rows show coming soon; dev row in debug only', (
      tester,
    ) async {
      await _pumpProfile(tester, _profile());

      final privacy = find.byKey(const ValueKey('profile-settings-privacy'));
      await _reveal(tester, privacy);
      expect(find.text('Privacy & consent'), findsOneWidget);
      expect(find.text('Notifications & alerts'), findsOneWidget);
      await tester.tap(privacy);
      await tester.pump();
      expect(find.text('Coming soon'), findsOneWidget);

      // flutter test runs in debug mode: the dev row is present here and
      // compiled out of release builds (kDebugMode).
      final dev = find.byKey(const ValueKey('profile-design-system-dev'));
      await _reveal(tester, dev);
      expect(find.text('Design System (dev)'), findsOneWidget);
      await tester.tap(dev);
      await tester.pumpAndSettle();
      expect(find.text('Design system destination'), findsOneWidget);
    });

    testWidgets('chevrons point to the end edge in both directions', (
      tester,
    ) async {
      for (final locale in const [Locale('en'), Locale('ar')]) {
        await _pumpProfile(tester, _profile(), locale: locale);
        final row = find.byKey(const ValueKey('profile-settings-privacy'));
        await tester.scrollUntilVisible(row, 200, scrollable: _scrollable);
        final chevron = tester.getCenter(
          find.descendant(
            of: row,
            matching: find.byIcon(Icons.chevron_right_rounded),
          ),
        );
        final rowCenter = tester.getCenter(row);
        if (locale.languageCode == 'ar') {
          expect(chevron.dx, lessThan(rowCenter.dx));
        } else {
          expect(chevron.dx, greaterThan(rowCenter.dx));
        }
      }
    });

    testWidgets('language: Auto / العربية / English; the current preference '
        'is selected and a tap applies and saves it', (tester) async {
      final store = FakeAppLocaleStore();
      await _pumpProfile(
        tester,
        _profile(),
        locale: const Locale('ar'),
        localeStore: store,
      );

      final system = find.byKey(const ValueKey('profile-language-system'));
      final arabic = find.byKey(const ValueKey('profile-language-ar'));
      final english = find.byKey(const ValueKey('profile-language-en'));
      await _reveal(tester, english);
      expect(find.text('يغيّر لغة التطبيق بالكامل'), findsOneWidget);
      expect(
        find.descendant(of: system, matching: find.text('تلقائي')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: system, matching: find.text('حسب لغة الجهاز')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: arabic, matching: find.text('العربية')),
        findsOneWidget,
      );
      expect(
        find.descendant(of: english, matching: find.text('English')),
        findsOneWidget,
      );
      expect(_segmentSelected(tester, system), isTrue);
      expect(_segmentSelected(tester, arabic), isFalse);

      await tester.tap(english);
      await tester.pumpAndSettle();

      // No "coming soon": the app switched to English right away.
      expect(find.text('قريبًا'), findsNothing);
      expect(find.text('Coming soon'), findsNothing);
      expect(store.writes, [AppLocalePreference.en]);
      await _reveal(tester, english);
      expect(_segmentSelected(tester, english), isTrue);
      expect(find.text('Changes the whole app language'), findsOneWidget);
      expect(Directionality.of(tester.element(english)), TextDirection.ltr);

      await tester.tap(system);
      await tester.pumpAndSettle();
      expect(store.writes, [
        AppLocalePreference.en,
        AppLocalePreference.system,
      ]);
      await _reveal(tester, system);
      expect(_segmentSelected(tester, system), isTrue);
      expect(Directionality.of(tester.element(system)), TextDirection.rtl);
    });

    testWidgets('a saved preference is shown as selected', (tester) async {
      await _pumpProfile(
        tester,
        _profile(),
        initialLocale: AppLocalePreference.en,
      );
      final english = find.byKey(const ValueKey('profile-language-en'));
      await _reveal(tester, english);
      expect(_segmentSelected(tester, english), isTrue);
    });

    testWidgets('Privacy policy row: document icon on neutral tint, separate '
        'from Privacy & consent, opens the policy', (tester) async {
      await _pumpProfile(tester, _profile());

      final row = find.byKey(const ValueKey('profile-settings-privacy-policy'));
      await _reveal(tester, row);
      expect(
        find.descendant(of: row, matching: find.text('Privacy policy')),
        findsOneWidget,
      );
      final tile = tester.widget<AppIconTile>(
        find.descendant(of: row, matching: find.byType(AppIconTile)),
      );
      expect(tile.icon, Icons.description_outlined);
      expect(tile.tint, AppColors.neutralTint);
      expect(
        find.byKey(const ValueKey('profile-settings-privacy')),
        findsOneWidget,
      );

      await tester.tap(row);
      await tester.pumpAndSettle();
      expect(find.text('Privacy policy destination'), findsOneWidget);
    });
  });

  group('sign out', () {
    testWidgets('signs out without a confirmation and goes to Splash', (
      tester,
    ) async {
      final authRepository = _FakeAuthRepository();
      await _pumpProfile(tester, _profile(), authRepository: authRepository);

      final button = find.byKey(const ValueKey('profile-sign-out-button'));
      await _reveal(tester, button);
      expect(
        tester.widget<AppButton>(button).variant,
        AppButtonVariant.destructiveSoft,
      );
      await tester.tap(button);
      await tester.pumpAndSettle();

      expect(find.byType(AppConfirmDialog), findsNothing);
      expect(authRepository.signOutCallCount, 1);
      expect(find.text('Splash destination'), findsOneWidget);
    });

    testWidgets('shows a spinner while signing out', (tester) async {
      final completer = Completer<void>();
      final authRepository = _FakeAuthRepository(signOutGate: completer);
      await _pumpProfile(tester, _profile(), authRepository: authRepository);

      final button = find.byKey(const ValueKey('profile-sign-out-button'));
      await _reveal(tester, button);
      await tester.tap(button);
      await tester.pump();

      expect(tester.widget<AppButton>(button).isLoading, isTrue);
      completer.complete();
      await tester.pumpAndSettle();
      expect(find.text('Splash destination'), findsOneWidget);
    });
  });

  group('states', () {
    testWidgets('header edit button opens edit profile', (tester) async {
      await _pumpProfile(tester, _profile());

      expect(find.text('Profile'), findsWidgets);
      await tester.tap(find.byKey(const ValueKey('profile-edit-button')));
      await tester.pumpAndSettle();
      expect(find.text('Edit profile destination'), findsOneWidget);
    });

    testWidgets('shows a skeleton while loading', (tester) async {
      final gate = Completer<ProfileModel>();
      await _pumpProfile(
        tester,
        _profile(),
        repository: _FakeProfileRepository(profile: _profile(), gate: gate),
        settle: false,
      );

      expect(find.byKey(const ValueKey('profile-loading')), findsOneWidget);
      expect(find.byType(AppSkeleton), findsWidgets);
      gate.complete(_profile());
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('profile-loading')), findsNothing);
    });

    testWidgets('shows an error state with retry', (tester) async {
      final repository = _FakeProfileRepository(
        profile: _profile(),
        failures: 100,
      );
      await _pumpProfile(tester, _profile(), repository: repository);

      expect(find.byKey(const ValueKey('profile-error')), findsOneWidget);
      expect(find.text('Unable to load profile'), findsOneWidget);

      repository.failures = 0;
      await tester.tap(find.byKey(const ValueKey('profile-retry-button')));
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('profile-identity-card')),
        findsOneWidget,
      );
    });

    testWidgets('the list clears the floating navigation', (tester) async {
      await _pumpProfile(tester, _profile());

      final list = tester.widget<ListView>(
        find.byKey(const ValueKey('profile-list')),
      );
      final padding = list.padding! as EdgeInsets;
      expect(
        padding.bottom,
        DashboardBottomNavigation.scrollClearance(
          tester.element(find.byKey(const ValueKey('profile-list'))),
        ),
      );
      expect(
        find.byKey(const ValueKey('bottom-nav-profile-true')),
        findsOneWidget,
      );
    });
  });
}

final _scrollable = find.byType(Scrollable).first;

/// Scrolls [finder] into the middle of the list, clear of the floating
/// navigation, so it can be tapped.
Future<void> _reveal(WidgetTester tester, Finder finder) async {
  await tester.scrollUntilVisible(finder, 200, scrollable: _scrollable);
  await Scrollable.ensureVisible(tester.element(finder), alignment: 0.5);
  await tester.pumpAndSettle();
}

/// The value+unit run of a health tile (with its bidi marks).
String _tileRich(WidgetTester tester, String id) {
  final rich = tester.widget<RichText>(
    find.descendant(
      of: find.byKey(ValueKey('profile-tile-$id')),
      matching: find.byWidgetPredicate(
        (widget) =>
            widget is RichText &&
            widget.text.toPlainText().startsWith(kLeftToRightIsolate),
      ),
    ),
  );
  return rich.text.toPlainText();
}

Future<void> _pumpProfile(
  WidgetTester tester,
  ProfileModel profile, {
  Locale locale = const Locale('en'),
  AuthRepository? authRepository,
  _FakeProfileRepository? repository,
  FakeAppLocaleStore? localeStore,
  AppLocalePreference initialLocale = AppLocalePreference.system,
  bool settle = true,
}) async {
  // The device language is the test locale, so "Auto" resolves to it.
  tester.platformDispatcher.localesTestValue = [locale];
  addTearDown(tester.platformDispatcher.clearLocalesTestValue);

  tester.view.physicalSize = const Size(430, 1000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);

  final router = GoRouter(
    initialLocation: AppRoutes.profile,
    routes: [
      GoRoute(
        path: AppRoutes.splash,
        builder: (_, _) => const Text('Splash destination'),
      ),
      GoRoute(
        path: AppRoutes.profileEdit,
        builder: (_, _) => const Text('Edit profile destination'),
      ),
      GoRoute(path: AppRoutes.profile, builder: (_, _) => const ProfilePage()),
      GoRoute(
        path: AppRoutes.devDesignSystem,
        builder: (_, _) => const Text('Design system destination'),
      ),
      GoRoute(
        path: AppRoutes.privacyPolicy,
        builder: (_, _) => const Text('Privacy policy destination'),
      ),
    ],
  );

  await tester.pumpWidget(
    ProviderScope(
      overrides: [
        profileRepositoryProvider.overrideWith(
          (ref) => repository ?? _FakeProfileRepository(profile: profile),
        ),
        profileAuthRepositoryProvider.overrideWith(
          (ref) => authRepository ?? _FakeAuthRepository(),
        ),
        appLocaleStoreProvider.overrideWithValue(
          localeStore ?? FakeAppLocaleStore(),
        ),
        initialAppLocalePreferenceProvider.overrideWithValue(initialLocale),
      ],
      // Same wiring as RepoCareApp: the preference drives the locale.
      child: Consumer(
        builder: (context, ref, _) => MaterialApp.router(
          locale: ref.watch(appLocaleControllerProvider).locale,
          routerConfig: router,
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
        ),
      ),
    ),
  );
  if (settle) {
    await tester.pumpAndSettle();
  } else {
    await tester.pump();
  }
}

bool _segmentSelected(WidgetTester tester, Finder segment) =>
    tester.getSemantics(segment).flagsCollection.isSelected == Tristate.isTrue;

ProfileModel _profile({
  int? age = 32,
  String gender = 'MALE',
  double? heightCm = 174,
  double? weightKg = 68.5,
  List<String> conditions = const ['Heart Disease'],
  List<String> goals = const ['Control Blood Sugar'],
  List<String> allergies = const ['Penicillin'],
  List<String> medications = const ['Amlodipine'],
}) {
  return ProfileModel(
    uid: 'uid-1',
    email: 'ahmed@example.com',
    fullName: 'Ahmed',
    age: age,
    gender: gender,
    heightCm: heightCm,
    weightKg: weightKg,
    chronicConditions: conditions,
    healthGoals: goals,
    allergies: allergies,
    medications: medications,
  );
}

class _FakeProfileRepository implements ProfileRepository {
  _FakeProfileRepository({required this.profile, this.gate, this.failures = 0});

  final ProfileModel profile;
  final Completer<ProfileModel>? gate;
  int failures;

  @override
  Future<ProfileModel> getProfile() async {
    if (failures > 0) {
      failures -= 1;
      throw Exception('offline');
    }
    final pending = gate;
    if (pending != null && !pending.isCompleted) {
      return pending.future;
    }
    return profile;
  }

  @override
  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) {
    throw UnimplementedError();
  }
}

class _FakeAuthRepository implements AuthRepository {
  _FakeAuthRepository({this.signOutGate});

  final Completer<void>? signOutGate;
  int signOutCallCount = 0;

  @override
  Stream<User?> authStateChanges() {
    return const Stream.empty();
  }

  @override
  Future<CompleteRegistrationResponseModel> completeRegistration(
    CompleteRegistrationRequestModel request,
  ) async {
    return const CompleteRegistrationResponseModel(profileCompleted: true);
  }

  @override
  Future<void> createUserWithEmailAndPassword({
    required String email,
    required String password,
    String? displayName,
  }) async {}

  @override
  FirebaseAuthSession? getCurrentFirebaseSession() {
    return const FirebaseAuthSession(
      email: 'ahmed@example.com',
      displayName: 'Ahmed',
    );
  }

  @override
  User? getCurrentFirebaseUser() {
    return null;
  }

  @override
  Future<CurrentUserModel> getCurrentUser() async {
    return const CurrentUserModel(
      uid: 'uid-1',
      email: 'ahmed@example.com',
      displayName: 'Ahmed',
      profileCompleted: true,
    );
  }

  @override
  Future<String?> getIdToken({bool forceRefresh = false}) async {
    return 'test-token';
  }

  @override
  Future<void> sendPasswordResetEmail({required String email}) async {}

  @override
  Future<void> signInWithEmailAndPassword({
    required String email,
    required String password,
  }) async {}

  @override
  Future<void> signOut() async {
    signOutCallCount += 1;
    await signOutGate?.future;
  }
}
