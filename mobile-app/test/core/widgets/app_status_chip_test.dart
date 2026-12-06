import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';

import 'widget_test_harness.dart';

void main() {
  group('AppStatusChip.toneForFlag', () {
    test('maps backend flags to tones', () {
      expect(AppStatusChip.toneForFlag('NORMAL'), AppStatusTone.normal);
      expect(AppStatusChip.toneForFlag('HIGH'), AppStatusTone.high);
      expect(AppStatusChip.toneForFlag('CRITICAL_HIGH'), AppStatusTone.high);
      expect(AppStatusChip.toneForFlag('LOW'), AppStatusTone.low);
      expect(AppStatusChip.toneForFlag('CRITICAL_LOW'), AppStatusTone.low);
    });

    test('is case- and whitespace-insensitive', () {
      expect(AppStatusChip.toneForFlag(' high '), AppStatusTone.high);
      expect(AppStatusChip.toneForFlag('normal'), AppStatusTone.normal);
    });

    test('unknown or missing flags are neutral', () {
      expect(AppStatusChip.toneForFlag(null), AppStatusTone.neutral);
      expect(AppStatusChip.toneForFlag(''), AppStatusTone.neutral);
      expect(AppStatusChip.toneForFlag('BORDERLINE'), AppStatusTone.neutral);
    });
  });

  testWidgets('fromFlag uses existing flag labels and tone colors (EN)', (
    tester,
  ) async {
    await pumpComponent(
      tester,
      const Wrap(
        children: [
          AppStatusChip.fromFlag('NORMAL', key: ValueKey('n')),
          AppStatusChip.fromFlag('CRITICAL_HIGH', key: ValueKey('h')),
          AppStatusChip.fromFlag('LOW', key: ValueKey('l')),
          AppStatusChip.fromFlag('BORDERLINE', key: ValueKey('u')),
          AppStatusChip.fromFlag(null, key: ValueKey('null')),
        ],
      ),
    );

    expect(find.text('Normal'), findsOneWidget);
    expect(find.text('High'), findsOneWidget);
    expect(find.text('Low'), findsOneWidget);
    // Unknown flags show the raw backend value, like report screens do.
    expect(find.text('BORDERLINE'), findsOneWidget);
    expect(find.text('Unknown'), findsOneWidget);

    Color tintOf(String key) {
      final container = tester.widget<Container>(
        find.descendant(
          of: find.byKey(ValueKey(key)),
          matching: find.byType(Container),
        ),
      );
      return (container.decoration! as BoxDecoration).color!;
    }

    expect(tintOf('n'), AppColors.normalTint);
    expect(tintOf('h'), AppColors.highTint);
    expect(tintOf('l'), AppColors.lowTint);
    expect(tintOf('u'), AppColors.neutralTint);
  });

  for (final direction in bothDirections) {
    testWidgets('chips render in ${direction.name}', (tester) async {
      await pumpComponent(
        tester,
        const Wrap(
          children: [
            AppStatusChip.fromFlag('HIGH'),
            AppStatusChip.fluctuating(),
            AppStatusChip.info(label: 'i', icon: Icons.info_outline),
            AppStatusChip.neutral(label: 'n', dense: true),
          ],
        ),
        direction: direction,
      );

      expect(tester.takeException(), isNull);
      expect(find.byType(AppStatusChip), findsNWidgets(4));
      if (direction == TextDirection.rtl) {
        expect(find.text('مرتفع'), findsOneWidget);
      } else {
        expect(find.text('Fluctuating'), findsOneWidget);
      }
    });
  }
}
