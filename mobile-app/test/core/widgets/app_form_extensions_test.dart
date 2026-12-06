import 'dart:ui' show Tristate;

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_choice_chip.dart';
import 'package:mobile/core/widgets/app_info_note.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/app_text_entry_sheet.dart';
import 'package:mobile/core/widgets/app_text_field.dart';
import 'package:mobile/l10n/app_localizations.dart';

import 'widget_test_harness.dart';

void main() {
  group('AppTextField additions', () {
    for (final direction in bothDirections) {
      testWidgets('label above, suffix text and icon (${direction.name})', (
        tester,
      ) async {
        await pumpComponent(
          tester,
          AppTextField(
            label: 'Height',
            labelPlacement: AppTextFieldLabel.above,
            suffixText: 'cm',
            prefixIcon: Icons.lock_outline_rounded,
            suffixIcon: const Icon(Icons.visibility_outlined),
            inputFormatters: [FilteringTextInputFormatter.digitsOnly],
          ),
          direction: direction,
        );

        final label = find.byKey(AppTextField.labelAboveKey);
        expect(find.text('Height'), findsOneWidget);
        final field = tester.widget<TextField>(find.byType(TextField));
        expect(field.decoration?.labelText, isNull);
        expect(field.decoration?.suffixText, 'cm');
        expect(
          tester.getRect(label).bottom,
          lessThanOrEqualTo(tester.getRect(find.byType(TextField)).top),
        );

        // Lock at the start edge, eye at the end edge.
        final lock = tester.getCenter(find.byIcon(Icons.lock_outline_rounded));
        final eye = tester.getCenter(find.byIcon(Icons.visibility_outlined));
        if (direction == TextDirection.rtl) {
          expect(lock.dx, greaterThan(eye.dx));
        } else {
          expect(lock.dx, lessThan(eye.dx));
        }

        await tester.enterText(find.byType(TextField), '12a3');
        expect(field.controller, isNull);
        expect(find.text('123'), findsOneWidget);
      });
    }

    testWidgets('read-only disabled field with a fill', (tester) async {
      await pumpComponent(
        tester,
        AppTextField(
          controller: TextEditingController(text: 'a@b.co'),
          enabled: false,
          readOnly: true,
          textDirection: TextDirection.ltr,
          fillColor: AppColors.neutralTint,
        ),
        direction: TextDirection.rtl,
      );

      final field = tester.widget<TextField>(find.byType(TextField));
      expect(field.enabled, isFalse);
      expect(field.readOnly, isTrue);
      expect(field.textDirection, TextDirection.ltr);
      expect(field.decoration?.fillColor, AppColors.neutralTint);
    });
  });

  group('AppChoiceChip additions', () {
    testWidgets('read-only tone fills with the tone colours', (tester) async {
      await pumpComponent(
        tester,
        const AppChoiceChip.readOnly(
          label: 'Heart disease',
          tone: AppStatusTone.high,
          leading: Icon(Icons.favorite_border_rounded),
        ),
      );

      final material = tester.widget<Material>(
        find.descendant(
          of: find.byType(AppChoiceChip),
          matching: find.byType(Material),
        ),
      );
      expect(material.color, AppColors.highTint);
      final text = tester.widget<Text>(find.text('Heart disease'));
      expect(text.style?.color, AppColors.highText);
      final icon = tester.widget<IconTheme>(
        find
            .ancestor(
              of: find.byIcon(Icons.favorite_border_rounded),
              matching: find.byType(IconTheme),
            )
            .first,
      );
      expect(icon.data.color, AppColors.highText);
    });

    for (final direction in bothDirections) {
      testWidgets('trailing action is tappable at the end edge '
          '(${direction.name})', (tester) async {
        var removed = 0;
        await pumpComponent(
          tester,
          AppChoiceChip.readOnly(
            label: 'Pollen',
            tone: AppStatusTone.high,
            trailing: IconButton(
              key: const ValueKey('remove'),
              tooltip: 'Remove',
              onPressed: () => removed++,
              icon: const Icon(Icons.close_rounded),
            ),
          ),
          direction: direction,
        );

        final label = tester.getCenter(find.text('Pollen'));
        final remove = tester.getCenter(find.byKey(const ValueKey('remove')));
        if (direction == TextDirection.rtl) {
          expect(remove.dx, lessThan(label.dx));
        } else {
          expect(remove.dx, greaterThan(label.dx));
        }
        await tester.tap(find.byKey(const ValueKey('remove')));
        expect(removed, 1);
        expect(find.byTooltip('Remove'), findsOneWidget);
      });
    }

    testWidgets('multi-select chips are not in an exclusive group', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        AppChoiceChip(
          label: 'Diabetes',
          selected: true,
          exclusive: false,
          showCheck: true,
          onSelected: () {},
        ),
      );

      final node = tester.getSemantics(find.byType(AppChoiceChip));
      expect(node.flagsCollection.isSelected, Tristate.isTrue);
      expect(node.flagsCollection.isInMutuallyExclusiveGroup, isFalse);
      expect(find.byKey(AppChoiceChip.checkKey), findsOneWidget);
    });
  });

  testWidgets('AppInfoNote error tone uses the high palette', (tester) async {
    await pumpComponent(
      tester,
      const AppInfoNote(text: 'Failed', tone: AppInfoNoteTone.error),
    );

    expect(AppInfoNote.colorsOf(AppInfoNoteTone.error), (
      tint: AppColors.highTint,
      mark: AppColors.highText,
    ));
    final box = tester.widget<Container>(
      find
          .ancestor(of: find.text('Failed'), matching: find.byType(Container))
          .first,
    );
    expect((box.decoration! as BoxDecoration).color, AppColors.highTint);
  });

  group('showAppTextEntrySheet', () {
    Future<Future<String?>> openSheet(
      WidgetTester tester, {
      TextDirection direction = TextDirection.ltr,
    }) async {
      late Future<String?> result;
      await tester.pumpWidget(
        MaterialApp(
          locale: Locale(direction == TextDirection.rtl ? 'ar' : 'en'),
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: Scaffold(
            body: Builder(
              builder: (context) => TextButton(
                onPressed: () {
                  result = showAppTextEntrySheet(
                    context,
                    title: 'Allergies',
                    hint: 'Enter value',
                    validate: (raw, trimmed) =>
                        trimmed.isEmpty ? 'Required' : null,
                  );
                },
                child: const Text('open'),
              ),
            ),
          ),
        ),
      );
      await tester.tap(find.text('open'));
      await tester.pumpAndSettle();
      return result;
    }

    testWidgets('validates, then returns the trimmed value', (tester) async {
      final result = await openSheet(tester);

      expect(find.text('Allergies'), findsOneWidget);
      await tester.tap(find.byKey(AppTextEntrySheet.defaultConfirmKey));
      await tester.pumpAndSettle();
      expect(find.text('Required'), findsOneWidget);

      await tester.enterText(
        find.byKey(AppTextEntrySheet.defaultFieldKey),
        '  Dust  ',
      );
      await tester.pump();
      expect(find.text('Required'), findsNothing);
      await tester.tap(find.byKey(AppTextEntrySheet.defaultConfirmKey));
      await tester.pumpAndSettle();

      expect(find.byType(AppTextEntrySheet), findsNothing);
      expect(await result, 'Dust');
    });

    testWidgets('cancel returns null (ar)', (tester) async {
      final result = await openSheet(tester, direction: TextDirection.rtl);

      expect(find.text('إلغاء'), findsOneWidget);
      await tester.tap(find.byKey(AppTextEntrySheet.cancelKey));
      await tester.pumpAndSettle();
      expect(await result, isNull);
    });
  });
}
