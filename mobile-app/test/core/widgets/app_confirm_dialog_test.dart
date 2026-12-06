import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/core/widgets/app_confirm_dialog.dart';
import 'package:mobile/core/widgets/app_icon_tile.dart';
import 'package:mobile/l10n/app_localizations.dart';

import 'widget_test_harness.dart';

void main() {
  Future<bool?> open(
    WidgetTester tester, {
    bool destructive = false,
    TextDirection direction = TextDirection.ltr,
  }) async {
    bool? result;
    await pumpComponent(
      tester,
      Builder(
        builder: (context) => TextButton(
          onPressed: () async {
            result = await showAppConfirmDialog(
              context,
              dialogKey: const ValueKey('dialog'),
              confirmKey: const ValueKey('confirm'),
              cancelKey: const ValueKey('cancel'),
              title: 'Delete this?',
              message: 'It cannot be undone.',
              confirmLabel: 'Delete',
              icon: Icons.delete_outline_rounded,
              destructive: destructive,
            );
          },
          child: const Text('open'),
        ),
      ),
      direction: direction,
    );
    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();
    return result;
  }

  testWidgets('confirm pops true; cancel and outside taps pop false', (
    tester,
  ) async {
    bool? result;
    await pumpComponent(
      tester,
      Builder(
        builder: (context) => TextButton(
          onPressed: () async {
            result = await showAppConfirmDialog(
              context,
              confirmKey: const ValueKey('confirm'),
              cancelKey: const ValueKey('cancel'),
              title: 'Hide?',
              confirmLabel: 'Hide',
            );
          },
          child: const Text('open'),
        ),
      ),
    );

    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();
    expect(find.text('Hide?'), findsOneWidget);
    expect(find.text('Cancel'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('confirm')));
    await tester.pumpAndSettle();
    expect(result, isTrue);

    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('cancel')));
    await tester.pumpAndSettle();
    expect(result, isFalse);

    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();
    await tester.tapAt(const Offset(5, 5));
    await tester.pumpAndSettle();
    expect(result, isFalse);
  });

  testWidgets('destructive: red icon tile and red confirm action', (
    tester,
  ) async {
    await open(tester, destructive: true);
    expect(find.byKey(const ValueKey('dialog')), findsOneWidget);
    final tile = tester.widget<AppIconTile>(find.byType(AppIconTile));
    expect(tile.color, AppColors.highText);
    expect(tile.tint, AppColors.highTint);
    expect(
      tester.widget<AppButton>(find.byKey(const ValueKey('confirm'))).variant,
      AppButtonVariant.destructive,
    );
    expect(
      tester.widget<AppButton>(find.byKey(const ValueKey('cancel'))).variant,
      AppButtonVariant.secondary,
    );
  });

  testWidgets('non-destructive: brand icon tile and primary action', (
    tester,
  ) async {
    await open(tester);
    final tile = tester.widget<AppIconTile>(find.byType(AppIconTile));
    expect(tile.color, AppColors.brand);
    expect(
      tester.widget<AppButton>(find.byKey(const ValueKey('confirm'))).variant,
      AppButtonVariant.primary,
    );
  });

  testWidgets('RTL: cancel sits at the start (right) edge', (tester) async {
    await open(tester, direction: TextDirection.rtl);
    final context = tester.element(find.byKey(const ValueKey('dialog')));
    expect(AppLocalizations.of(context).cancel, 'إلغاء');
    expect(
      tester.getCenter(find.byKey(const ValueKey('cancel'))).dx,
      greaterThan(tester.getCenter(find.byKey(const ValueKey('confirm'))).dx),
    );
    expect(tester.takeException(), isNull);
  });
}
