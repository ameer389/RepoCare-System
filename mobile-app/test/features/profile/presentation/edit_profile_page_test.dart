import 'dart:async';
import 'dart:ui' show Tristate;

import 'package:firebase_auth/firebase_auth.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/core/widgets/app_choice_chip.dart';
import 'package:mobile/core/widgets/app_confirm_dialog.dart';
import 'package:mobile/core/widgets/app_info_note.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/app_text_entry_sheet.dart';
import 'package:mobile/core/widgets/app_text_field.dart';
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
import 'package:mobile/features/profile/presentation/pages/edit_profile_page.dart';
import 'package:mobile/features/profile/presentation/pages/profile_page.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  group('form', () {
    testWidgets('pre-fills the profile values', (tester) async {
      await _pumpEdit(tester, _FakeProfileRepository());

      expect(find.text('Edit profile'), findsOneWidget);
      expect(_fieldText(tester, 'edit-full-name-field'), 'Ahmed');
      expect(_fieldText(tester, 'edit-email-field'), 'ahmed@example.com');
      expect(_fieldText(tester, 'edit-age-field'), '32');
      expect(_fieldText(tester, 'edit-height-field'), '174');
      expect(_fieldText(tester, 'edit-weight-field'), '68');
      expect(
        find.byKey(const ValueKey('edit-chip-chronic-Hypertension')),
        findsOneWidget,
      );
    });

    testWidgets('email is read-only, left to right, locked', (tester) async {
      await _pumpEdit(
        tester,
        _FakeProfileRepository(),
        locale: const Locale('ar'),
      );

      final email = tester.widget<TextField>(_field('edit-email-field'));
      expect(email.enabled, isFalse);
      expect(email.readOnly, isTrue);
      expect(email.textDirection, TextDirection.ltr);
      expect(email.decoration?.fillColor, AppColors.neutralTint);
      expect(find.byKey(const ValueKey('edit-email-lock')), findsOneWidget);
      expect(find.text('لا يمكن تغيير البريد الإلكتروني'), findsOneWidget);
    });

    testWidgets('fields show units as suffixes (ar)', (tester) async {
      await _pumpEdit(
        tester,
        _FakeProfileRepository(),
        locale: const Locale('ar'),
      );

      expect(
        tester
            .widget<TextField>(_field('edit-age-field'))
            .decoration
            ?.suffixText,
        'سنة',
      );
      expect(
        tester
            .widget<TextField>(_field('edit-height-field'))
            .decoration
            ?.suffixText,
        'سم',
      );
      expect(
        tester
            .widget<TextField>(_field('edit-weight-field'))
            .decoration
            ?.suffixText,
        'كجم',
      );
      expect(
        tester.widget<TextField>(_field('edit-full-name-field')).autofillHints,
        contains(AutofillHints.name),
      );
    });

    testWidgets('gender is a segmented tab pair', (tester) async {
      await _pumpEdit(tester, _FakeProfileRepository());

      bool selected(String value) =>
          tester
              .getSemantics(find.byKey(ValueKey('edit-gender-$value')))
              .flagsCollection
              .isSelected ==
          Tristate.isTrue;

      expect(selected('MALE'), isTrue);
      expect(selected('FEMALE'), isFalse);

      await tester.tap(find.byKey(const ValueKey('edit-gender-FEMALE')));
      await tester.pumpAndSettle();
      expect(selected('FEMALE'), isTrue);
      expect(selected('MALE'), isFalse);
    });

    testWidgets('save shows the existing validation messages', (tester) async {
      await _pumpEdit(tester, _FakeProfileRepository());

      await tester.enterText(_field('edit-full-name-field'), '');
      await tester.enterText(_field('edit-age-field'), '0');
      await tester.enterText(_field('edit-height-field'), '');
      await tester.enterText(_field('edit-weight-field'), '0');
      await tester.tap(find.byKey(const ValueKey('edit-save-button')));
      await tester.pumpAndSettle();

      expect(find.text('Full name is required'), findsOneWidget);
      expect(find.text('Enter an age from 1 to 120.'), findsOneWidget);
      expect(find.text('Enter a height from 50 to 250 cm.'), findsOneWidget);
      expect(find.text('Enter a weight from 2 to 400 kg.'), findsOneWidget);
    });
  });

  group('lists', () {
    testWidgets('chips use the list palettes and localized labels', (
      tester,
    ) async {
      await _pumpEdit(
        tester,
        _FakeProfileRepository(),
        locale: const Locale('ar'),
      );

      AppChoiceChip chipOf(String key) => tester.widget<AppChoiceChip>(
        find.descendant(
          of: find.byKey(ValueKey(key)),
          matching: find.byType(AppChoiceChip),
        ),
      );

      await _reveal(
        tester,
        find.byKey(const ValueKey('edit-chip-medications-Amlodipine')),
      );
      expect(chipOf('edit-chip-chronic-Hypertension').tone, AppStatusTone.low);
      expect(chipOf('edit-chip-chronic-Hypertension').label, 'ارتفاع ضغط الدم');
      expect(
        chipOf('edit-chip-goals-Monitor Vital Signs').tone,
        AppStatusTone.info,
      );
      expect(chipOf('edit-chip-allergies-Pollen').tone, AppStatusTone.high);
      expect(chipOf('edit-chip-allergies-Pollen').label, bidiIsolate('Pollen'));
      expect(
        chipOf('edit-chip-medications-Amlodipine').tone,
        AppStatusTone.normal,
      );
    });

    for (final entry in const {
      'chronic': 'Asthma',
      'goals': 'Sleep better',
      'allergies': 'Dust',
      'medications': 'Vitamin D',
    }.entries) {
      testWidgets('adds and removes ${entry.key} through the sheet', (
        tester,
      ) async {
        await _pumpEdit(tester, _FakeProfileRepository());

        await _addValue(tester, entry.key, entry.value);
        expect(find.byType(AppTextEntrySheet), findsNothing);
        final chip = find.byKey(
          ValueKey('edit-chip-${entry.key}-${entry.value}'),
        );
        expect(chip, findsOneWidget);
        expect(find.text(bidiIsolate(entry.value)), findsOneWidget);

        await _reveal(tester, _removeChip(entry.key, entry.value));
        await tester.tap(_removeChip(entry.key, entry.value));
        await tester.pumpAndSettle();
        expect(chip, findsNothing);
      });
    }

    testWidgets('the add sheet keeps the existing validation', (tester) async {
      await _pumpEdit(tester, _FakeProfileRepository());

      await _openAddSheet(tester, 'allergies');
      expect(find.byType(AppTextEntrySheet), findsOneWidget);
      expect(find.text('Allergies'), findsWidgets);

      await tester.tap(find.byKey(const ValueKey('edit-add-value-confirm')));
      await tester.pumpAndSettle();
      expect(
        find.text('Each item must contain 1 to 100 characters.'),
        findsOneWidget,
      );

      await tester.enterText(
        find.byKey(const ValueKey('edit-add-value-field')),
        'Pollen',
      );
      await tester.tap(find.byKey(const ValueKey('edit-add-value-confirm')));
      await tester.pumpAndSettle();
      expect(find.text('This item is already in the list.'), findsOneWidget);

      await tester.tap(find.byKey(AppTextEntrySheet.cancelKey));
      await tester.pumpAndSettle();
      expect(find.byType(AppTextEntrySheet), findsNothing);
    });

    testWidgets('saved chips carry no leading icon, only the remove '
        'action', (tester) async {
      await _pumpEdit(tester, _FakeProfileRepository());

      for (final key in [
        'edit-chip-chronic-Hypertension',
        'edit-chip-goals-Monitor Vital Signs',
      ]) {
        final chip = find.byKey(ValueKey(key));
        await _reveal(tester, chip);
        final icons = tester
            .widgetList<Icon>(
              find.descendant(of: chip, matching: find.byType(Icon)),
            )
            .map((icon) => icon.icon);
        expect(icons, [Icons.close_rounded], reason: key);
      }
    });

    testWidgets('quick picks add the exact stored English value', (
      tester,
    ) async {
      final repository = _FakeProfileRepository();
      await _pumpEdit(tester, repository, locale: const Locale('ar'));

      // Selected options are not offered again.
      expect(
        find.byKey(const ValueKey('edit-quick-chronic-Hypertension')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('edit-quick-goals-Monitor Vital Signs')),
        findsNothing,
      );

      final pick = find.byKey(
        const ValueKey('edit-quick-chronic-Heart Disease'),
      );
      await _reveal(tester, pick);
      expect(tester.widget<AppChoiceChip>(pick).label, 'أمراض القلب');
      await tester.tap(pick);
      await tester.pumpAndSettle();

      expect(pick, findsNothing);
      expect(
        find.byKey(const ValueKey('edit-chip-chronic-Heart Disease')),
        findsOneWidget,
      );

      final goal = find.byKey(
        const ValueKey('edit-quick-goals-Understand Medical Reports'),
      );
      await _reveal(tester, goal);
      await tester.tap(goal);
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('edit-save-button')));
      await tester.pumpAndSettle();
      expect(repository.lastRequest?.chronicConditions, [
        'Hypertension',
        'Heart Disease',
      ]);
      expect(repository.lastRequest?.healthGoals, [
        'Monitor Vital Signs',
        'Understand Medical Reports',
      ]);
    });
  });

  group('leaving', () {
    testWidgets('back without changes returns to Profile', (tester) async {
      await _pumpEdit(tester, _FakeProfileRepository());

      await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
      await tester.pumpAndSettle();

      expect(find.byType(AppConfirmDialog), findsNothing);
      expect(find.byType(ProfilePage), findsOneWidget);
    });

    testWidgets('back with changes asks to discard; Stay keeps the form', (
      tester,
    ) async {
      await _pumpEdit(tester, _FakeProfileRepository());

      await tester.enterText(_field('edit-full-name-field'), 'Ahmed Ali');
      await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
      await tester.pumpAndSettle();

      expect(find.byType(AppConfirmDialog), findsOneWidget);
      expect(find.text('Discard changes?'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('edit-discard-stay')));
      await tester.pumpAndSettle();
      expect(find.byType(EditProfilePage), findsOneWidget);
      expect(_fieldText(tester, 'edit-full-name-field'), 'Ahmed Ali');

      await tester.tap(find.byKey(const ValueKey('edit-cancel-button')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('edit-discard-confirm')));
      await tester.pumpAndSettle();
      expect(find.byType(ProfilePage), findsOneWidget);
    });
  });

  group('action bar', () {
    testWidgets('no bottom navigation: the bar sits at the bottom above the '
        'safe area and above the keyboard while typing', (tester) async {
      tester.view.padding = const FakeViewPadding(bottom: 24);
      addTearDown(tester.view.resetPadding);
      await _pumpEdit(tester, _FakeProfileRepository());

      expect(find.byType(DashboardBottomNavigation), findsNothing);
      expect(
        find.byKey(const ValueKey('bottom-nav-profile-true')),
        findsNothing,
      );

      final bar = find.byKey(const ValueKey('edit-action-bar'));
      expect(tester.getRect(bar).bottom, closeTo(1000, 0.5));
      final save = tester.getRect(
        find.byKey(const ValueKey('edit-save-button')),
      );
      // Bar padding (12) + the bottom safe area (24) under the buttons.
      expect(save.bottom, closeTo(1000 - 24 - 12, 0.5));

      tester.view.viewInsets = const FakeViewPadding(bottom: 300);
      addTearDown(tester.view.resetViewInsets);
      await tester.pumpAndSettle();

      expect(find.byType(DashboardBottomNavigation), findsNothing);
      final typingBar = tester.getRect(bar);
      expect(typingBar.bottom, closeTo(700, 0.5));
      expect(
        tester.getRect(find.byKey(const ValueKey('edit-save-button'))).bottom,
        lessThan(700),
      );
    });

    testWidgets('save shows a spinner, then the success message on '
        'Profile', (tester) async {
      final gate = Completer<void>();
      final repository = _FakeProfileRepository(updateGate: gate);
      await _pumpEdit(tester, repository);

      await tester.enterText(_field('edit-full-name-field'), 'Ahmed Ali');
      await tester.tap(find.byKey(const ValueKey('edit-save-button')));
      await tester.pump();

      expect(
        tester
            .widget<AppButton>(find.byKey(const ValueKey('edit-save-button')))
            .isLoading,
        isTrue,
      );
      expect(
        tester
            .widget<AppButton>(find.byKey(const ValueKey('edit-cancel-button')))
            .onPressed,
        isNull,
      );

      gate.complete();
      await tester.pumpAndSettle();
      expect(repository.lastRequest?.fullName, 'Ahmed Ali');
      expect(find.text('Profile updated successfully'), findsOneWidget);
      expect(find.byType(ProfilePage), findsOneWidget);
    });

    testWidgets('a failed save shows the error note above the buttons', (
      tester,
    ) async {
      await _pumpEdit(tester, _FakeProfileRepository(failUpdate: true));

      await tester.tap(find.byKey(const ValueKey('edit-save-button')));
      await tester.pumpAndSettle();

      final note = find.byKey(const ValueKey('edit-submit-error'));
      expect(note, findsOneWidget);
      expect(tester.widget<AppInfoNote>(note).tone, AppInfoNoteTone.error);
      expect(find.text('Unable to update profile'), findsOneWidget);
      expect(
        tester.getRect(note).bottom,
        lessThan(
          tester.getRect(find.byKey(const ValueKey('edit-save-button'))).top,
        ),
      );
      expect(find.byType(EditProfilePage), findsOneWidget);
    });

    testWidgets('saving allergies refreshes Profile and clears its hint', (
      tester,
    ) async {
      final repository = _FakeProfileRepository(
        profile: _profile(allergies: const [], medications: const []),
      );
      await _pumpEdit(tester, repository);

      await _addValue(tester, 'allergies', 'Pollen');
      await _addValue(tester, 'medications', 'Vitamin D');
      await tester.tap(find.byKey(const ValueKey('edit-save-button')));
      await tester.pumpAndSettle();

      expect(repository.lastRequest?.allergies, ['Pollen']);
      expect(repository.lastRequest?.medications, ['Vitamin D']);
      expect(find.byType(ProfilePage), findsOneWidget);
      expect(
        find.byKey(const ValueKey('profile-completion-hint')),
        findsNothing,
      );
      expect(
        find.byKey(const ValueKey('profile-optional-details-badge')),
        findsNothing,
      );
    });
  });

  testWidgets('a load error shows retry', (tester) async {
    await _pumpEdit(tester, _FakeProfileRepository(failLoads: 100));

    expect(find.byKey(const ValueKey('edit-profile-error')), findsOneWidget);
    expect(find.byKey(const ValueKey('edit-action-bar')), findsNothing);
  });

  testWidgets('labels sit above the fields', (tester) async {
    await _pumpEdit(tester, _FakeProfileRepository());

    final nameField = find.byKey(const ValueKey('edit-full-name-field'));
    final label = find.descendant(
      of: nameField,
      matching: find.byKey(AppTextField.labelAboveKey),
    );
    expect(
      tester.getRect(label).bottom,
      lessThanOrEqualTo(tester.getRect(_field('edit-full-name-field')).top),
    );
  });
}

Future<void> _pumpEdit(
  WidgetTester tester,
  _FakeProfileRepository repository, {
  Locale locale = const Locale('en'),
}) async {
  tester.view.physicalSize = const Size(430, 1000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);

  final router = GoRouter(
    initialLocation: AppRoutes.profileEdit,
    routes: [
      GoRoute(path: AppRoutes.profile, builder: (_, _) => const ProfilePage()),
      GoRoute(
        path: AppRoutes.profileEdit,
        builder: (_, _) => const EditProfilePage(),
      ),
    ],
  );

  await tester.pumpWidget(
    ProviderScope(
      overrides: [
        profileRepositoryProvider.overrideWith((ref) => repository),
        profileAuthRepositoryProvider.overrideWith(
          (ref) => _FakeAuthRepository(),
        ),
      ],
      child: MaterialApp.router(
        locale: locale,
        routerConfig: router,
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
      ),
    ),
  );
  await tester.pumpAndSettle();
}

final _scrollable = find.byType(Scrollable).first;

Finder _field(String key) {
  return find.descendant(
    of: find.byKey(ValueKey(key)),
    matching: find.byType(TextField),
  );
}

String? _fieldText(WidgetTester tester, String key) {
  return tester.widget<TextField>(_field(key)).controller?.text;
}

/// Scrolls [finder] into the middle of the form, clear of the action bar.
Future<void> _reveal(WidgetTester tester, Finder finder) async {
  await tester.scrollUntilVisible(finder, 200, scrollable: _scrollable);
  await Scrollable.ensureVisible(tester.element(finder), alignment: 0.5);
  await tester.pumpAndSettle();
}

Future<void> _openAddSheet(WidgetTester tester, String listKey) async {
  final add = find.byKey(ValueKey('edit-add-$listKey'));
  await _reveal(tester, add);
  await tester.tap(add);
  await tester.pumpAndSettle();
}

Future<void> _addValue(
  WidgetTester tester,
  String listKey,
  String value,
) async {
  await _openAddSheet(tester, listKey);
  await tester.enterText(
    find.byKey(const ValueKey('edit-add-value-field')),
    value,
  );
  await tester.tap(find.byKey(const ValueKey('edit-add-value-confirm')));
  await tester.pumpAndSettle();
}

Finder _removeChip(String listKey, String value) {
  return find.byKey(ValueKey('edit-remove-$listKey-$value'));
}

ProfileModel _profile({
  List<String> allergies = const ['Pollen'],
  List<String> medications = const ['Amlodipine'],
}) {
  return ProfileModel(
    uid: 'uid-1',
    email: 'ahmed@example.com',
    fullName: 'Ahmed',
    age: 32,
    gender: 'MALE',
    heightCm: 174,
    weightKg: 68,
    chronicConditions: const ['Hypertension'],
    healthGoals: const ['Monitor Vital Signs'],
    allergies: allergies,
    medications: medications,
  );
}

class _FakeProfileRepository implements ProfileRepository {
  _FakeProfileRepository({
    ProfileModel? profile,
    this.updateGate,
    this.failUpdate = false,
    this.failLoads = 0,
  }) : profile = profile ?? _profile();

  ProfileModel profile;
  final Completer<void>? updateGate;
  final bool failUpdate;
  int failLoads;
  UpdateProfileRequestModel? lastRequest;

  @override
  Future<ProfileModel> getProfile() async {
    if (failLoads > 0) {
      failLoads -= 1;
      throw Exception('offline');
    }
    return profile;
  }

  @override
  Future<UpdateProfileResponseModel> updateProfile(
    UpdateProfileRequestModel request,
  ) async {
    lastRequest = request;
    await updateGate?.future;
    if (failUpdate) {
      throw Exception('server error');
    }
    profile = ProfileModel(
      uid: profile.uid,
      email: profile.email,
      fullName: request.fullName,
      age: request.age,
      gender: request.gender,
      heightCm: request.heightCm,
      weightKg: request.weightKg,
      chronicConditions: request.chronicConditions,
      healthGoals: request.healthGoals,
      allergies: request.allergies,
      medications: request.medications,
    );
    return const UpdateProfileResponseModel(
      success: true,
      message: 'Updated',
      updatedAt: '2026-09-13T12:00:00Z',
    );
  }
}

class _FakeAuthRepository implements AuthRepository {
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
  Future<void> signOut() async {}
}
