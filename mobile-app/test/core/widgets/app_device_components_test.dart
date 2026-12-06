import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/theme/app_gradients.dart';
import 'package:mobile/core/widgets/app_card.dart';
import 'package:mobile/core/widgets/app_choice_chip.dart';
import 'package:mobile/core/widgets/app_empty_state.dart';
import 'package:mobile/core/widgets/app_error_state.dart';
import 'package:mobile/core/widgets/app_info_note.dart';
import 'package:mobile/core/widgets/app_metric_tile.dart';
import 'package:mobile/core/widgets/app_segmented_tabs.dart';
import 'package:mobile/core/widgets/app_stacked_bar.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/app_text_field.dart';
import 'package:mobile/core/widgets/bidi_text.dart';

import 'widget_test_harness.dart';

// Components extended for the device screens (redesign phase 8).
void main() {
  group('AppInfoNote', () {
    Color tintOf(WidgetTester tester, Key key) {
      final container = tester.widget<Container>(
        find.descendant(of: find.byKey(key), matching: find.byType(Container)),
      );
      return (container.decoration! as BoxDecoration).color!;
    }

    testWidgets('tones pick their colour family', (tester) async {
      await pumpComponent(
        tester,
        const Column(
          children: [
            AppInfoNote(text: 'i', key: ValueKey('info')),
            AppInfoNote(
              text: 'w',
              tone: AppInfoNoteTone.warning,
              key: ValueKey('warning'),
            ),
            AppInfoNote(
              text: 's',
              tone: AppInfoNoteTone.success,
              key: ValueKey('success'),
            ),
          ],
        ),
      );

      expect(tintOf(tester, const ValueKey('info')), AppColors.infoTint);
      expect(tintOf(tester, const ValueKey('warning')), AppColors.lowTint);
      expect(tintOf(tester, const ValueKey('success')), AppColors.normalTint);
      final warningIcon = tester.widget<Icon>(
        find.descendant(
          of: find.byKey(const ValueKey('warning')),
          matching: find.byType(Icon),
        ),
      );
      expect(warningIcon.color, AppColors.lowText);
    });

    for (final direction in bothDirections) {
      testWidgets('an action sits under the text at the start edge '
          '(${direction.name})', (tester) async {
        await pumpComponent(
          tester,
          AppInfoNote(
            text: 'Access expired',
            tone: AppInfoNoteTone.warning,
            action: TextButton(
              key: const ValueKey('action'),
              onPressed: () {},
              child: const Text('Reconnect'),
            ),
          ),
          direction: direction,
        );

        final text = tester.getRect(find.text('Access expired'));
        final action = tester.getRect(find.byKey(const ValueKey('action')));
        expect(action.top, greaterThanOrEqualTo(text.bottom));
        if (direction == TextDirection.ltr) {
          expect(action.left, closeTo(text.left, 1));
        } else {
          expect(action.right, closeTo(text.right, 1));
        }
      });
    }

    testWidgets('liveRegion announces changes', (tester) async {
      await pumpComponent(
        tester,
        const AppInfoNote(text: 'Sync complete.', liveRegion: true),
      );
      expect(
        find.byWidgetPredicate(
          (w) => w is Semantics && w.properties.liveRegion == true,
        ),
        findsOneWidget,
      );
    });
  });

  group('AppMetricTile', () {
    testWidgets('isolateValue keeps value and unit in one LTR run', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        const AppMetricTile(label: 'النبض', value: '66', unit: 'bpm'),
        direction: TextDirection.rtl,
      );
      expect(find.byType(BidiValueUnit), findsOneWidget);
    });

    testWidgets('isolateValue false reads in the paragraph direction', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        const AppMetricTile(
          label: 'النوم',
          value: '8 س',
          unit: '0 د',
          isolateValue: false,
        ),
        direction: TextDirection.rtl,
      );
      expect(find.byType(BidiValueUnit), findsNothing);
      expect(find.textContaining('8 س'), findsOneWidget);
    });

    testWidgets('labelMaxLines lets a long label wrap', (tester) async {
      const label = 'Resting heart rate measured during the night';
      await pumpComponent(
        tester,
        const SizedBox(
          width: 140,
          child: AppMetricTile(label: label, value: '58', labelMaxLines: 2),
        ),
      );
      expect(tester.widget<Text>(find.text(label)).maxLines, 2);
    });
  });

  group('AppChoiceChip.readOnly', () {
    testWidgets('is a label, not a button', (tester) async {
      await pumpComponent(
        tester,
        const AppChoiceChip.readOnly(
          label: 'Heart rate',
          leading: Icon(Icons.favorite),
          key: ValueKey('pill'),
        ),
      );
      expect(find.text('Heart rate'), findsOneWidget);
      expect(find.byIcon(Icons.favorite), findsOneWidget);
      final semantics = tester.getSemantics(find.byKey(const ValueKey('pill')));
      expect(semantics.flagsCollection.isButton, isFalse);
      final ink = tester.widget<InkWell>(
        find.descendant(
          of: find.byKey(const ValueKey('pill')),
          matching: find.byType(InkWell),
        ),
      );
      expect(ink.onTap, isNull);
      expect(ink.canRequestFocus, isFalse);
    });
  });

  group('AppSegmentedTabs', () {
    testWidgets('segmentKeys name the segments; disabled ignores taps', (
      tester,
    ) async {
      final taps = <int>[];
      Future<void> pump({required bool enabled}) => pumpComponent(
        tester,
        AppSegmentedTabs(
          labels: const ['3h', '24h'],
          selectedIndex: 1,
          onChanged: taps.add,
          segmentKeys: const [ValueKey('p-3h'), ValueKey('p-24h')],
          enabled: enabled,
        ),
      );

      await pump(enabled: false);
      expect(find.byKey(const ValueKey('app-segment-0')), findsNothing);
      await tester.tap(find.byKey(const ValueKey('p-3h')));
      await tester.pump();
      expect(taps, isEmpty);

      await pump(enabled: true);
      await tester.tap(find.byKey(const ValueKey('p-3h')));
      await tester.pump();
      expect(taps, [0]);
    });

    testWidgets('default keys stay app-segment-<index>', (tester) async {
      await pumpComponent(
        tester,
        AppSegmentedTabs(
          labels: const ['A', 'B'],
          selectedIndex: 0,
          onChanged: (_) {},
        ),
      );
      expect(find.byKey(const ValueKey('app-segment-1')), findsOneWidget);
    });

    testWidgets('sublabels add a small second line under their segment '
        'only', (tester) async {
      await pumpComponent(
        tester,
        AppSegmentedTabs(
          labels: const ['Auto', 'العربية', 'English'],
          sublabels: const ['Follows your device', null, ''],
          selectedIndex: 0,
          onChanged: (_) {},
        ),
      );

      final first = find.byKey(const ValueKey('app-segment-0'));
      expect(
        find.descendant(of: first, matching: find.text('Follows your device')),
        findsOneWidget,
      );
      final sublabel = tester.widget<Text>(find.text('Follows your device'));
      expect(sublabel.style?.color, AppColors.textTertiary);
      expect(
        tester.getTopLeft(find.text('Follows your device')).dy,
        greaterThan(tester.getTopLeft(find.text('Auto')).dy),
      );
      for (final index in [1, 2]) {
        expect(
          find.descendant(
            of: find.byKey(ValueKey('app-segment-$index')),
            matching: find.byType(Text),
          ),
          findsOneWidget,
        );
      }
      expect(tester.takeException(), isNull);
    });
  });

  testWidgets('AppTextField passes the new input options to its field', (
    tester,
  ) async {
    final submitted = <String>[];
    await pumpComponent(
      tester,
      AppTextField(
        label: 'اسم المستخدم',
        autofocus: true,
        autocorrect: false,
        enableSuggestions: false,
        autofillHints: const [AutofillHints.username],
        onSubmitted: submitted.add,
        textDirection: TextDirection.ltr,
      ),
      direction: TextDirection.rtl,
    );
    await tester.pump();

    final field = tester.widget<TextField>(find.byType(TextField));
    expect(field.autofocus, isTrue);
    expect(field.autocorrect, isFalse);
    expect(field.enableSuggestions, isFalse);
    expect(field.autofillHints, [AutofillHints.username]);
    expect(field.textDirection, TextDirection.ltr);
    expect(
      tester.widget<EditableText>(find.byType(EditableText)).textDirection,
      TextDirection.ltr,
    );

    await tester.enterText(find.byType(TextField), 'user@example.com');
    await tester.testTextInput.receiveAction(TextInputAction.done);
    expect(submitted, ['user@example.com']);
  });

  testWidgets('AppStatusChip onDark is a glass chip with white text', (
    tester,
  ) async {
    await pumpComponent(
      tester,
      const AppStatusChip(
        label: 'Steady',
        tone: AppStatusTone.normal,
        onDark: true,
        key: ValueKey('chip'),
      ),
    );
    final box = tester.widget<Container>(
      find.descendant(
        of: find.byKey(const ValueKey('chip')),
        matching: find.byType(Container),
      ),
    );
    final decoration = box.decoration! as BoxDecoration;
    expect(decoration.color, AppColors.onDarkGlass);
    expect(decoration.border, isNotNull);
    expect(tester.widget<Text>(find.text('Steady')).style?.color, Colors.white);
  });

  for (final direction in bothDirections) {
    testWidgets('AppCard gradient tints the start edge (${direction.name})', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        AppCard(
          gradient: AppGradients.startEdgeTint(AppColors.normalTint),
          key: const ValueKey('card'),
          child: const SizedBox(height: 40),
        ),
        direction: direction,
      );
      final box = tester.widget<DecoratedBox>(
        find
            .descendant(
              of: find.byKey(const ValueKey('card')),
              matching: find.byType(DecoratedBox),
            )
            .first,
      );
      final gradient =
          (box.decoration as BoxDecoration).gradient! as LinearGradient;
      expect(gradient.colors.first, AppColors.normalTint);
      final begin = gradient.begin.resolve(direction);
      // The tint starts on the reading-start side.
      expect(begin.x, direction == TextDirection.ltr ? -1 : 1);
      final material = tester.widget<Material>(
        find
            .descendant(
              of: find.byKey(const ValueKey('card')),
              matching: find.byType(Material),
            )
            .first,
      );
      expect(material.color, Colors.transparent);
    });
  }

  testWidgets('AppErrorState dense passes through to its empty state', (
    tester,
  ) async {
    await pumpComponent(
      tester,
      AppErrorState(
        title: 'Could not load',
        onRetry: () {},
        expand: false,
        dense: true,
      ),
    );
    expect(
      tester.widget<AppEmptyState>(find.byType(AppEmptyState)).dense,
      isTrue,
    );
  });

  group('AppStackedBar', () {
    double widthOf(WidgetTester tester, String key) =>
        tester.getSize(find.byKey(ValueKey(key))).width;

    testWidgets('parts are proportional and a zero part is not drawn', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        const SizedBox(
          width: 302,
          child: AppStackedBar(
            semanticLabel: 'In range 75%',
            segments: [
              AppStackedBarSegment(
                value: 0,
                color: AppColors.low,
                key: ValueKey('below'),
              ),
              AppStackedBarSegment(
                value: 75,
                color: AppColors.normal,
                key: ValueKey('in'),
              ),
              AppStackedBarSegment(
                value: 25,
                color: AppColors.high,
                key: ValueKey('above'),
              ),
            ],
          ),
        ),
      );

      expect(find.byKey(const ValueKey('below')), findsNothing);
      // 302 − one 2 px gap = 300 px shared 3:1.
      expect(widthOf(tester, 'in'), closeTo(225, 1));
      expect(widthOf(tester, 'above'), closeTo(75, 1));
      expect(find.bySemanticsLabel('In range 75%'), findsOneWidget);
    });

    testWidgets('a remainder under the total shows as track', (tester) async {
      await pumpComponent(
        tester,
        const SizedBox(
          width: 202,
          child: AppStackedBar(
            segments: [
              AppStackedBarSegment(
                value: 50,
                color: AppColors.normal,
                key: ValueKey('half'),
              ),
            ],
          ),
        ),
      );
      expect(widthOf(tester, 'half'), closeTo(100, 1));
      expect(
        find.byWidgetPredicate(
          (w) => w is ColoredBox && w.color == AppColors.segmentedTrack,
        ),
        findsOneWidget,
      );
    });

    testWidgets('in RTL the first part starts at the right', (tester) async {
      await pumpComponent(
        tester,
        const SizedBox(
          width: 302,
          child: AppStackedBar(
            segments: [
              AppStackedBarSegment(
                value: 75,
                color: AppColors.normal,
                key: ValueKey('first'),
              ),
              AppStackedBarSegment(
                value: 25,
                color: AppColors.high,
                key: ValueKey('second'),
              ),
            ],
          ),
        ),
        direction: TextDirection.rtl,
      );
      expect(
        tester.getCenter(find.byKey(const ValueKey('first'))).dx,
        greaterThan(tester.getCenter(find.byKey(const ValueKey('second'))).dx),
      );
    });
  });
}
