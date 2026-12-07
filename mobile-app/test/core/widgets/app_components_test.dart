import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'dart:ui' show Tristate;

import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/theme/app_shadows.dart';
import 'package:mobile/core/widgets/app_ask_bar.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/core/widgets/app_card.dart';
import 'package:mobile/core/widgets/app_empty_state.dart';
import 'package:mobile/core/widgets/app_error_state.dart';
import 'package:mobile/core/widgets/app_hero_card.dart';
import 'package:mobile/core/widgets/app_icon_tile.dart';
import 'package:mobile/core/widgets/app_list_group.dart';
import 'package:mobile/core/widgets/app_metric_tile.dart';
import 'package:mobile/core/widgets/app_page_header.dart';
import 'package:mobile/core/widgets/app_section_header.dart';
import 'package:mobile/core/widgets/app_segmented_tabs.dart';
import 'package:mobile/core/widgets/app_skeleton.dart';
import 'package:mobile/core/widgets/app_text_field.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/l10n/app_localizations.dart';

import 'widget_test_harness.dart';

void main() {
  for (final direction in bothDirections) {
    testWidgets('all components render in ${direction.name}', (tester) async {
      await pumpComponent(
        tester,
        Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const AppPageHeader(
              title: 'Report results',
              largeTitle: 'Trends',
              subtitle: 'How your results change over time',
            ),
            const AppSectionHeader(title: 'Section', actionLabel: 'All'),
            AppCard(onTap: () {}, child: const Text('card')),
            AppHeroCard(
              overlay: const AppHeroPulseLine(),
              child: AppAskBar(text: 'Why did my score drop?', onAsk: () {}),
            ),
            AppAskBar(
              text: 'Ask about this result',
              onAsk: () {},
              onDark: false,
            ),
            const AppIconTile(icon: Icons.favorite),
            const Row(
              children: [
                Expanded(
                  child: AppMetricTile(label: 'HR', value: '75', unit: 'bpm'),
                ),
                Expanded(
                  child: AppMetricTile(label: 'SpO2', value: '98', unit: '%'),
                ),
              ],
            ),
            AppListGroup(
              children: [
                AppListRow(title: const Text('a'), onTap: () {}),
                const AppListRow(title: Text('b'), trailing: Text('36')),
              ],
            ),
            AppSegmentedTabs(
              labels: const ['One', 'Two', 'Three'],
              selectedIndex: 0,
              onChanged: (_) {},
            ),
            const AppSkeleton.line(),
            const AppSkeleton.circle(size: 40),
            const AppSkeleton.box(width: 80, height: 20),
            AppEmptyState(title: 'Empty', message: 'Nothing yet'),
            AppErrorState(title: 'Error', onRetry: () {}),
            AppButton(label: 'Primary', onPressed: () {}, useGradient: true),
            AppButton(
              label: 'Secondary',
              onPressed: () {},
              variant: AppButtonVariant.secondary,
            ),
            AppButton(
              label: 'Soft',
              onPressed: () {},
              variant: AppButtonVariant.soft,
              icon: Icons.arrow_forward_rounded,
            ),
            AppButton(
              label: '',
              onPressed: () {},
              variant: AppButtonVariant.destructiveIcon,
              icon: Icons.delete_outline,
              semanticLabel: 'Delete report',
            ),
            const AppTextField(label: 'Email', prefixIcon: Icons.mail),
          ],
        ),
        direction: direction,
        surface: const Size(400, 2400),
      );
      await tester.pump(const Duration(milliseconds: 100));

      expect(tester.takeException(), isNull);
      // l10n labels follow the locale.
      final ask = direction == TextDirection.rtl ? 'اسأل' : 'Ask';
      expect(find.text(ask), findsNWidgets(2));
      final retry = direction == TextDirection.rtl ? 'إعادة المحاولة' : 'Retry';
      expect(find.text(retry), findsOneWidget);
    });
  }

  // Base glyph of arrow_back_ios_new_rounded points LEFT; it carries
  // matchTextDirection, so Flutter mirrors it in RTL. Back must point toward
  // the start edge: left in LTR, right in RTL.
  for (final direction in bothDirections) {
    testWidgets('AppPageHeader back points to the start edge '
        '(${direction.name})', (tester) async {
      await pumpComponent(
        tester,
        const AppPageHeader(title: 't'),
        direction: direction,
      );
      final icon = find.descendant(
        of: find.byKey(const ValueKey('app-page-header-back')),
        matching: find.byType(Icon),
      );
      expect(tester.widget<Icon>(icon).icon, AppPageHeader.backIcon);
      expect(AppPageHeader.backIcon.matchTextDirection, isTrue);

      final mirrored = isIconMirrored(tester, icon);
      final pointsRight = mirrored; // base glyph points left
      expect(pointsRight, direction == TextDirection.rtl);

      // Placed at the start edge too: right side in RTL, left side in LTR.
      final back = tester.getCenter(
        find.byKey(const ValueKey('app-page-header-back')),
      );
      final title = tester.getCenter(find.text('t'));
      expect(back.dx > title.dx, direction == TextDirection.rtl);
    });
  }

  testWidgets('AppPageHeader pops when possible, else uses the fallback', (
    tester,
  ) async {
    final router = GoRouter(
      initialLocation: '/start',
      routes: [
        GoRoute(path: '/start', builder: (_, _) => const Text('start')),
        GoRoute(path: '/home', builder: (_, _) => const Text('home')),
        GoRoute(
          path: '/detail',
          builder: (_, _) => const Scaffold(
            body: AppPageHeader(title: 'detail', fallbackRoute: '/home'),
          ),
        ),
      ],
    );
    await tester.pumpWidget(
      MaterialApp.router(
        routerConfig: router,
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
      ),
    );

    router.push('/detail');
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
    await tester.pumpAndSettle();
    expect(find.text('start'), findsOneWidget);

    router.go('/detail');
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
    await tester.pumpAndSettle();
    expect(find.text('home'), findsOneWidget);
  });

  testWidgets('AppSegmentedTabs exposes tabs and reports changes', (
    tester,
  ) async {
    final semantics = tester.ensureSemantics();
    var selected = 0;
    await pumpComponent(
      tester,
      StatefulBuilder(
        builder: (context, setState) => AppSegmentedTabs(
          labels: const ['A', 'B', 'C'],
          selectedIndex: selected,
          onChanged: (i) => setState(() => selected = i),
        ),
      ),
    );

    await tester.tap(find.text('C'));
    await tester.pumpAndSettle();
    expect(selected, 2);

    final node = tester.getSemantics(
      find.byKey(const ValueKey('app-segment-2')),
    );
    expect(node.role, SemanticsRole.tab);
    expect(node.flagsCollection.isSelected, Tristate.isTrue);
    semantics.dispose();
  });

  testWidgets('AppCard onTap and destructive button semantics', (tester) async {
    final semantics = tester.ensureSemantics();
    var taps = 0;
    await pumpComponent(
      tester,
      Column(
        children: [
          AppCard(onTap: () => taps++, child: const Text('tap me')),
          AppButton(
            label: '',
            onPressed: () => taps++,
            variant: AppButtonVariant.destructiveIcon,
            icon: Icons.delete_outline,
            semanticLabel: 'Delete report',
          ),
        ],
      ),
    );

    await tester.tap(find.text('tap me'));
    await tester.tap(find.bySemanticsLabel('Delete report'));
    expect(taps, 2);
    final card = tester.widget<Material>(
      find
          .ancestor(of: find.text('tap me'), matching: find.byType(Material))
          .first,
    );
    expect(
      (card.shape! as RoundedRectangleBorder).side.color,
      AppColors.border,
    );
    semantics.dispose();
  });

  testWidgets('AppButton keeps its loading state', (tester) async {
    var pressed = false;
    await pumpComponent(
      tester,
      AppButton(
        label: 'Loading',
        onPressed: () => pressed = true,
        isLoading: true,
      ),
    );
    await tester.pump();

    expect(find.byType(CircularProgressIndicator), findsOneWidget);
    expect(find.text('Loading'), findsNothing);
    await tester.tap(find.byType(FilledButton));
    expect(pressed, isFalse);
  });

  // arrow_forward_rounded's base glyph points RIGHT and auto-mirrors. Forward
  // must point toward the end edge: right in LTR, left in RTL — never
  // flipped twice.
  for (final direction in bothDirections) {
    testWidgets('AppButton forward arrow points to the end edge '
        '(${direction.name})', (tester) async {
      await pumpComponent(
        tester,
        AppButton(
          label: 'Retry',
          onPressed: () {},
          useGradient: true,
          icon: Icons.arrow_forward_rounded,
          iconPosition: AppButtonIconPosition.trailing,
        ),
        direction: direction,
      );
      final icon = find.byIcon(Icons.arrow_forward_rounded);
      expect(icon, findsOneWidget);
      expect(find.byIcon(Icons.arrow_back_rounded), findsNothing);

      final pointsRight = !isIconMirrored(tester, icon);
      expect(pointsRight, direction == TextDirection.ltr);

      // Trailing = after the label in reading order.
      final iconX = tester.getCenter(icon).dx;
      final labelX = tester.getCenter(find.text('Retry')).dx;
      expect(iconX < labelX, direction == TextDirection.rtl);
    });
  }

  for (final direction in bothDirections) {
    testWidgets('value + unit reads "36 mg/dL" (${direction.name})', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        const Column(
          children: [
            BidiValueUnit(key: ValueKey('vu'), value: '36', unit: 'mg/dL'),
            AppMetricTile(
              key: ValueKey('tile'),
              label: 'HR',
              value: '75',
              unit: 'bpm',
            ),
          ],
        ),
        direction: direction,
      );

      // Rendered string is one LTR isolate: LRI 36 ␠ mg/dL PDI.
      expect(
        bidiValueUnit('36', 'mg/dL'),
        '${kLeftToRightIsolate}36 mg/dL$kPopDirectionalIsolate',
      );
      expect(
        bidiValueUnit('98', '%'),
        '${kLeftToRightIsolate}98%$kPopDirectionalIsolate',
      );

      // Laid out on screen: the number sits left of the unit in both
      // directions (offsets skip the leading LRI mark).
      void expectValueBeforeUnit(Finder rich, int valueLen) {
        final value = textRangeX(tester, rich, 1, 1 + valueLen);
        final unit = textRangeX(tester, rich, 2 + valueLen, 2 + valueLen + 3);
        expect(value.$2, lessThanOrEqualTo(unit.$1));
      }

      expectValueBeforeUnit(
        find.descendant(
          of: find.byKey(const ValueKey('vu')),
          matching: find.byType(RichText),
        ),
        2,
      );
      expectValueBeforeUnit(
        find
            .descendant(
              of: find.byKey(const ValueKey('tile')),
              matching: find.byType(RichText),
            )
            .last,
        2,
      );
    });
  }

  testWidgets('AppErrorState and AppEmptyState fill the same width', (
    tester,
  ) async {
    await pumpComponent(
      tester,
      Column(
        // Loose cross-axis constraints: the old states shrank to their text.
        children: [
          AppCard(
            key: const ValueKey('empty'),
            child: const AppEmptyState(
              title: 'A much longer empty-state title for the check',
              message: 'Long explanatory message that wraps.',
            ),
          ),
          AppCard(
            key: const ValueKey('error'),
            child: AppErrorState(title: 'Err', onRetry: () {}),
          ),
        ],
      ),
    );
    final empty = tester.getSize(find.byKey(const ValueKey('empty')));
    final error = tester.getSize(find.byKey(const ValueKey('error')));
    expect(error.width, empty.width);
    // Full width of the 400dp surface minus the harness padding.
    expect(error.width, 400 - 32);
  });

  testWidgets('AppAskBar is one labelled button', (tester) async {
    final semantics = tester.ensureSemantics();
    var asked = 0;
    await pumpComponent(tester, AppAskBar(text: 'Why?', onAsk: () => asked++));
    await tester.tap(find.bySemanticsLabel('Why?, Ask'));
    expect(asked, 1);
    semantics.dispose();
  });

  testWidgets('AppEmptyState dense variant is more compact', (tester) async {
    await pumpComponent(
      tester,
      Column(
        children: [
          AppEmptyState(
            key: const ValueKey('regular'),
            title: 'Empty',
            message: 'Nothing yet',
            actionLabel: 'Act',
            onAction: () {},
          ),
          AppEmptyState(
            key: const ValueKey('dense'),
            dense: true,
            title: 'Empty',
            message: 'Nothing yet',
            actionLabel: 'Act',
            onAction: () {},
          ),
        ],
      ),
    );
    final regular = tester.getSize(find.byKey(const ValueKey('regular')));
    final dense = tester.getSize(find.byKey(const ValueKey('dense')));
    expect(dense.width, regular.width);
    expect(dense.height, lessThan(regular.height));
    final tiles = tester.widgetList<AppIconTile>(find.byType(AppIconTile));
    expect(tiles.map((t) => t.size), [56, 44]);
  });

  testWidgets('AppSkeleton.box accepts a custom colour', (tester) async {
    await pumpComponent(
      tester,
      const Column(
        children: [
          AppSkeleton.box(
            key: ValueKey('navy'),
            width: 80,
            height: 20,
            color: AppColors.navy,
          ),
          AppSkeleton.box(key: ValueKey('plain'), width: 80, height: 20),
        ],
      ),
    );
    Color? fill(String key) {
      final box = tester.widget<Container>(
        find.descendant(
          of: find.byKey(ValueKey(key)),
          matching: find.byType(Container),
        ),
      );
      return (box.decoration! as BoxDecoration).color;
    }

    expect(fill('navy'), AppColors.navy);
    expect(fill('plain'), AppColors.segmentedTrack);
  });

  testWidgets('AppHeaderButton badge can carry a key', (tester) async {
    await pumpComponent(
      tester,
      Row(
        children: [
          AppHeaderButton(
            icon: Icons.notifications_none_rounded,
            semanticLabel: 'Alerts',
            onPressed: () {},
            badge: true,
            badgeKey: const ValueKey('badge'),
          ),
          AppHeaderButton(
            icon: Icons.notifications_none_rounded,
            semanticLabel: 'Alerts 2',
            onPressed: () {},
            badgeKey: const ValueKey('hidden-badge'),
          ),
        ],
      ),
    );
    expect(find.byKey(const ValueKey('badge')), findsOneWidget);
    expect(find.byKey(const ValueKey('hidden-badge')), findsNothing);
  });

  testWidgets('AppButton dense is compact and keeps its variant', (
    tester,
  ) async {
    await pumpComponent(
      tester,
      Column(
        children: [
          AppButton(
            key: const ValueKey('dense'),
            label: 'Ask',
            onPressed: () {},
            variant: AppButtonVariant.soft,
            dense: true,
            expand: false,
            icon: Icons.auto_awesome,
          ),
          AppButton(
            key: const ValueKey('regular'),
            label: 'Ask',
            onPressed: () {},
            variant: AppButtonVariant.soft,
          ),
        ],
      ),
    );
    expect(
      tester.getSize(find.byKey(const ValueKey('dense'))).height,
      AppButton.denseHeight,
    );
    expect(
      tester.getSize(find.byKey(const ValueKey('regular'))).height,
      AppButton.defaultHeight,
    );
    final denseIcon = tester.widget<Icon>(
      find.descendant(
        of: find.byKey(const ValueKey('dense')),
        matching: find.byIcon(Icons.auto_awesome),
      ),
    );
    expect(denseIcon.size, 16);
  });

  testWidgets('AppButton onDark is a white pill with brand-dark text', (
    tester,
  ) async {
    var pressed = 0;
    await pumpComponent(
      tester,
      AppButton(
        label: 'Ask about this report',
        onPressed: () => pressed++,
        variant: AppButtonVariant.onDark,
        dense: true,
        expand: false,
      ),
    );
    final button = tester.widget<FilledButton>(find.byType(FilledButton));
    final style = button.style!;
    expect(style.backgroundColor!.resolve({}), AppColors.surface);
    expect(style.foregroundColor!.resolve({}), AppColors.brandDark);
    await tester.tap(find.text('Ask about this report'));
    expect(pressed, 1);
  });

  testWidgets('AppPageHeader titleKey marks the small title', (tester) async {
    await pumpComponent(
      tester,
      const AppPageHeader(
        title: 'Hemoglobin',
        titleKey: ValueKey('title'),
        showBack: false,
      ),
    );
    expect(
      tester.widget<Text>(find.byKey(const ValueKey('title'))).data,
      'Hemoglobin',
    );
    // Ambient direction unless titleTextDirection is given.
    expect(
      tester.widget<Text>(find.byKey(const ValueKey('title'))).textDirection,
      isNull,
    );
  });

  testWidgets('AppPageHeader titleTextDirection: LTR title in RTL is cut at '
      'its end', (tester) async {
    await pumpComponent(
      tester,
      const AppPageHeader(
        title: 'Mean Corpuscular Hemoglobin Concentration Calculated',
        titleKey: ValueKey('title'),
        titleTextDirection: TextDirection.ltr,
      ),
      direction: TextDirection.rtl,
      surface: const Size(320, 600),
    );
    final finder = find.byKey(const ValueKey('title'));
    final title = tester.widget<Text>(finder);
    expect(title.textDirection, TextDirection.ltr);
    expect(title.maxLines, 1);
    final paragraph = tester.renderObject<RenderParagraph>(finder);
    expect(paragraph.didExceedMaxLines, isTrue);
    expect(tester.takeException(), isNull);
  });

  testWidgets('AppEmptyState / AppErrorState action key and loading', (
    tester,
  ) async {
    var retried = 0;
    await pumpComponent(
      tester,
      Column(
        children: [
          AppErrorState(
            title: 'Failed',
            onRetry: () => retried++,
            retryKey: const ValueKey('retry'),
          ),
          AppEmptyState(
            title: 'Busy',
            actionLabel: 'Go',
            onAction: () {},
            actionKey: const ValueKey('busy-action'),
            actionLoading: true,
          ),
        ],
      ),
    );
    await tester.tap(find.byKey(const ValueKey('retry')));
    expect(retried, 1);
    expect(
      tester
          .widget<AppButton>(find.byKey(const ValueKey('busy-action')))
          .isLoading,
      isTrue,
    );
    expect(find.text('Go'), findsNothing);
  });

  testWidgets('AppSkeleton.line accepts a colour for navy cards', (
    tester,
  ) async {
    await pumpComponent(
      tester,
      const Column(
        children: [
          AppSkeleton.line(
            key: ValueKey('dark'),
            color: AppColors.onDarkSkeleton,
          ),
          AppSkeleton.line(key: ValueKey('light')),
        ],
      ),
    );
    Color? fill(String key) {
      final box = tester.widget<Container>(
        find.descendant(
          of: find.byKey(ValueKey(key)),
          matching: find.byType(Container),
        ),
      );
      return (box.decoration! as BoxDecoration).color;
    }

    expect(fill('dark'), AppColors.onDarkSkeleton);
    expect(fill('light'), AppColors.segmentedTrack);
  });

  testWidgets('AppHeaderButton dimension makes a compact button', (
    tester,
  ) async {
    await pumpComponent(
      tester,
      Row(
        children: [
          AppHeaderButton(
            key: const ValueKey('default'),
            icon: Icons.history_rounded,
            semanticLabel: 'History',
            onPressed: () {},
          ),
          AppHeaderButton(
            key: const ValueKey('compact'),
            icon: Icons.add_rounded,
            semanticLabel: 'New chat',
            dimension: AppHeaderButton.compactSize,
            onPressed: () {},
          ),
        ],
      ),
    );
    expect(
      tester.getSize(find.byKey(const ValueKey('default'))),
      const Size.square(44),
    );
    expect(
      tester.getSize(find.byKey(const ValueKey('compact'))),
      const Size.square(42),
    );
    expect(find.bySemanticsLabel('New chat'), findsOneWidget);
  });

  testWidgets('AppIconTile shadow is optional', (tester) async {
    await pumpComponent(
      tester,
      const Row(
        children: [
          AppIconTile(key: ValueKey('flat'), icon: Icons.description_outlined),
          AppIconTile(
            key: ValueKey('lifted'),
            icon: Icons.description_outlined,
            tint: AppColors.surface,
            shadow: AppShadows.tile,
          ),
        ],
      ),
    );
    BoxDecoration decoration(String key) =>
        tester
                .widget<Container>(
                  find.descendant(
                    of: find.byKey(ValueKey(key)),
                    matching: find.byType(Container),
                  ),
                )
                .decoration!
            as BoxDecoration;
    expect(decoration('flat').boxShadow, isNull);
    expect(decoration('lifted').boxShadow, AppShadows.tile);
    expect(decoration('lifted').color, AppColors.surface);
  });

  testWidgets('AppButton destructive is a red fill with white text', (
    tester,
  ) async {
    var pressed = 0;
    await pumpComponent(
      tester,
      AppButton(
        label: 'Delete',
        onPressed: () => pressed++,
        variant: AppButtonVariant.destructive,
      ),
    );
    final style = tester.widget<FilledButton>(find.byType(FilledButton)).style!;
    expect(style.backgroundColor!.resolve({}), AppColors.high);
    expect(style.foregroundColor!.resolve({}), Colors.white);
    await tester.tap(find.text('Delete'));
    expect(pressed, 1);

    await pumpComponent(
      tester,
      AppButton(
        label: 'Delete',
        onPressed: () {},
        isLoading: true,
        variant: AppButtonVariant.destructive,
      ),
    );
    final spinner = tester.widget<CircularProgressIndicator>(
      find.byType(CircularProgressIndicator),
    );
    expect(spinner.color, Colors.white);
  });

  testWidgets('AppButton destructiveSoft is a red-tint fill with red text', (
    tester,
  ) async {
    var pressed = 0;
    await pumpComponent(
      tester,
      AppButton(
        label: 'Delete analysis',
        icon: Icons.delete_outline_rounded,
        onPressed: () => pressed++,
        variant: AppButtonVariant.destructiveSoft,
      ),
    );
    final style = tester.widget<FilledButton>(find.byType(FilledButton)).style!;
    expect(style.backgroundColor!.resolve({}), AppColors.highTint);
    expect(style.foregroundColor!.resolve({}), AppColors.highText);
    await tester.tap(find.text('Delete analysis'));
    expect(pressed, 1);

    await pumpComponent(
      tester,
      AppButton(
        label: 'Delete analysis',
        onPressed: () {},
        isLoading: true,
        variant: AppButtonVariant.destructiveSoft,
      ),
    );
    final spinner = tester.widget<CircularProgressIndicator>(
      find.byType(CircularProgressIndicator),
    );
    expect(spinner.color, AppColors.highText);
  });
}
