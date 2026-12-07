import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_formatting.dart';
import 'package:mobile/features/devices/presentation/widgets/medtronic_formatting.dart';
import 'package:mobile/features/trends/presentation/pages/trends_page.dart';
import 'package:mobile/l10n/app_localizations.dart';

import '../../devices/devices_test_helpers.dart';

// The relative-time strings moved from medtronicAge* to the generic
// relativeMinutesAgo / relativeHoursAgo keys with the same wording: every
// caller still renders the same text.
void main() {
  final now = DateTime(2026, 3, 10, 12);

  setUpAll(() async {
    await initializeDateFormatting('en');
    await initializeDateFormatting('ar');
  });

  group('dashboardRelativeTime', () {
    test('English', () async {
      final l10n = await AppLocalizations.delegate.load(const Locale('en'));
      String at(Duration ago) =>
          dashboardRelativeTime(now.subtract(ago), now, l10n);

      expect(at(Duration.zero), 'Just now');
      expect(at(const Duration(seconds: -30)), 'Just now');
      expect(at(const Duration(minutes: 1)), '1 minute ago');
      expect(at(const Duration(minutes: 5)), '5 minutes ago');
      expect(at(const Duration(hours: 1)), '1 hour ago');
      expect(at(const Duration(hours: 3, minutes: 20)), '3 hours ago');
      expect(at(const Duration(days: 2)), 'Mar 8');
    });

    test('Arabic', () async {
      final l10n = await AppLocalizations.delegate.load(const Locale('ar'));
      String at(Duration ago) =>
          dashboardRelativeTime(now.subtract(ago), now, l10n);

      expect(at(Duration.zero), 'الآن');
      expect(at(const Duration(minutes: 1)), 'قبل دقيقة واحدة');
      expect(at(const Duration(minutes: 2)), 'قبل دقيقتين');
      expect(at(const Duration(minutes: 5)), 'قبل 5 دقائق');
      expect(at(const Duration(hours: 2)), 'قبل ساعتين');
      expect(at(const Duration(hours: 3)), 'قبل 3 ساعات');
    });
  });

  test('Medtronic formatAge uses the same strings', () async {
    final en = await AppLocalizations.delegate.load(const Locale('en'));
    final ar = await AppLocalizations.delegate.load(const Locale('ar'));

    expect(formatAge(0, en), 'Just now');
    expect(formatAge(12, en), '12 minutes ago');
    expect(formatAge(95, en), '1 hour ago');
    expect(formatAge(1, ar), 'قبل دقيقة واحدة');
    expect(formatAge(180, ar), 'قبل 3 ساعات');
  });

  for (final locale in const [Locale('en'), Locale('ar')]) {
    testWidgets('the Trends header still reads "Updated …" '
        '(${locale.languageCode})', (tester) async {
      await tester.pumpWidget(
        MaterialApp(
          locale: locale,
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: Scaffold(
            body: TrendsHeader(
              generatedAt: now.subtract(const Duration(minutes: 5)),
              now: now,
            ),
          ),
        ),
      );

      final text = withoutBidiMarks(
        tester.widget<Text>(find.byKey(const ValueKey('trends-updated'))).data!,
      );
      expect(
        text,
        locale.languageCode == 'en'
            ? 'Updated 5 minutes ago'
            : contains('قبل 5 دقائق'),
      );
    });
  }
}
