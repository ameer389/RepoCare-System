import 'dart:ui' show Tristate;

import 'package:flutter/material.dart';
import 'package:flutter/semantics.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/core/widgets/app_choice_chip.dart';
import 'package:mobile/core/widgets/app_info_note.dart';
import 'package:mobile/core/widgets/app_page_header.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/app_text_field.dart';
import 'package:mobile/core/widgets/bidi_text.dart';

import 'widget_test_harness.dart';

Color? _chipFill(WidgetTester tester, Finder chip) {
  return tester
      .widget<Material>(
        find.descendant(of: chip, matching: find.byType(Material)).first,
      )
      .color;
}

void main() {
  group('AppChoiceChip', () {
    for (final direction in bothDirections) {
      testWidgets('selected look, check and tap (${direction.name})', (
        tester,
      ) async {
        var taps = 0;
        await pumpComponent(
          tester,
          Wrap(
            children: [
              AppChoiceChip(
                key: const ValueKey('on'),
                label: 'Complete Blood Count',
                selected: true,
                showCheck: true,
                leading: const Icon(Icons.bloodtype_outlined),
                onSelected: () => taps++,
              ),
              AppChoiceChip(
                key: const ValueKey('off'),
                label: 'Liver Function',
                selected: false,
                showCheck: true,
                onSelected: () => taps++,
              ),
            ],
          ),
          direction: direction,
        );

        final on = find.byKey(const ValueKey('on'));
        final off = find.byKey(const ValueKey('off'));
        expect(_chipFill(tester, on), AppColors.brandTint);
        expect(_chipFill(tester, off), AppColors.surface);
        expect(
          find.descendant(of: on, matching: find.byKey(AppChoiceChip.checkKey)),
          findsOneWidget,
        );
        expect(
          find.descendant(
            of: off,
            matching: find.byKey(AppChoiceChip.checkKey),
          ),
          findsNothing,
        );

        // The check sits at the end edge, after the label.
        final label = tester.getRect(find.text('Complete Blood Count'));
        final check = tester.getRect(
          find.descendant(of: on, matching: find.byKey(AppChoiceChip.checkKey)),
        );
        if (direction == TextDirection.ltr) {
          expect(check.left, greaterThan(label.right));
        } else {
          expect(check.right, lessThan(label.left));
        }

        await tester.tap(off);
        expect(taps, 1);
      });
    }

    testWidgets('exposes a selected button to assistive tech', (tester) async {
      final handle = tester.ensureSemantics();
      await pumpComponent(
        tester,
        AppChoiceChip(
          label: 'All',
          selected: true,
          dense: true,
          onSelected: () {},
        ),
      );
      final node = tester.getSemantics(find.byType(AppChoiceChip));
      expect(node.label, 'All');
      expect(node.flagsCollection.isButton, isTrue);
      expect(node.flagsCollection.isSelected, Tristate.isTrue);
      expect(node.flagsCollection.isInMutuallyExclusiveGroup, isTrue);
      expect(node.getSemanticsData().hasAction(SemanticsAction.tap), isTrue);
      expect(
        tester.getSize(find.byType(AppChoiceChip)).height,
        AppChoiceChip.denseHeight,
      );
      handle.dispose();
    });
  });

  group('AppTextField', () {
    for (final direction in bothDirections) {
      testWidgets('counter is an LTR run and error shows (${direction.name})', (
        tester,
      ) async {
        final controller = TextEditingController(text: 'abc');
        addTearDown(controller.dispose);
        await pumpComponent(
          tester,
          AppTextField(
            controller: controller,
            hint: 'Name',
            maxLength: 100,
            errorText: 'Too long',
          ),
          direction: direction,
        );

        final counter = tester.widget<Text>(
          find.byKey(AppTextField.counterKey),
        );
        expect(counter.data, bidiLtrIsolate('3/100'));
        expect(find.text('Too long'), findsOneWidget);
        expect(tester.widget<TextField>(find.byType(TextField)).maxLength, 100);
      });
    }

    testWidgets('no counter without maxLength; onChanged fires', (
      tester,
    ) async {
      String? changed;
      await pumpComponent(
        tester,
        AppTextField(hint: 'Name', onChanged: (value) => changed = value),
      );
      expect(find.byKey(AppTextField.counterKey), findsNothing);
      await tester.enterText(find.byType(TextField), 'x');
      expect(changed, 'x');
    });

    testWidgets('showCounter: false keeps the limit but hides the counter', (
      tester,
    ) async {
      final controller = TextEditingController();
      addTearDown(controller.dispose);
      await pumpComponent(
        tester,
        AppTextField(
          controller: controller,
          hint: 'Notes',
          maxLength: 20,
          showCounter: false,
        ),
      );
      expect(find.byKey(AppTextField.counterKey), findsNothing);
      await tester.enterText(find.byType(TextField), 'x' * 30);
      expect(controller.text, 'x' * 20);
    });

    testWidgets('maxLines defaults to one and can grow for notes', (
      tester,
    ) async {
      await pumpComponent(tester, const AppTextField(hint: 'Name'));
      expect(tester.widget<TextField>(find.byType(TextField)).maxLines, 1);
      await pumpComponent(
        tester,
        const AppTextField(hint: 'Notes', maxLines: 3),
      );
      expect(tester.widget<TextField>(find.byType(TextField)).maxLines, 3);
    });
  });

  testWidgets('AppInfoNote shows its icon and text on infoTint', (
    tester,
  ) async {
    await pumpComponent(
      tester,
      const AppInfoNote(text: 'Private', icon: Icons.shield_outlined),
    );
    expect(find.text('Private'), findsOneWidget);
    expect(find.byIcon(Icons.shield_outlined), findsOneWidget);
    final box = tester.widget<Container>(
      find
          .descendant(
            of: find.byType(AppInfoNote),
            matching: find.byType(Container),
          )
          .first,
    );
    expect((box.decoration! as BoxDecoration).color, AppColors.infoTint);
  });

  group('AppStatusChip busy', () {
    testWidgets('shows a spinning ring instead of the icon', (tester) async {
      await pumpComponent(
        tester,
        const AppStatusChip(
          tone: AppStatusTone.info,
          label: 'Processing',
          icon: Icons.info_outline,
          busy: true,
          dense: true,
        ),
      );
      final ring = tester.widget<CircularProgressIndicator>(
        find.byKey(AppStatusChip.busyIndicatorKey),
      );
      expect(ring.value, isNull);
      expect(find.byIcon(Icons.info_outline), findsNothing);
      expect(find.text('Processing'), findsOneWidget);
    });

    testWidgets('the ring is static when animations are disabled', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        const MediaQuery(
          data: MediaQueryData(disableAnimations: true),
          child: AppStatusChip(
            tone: AppStatusTone.info,
            label: 'Processing',
            busy: true,
          ),
        ),
      );
      final ring = tester.widget<CircularProgressIndicator>(
        find.byKey(AppStatusChip.busyIndicatorKey),
      );
      expect(ring.value, isNotNull);
      await tester.pumpAndSettle();
    });

    testWidgets('not busy by default', (tester) async {
      await pumpComponent(
        tester,
        const AppStatusChip(tone: AppStatusTone.high, label: 'Failed'),
      );
      expect(find.byKey(AppStatusChip.busyIndicatorKey), findsNothing);
    });
  });

  testWidgets('AppPageHeader without back, title or action has no bar', (
    tester,
  ) async {
    await pumpComponent(
      tester,
      const Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          AppPageHeader(
            key: ValueKey('tab'),
            showBack: false,
            largeTitle: 'Reports',
            subtitle: 'All your lab reports in one place',
          ),
        ],
      ),
    );

    expect(find.byKey(const ValueKey('app-page-header-back')), findsNothing);
    final header = tester.getRect(find.byKey(const ValueKey('tab')));
    final title = tester.getRect(find.text('Reports'));
    // The large title starts at the top of the header (no empty bar + gap).
    expect(title.top, header.top);
    expect(find.text('All your lab reports in one place'), findsOneWidget);
  });

  testWidgets('icon-only buttons keep their own semantics label', (
    tester,
  ) async {
    final semantics = tester.ensureSemantics();
    await pumpComponent(
      tester,
      Row(
        children: [
          const Text('report.pdf'),
          AppButton(
            key: const ValueKey('remove'),
            label: 'Remove file',
            semanticLabel: 'Remove file',
            icon: Icons.delete_outline_rounded,
            variant: AppButtonVariant.destructiveIcon,
            onPressed: () {},
          ),
          AppHeaderButton(
            key: const ValueKey('share'),
            icon: Icons.share_outlined,
            semanticLabel: 'Share',
            onPressed: () {},
          ),
        ],
      ),
    );

    expect(
      tester.getSemantics(find.byKey(const ValueKey('remove'))).label,
      'Remove file',
    );
    expect(
      tester.getSemantics(find.byKey(const ValueKey('share'))).label,
      'Share',
    );
    expect(find.bySemanticsLabel('report.pdf'), findsOneWidget);
    semantics.dispose();
  });
}
