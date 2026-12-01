import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/devices/domain/nightscout_setup_guide.dart';
import 'package:mobile/features/devices/presentation/pages/nightscout_setup_guide_page.dart';
import 'package:mobile/features/devices/presentation/providers/nightscout_providers.dart';
import 'package:mobile/l10n/app_localizations.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

void main() {
  test('four sections with stable keys, the documented links, and empty '
      'screenshot slots', () {
    for (final l10n in [AppLocalizationsEn(), AppLocalizationsAr()]) {
      final sections = nightscoutGuideSections(l10n);
      expect(sections.map((s) => s.key), [
        'general',
        'medtronic',
        'dexcom',
        'existing',
      ]);
      for (final section in sections) {
        expect(section.screenshot, isNull, reason: section.key);
        expect(section.steps, isNotEmpty);
        expect(section.links, isNotEmpty);
      }
      expect(
        {
          for (final section in sections)
            for (final link in section.links) link.url.toString(),
        },
        {
          'https://nightscoutpro.com/knowledge-base/account-setup/',
          'https://nightscoutpro.com/knowledge-base/medtronic/',
          'https://nightscoutpro.com/knowledge-base/dexcom/',
          'https://nightscout.github.io/nightscout/admin_tools/',
        },
      );
    }
  });

  testWidgets('shows the credentials notice, four sections, verification '
      'notes, no images, and opens links externally', (tester) async {
    tester.view.physicalSize = const Size(430, 4000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    final opened = <Uri>[];

    await tester.pumpWidget(_app(opened));
    await tester.pumpAndSettle();

    expect(
      find.text(
        'RepoCare never asks for your Medtronic, Dexcom or Nightscout '
        'API-secret credentials.',
      ),
      findsOneWidget,
    );
    for (final key in ['general', 'medtronic', 'dexcom', 'existing']) {
      expect(
        find.byKey(ValueKey('nightscout-guide-section-$key')),
        findsOneWidget,
      );
    }
    expect(find.byType(Image), findsNothing);
    expect(
      find.text(
        'This route is documented by Nightscout Pro but has not been tested '
        'by RepoCare.',
      ),
      findsOneWidget,
    );
    expect(
      find.byKey(const ValueKey('nightscout-guide-note-general')),
      findsOneWidget,
    );
    expect(find.textContaining('Admin Tools'), findsWidgets);

    await tester.tap(
      find.byKey(const ValueKey('nightscout-guide-link-medtronic-medtronic')),
    );
    await tester.pumpAndSettle();
    await tester.tap(
      find.byKey(const ValueKey('nightscout-guide-link-existing-admin-tools')),
    );
    await tester.pumpAndSettle();
    expect(opened, [
      Uri.parse('https://nightscoutpro.com/knowledge-base/medtronic/'),
      Uri.parse('https://nightscout.github.io/nightscout/admin_tools/'),
    ]);
  });

  testWidgets('a link that cannot be opened is reported', (tester) async {
    tester.view.physicalSize = const Size(430, 4000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(_app([], opens: false));
    await tester.pumpAndSettle();
    await tester.tap(
      find.byKey(const ValueKey('nightscout-guide-link-dexcom-dexcom')),
    );
    await tester.pumpAndSettle();
    expect(find.text("Couldn't open the link."), findsOneWidget);
  });

  testWidgets('Arabic guide fits a narrow phone with large text', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(320, 640);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(
      _app([], locale: const Locale('ar'), textScale: 1.6),
    );
    await tester.pumpAndSettle();
    expect(tester.takeException(), isNull);
    expect(find.text('إعداد Nightscout'), findsOneWidget);
    expect(
      Directionality.of(tester.element(find.byType(ListView))),
      TextDirection.rtl,
    );

    // Scroll through every section; nothing may overflow on the way.
    for (final key in ['general', 'medtronic', 'dexcom', 'existing']) {
      await tester.scrollUntilVisible(
        find.byKey(ValueKey('nightscout-guide-section-$key')),
        300,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull, reason: key);
    }
    expect(find.text('لديك Nightscout بالفعل؟'), findsOneWidget);
  });
}

Widget _app(
  List<Uri> opened, {
  bool opens = true,
  Locale? locale,
  double textScale = 1,
}) {
  return ProviderScope(
    overrides: [
      nightscoutLinkLauncherProvider.overrideWith(
        (ref) => (uri) async {
          opened.add(uri);
          return opens;
        },
      ),
    ],
    child: MaterialApp(
      locale: locale,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
      builder: (context, child) => MediaQuery(
        data: MediaQuery.of(
          context,
        ).copyWith(textScaler: TextScaler.linear(textScale)),
        child: child!,
      ),
      home: const NightscoutSetupGuidePage(),
    ),
  );
}
