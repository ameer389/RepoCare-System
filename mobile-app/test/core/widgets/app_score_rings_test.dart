import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_score_rings.dart';

import 'widget_test_harness.dart';

/// Records the arcs and circles a painter draws.
class _RecordingCanvas implements Canvas {
  final arcs = <double>[];
  final arcColors = <Color>[];
  final fullCircles = <Color>[];
  final trackCircles = <Color>[];

  @override
  void drawArc(Rect rect, double start, double sweep, bool useCenter, Paint p) {
    arcs.add(sweep);
    arcColors.add(p.color);
  }

  @override
  void drawCircle(Offset c, double radius, Paint paint) {
    if (paint.color.a < 0.5) {
      trackCircles.add(paint.color);
    } else {
      fullCircles.add(paint.color);
    }
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => null;
}

void main() {
  const rings = [
    AppScoreRing(fraction: 1, color: AppColors.ringBmi),
    AppScoreRing(fraction: null, color: AppColors.ringLipids),
    AppScoreRing(fraction: 0.5, color: AppColors.ringGlucose),
  ];

  test('a null component draws only its track', () {
    final canvas = _RecordingCanvas();
    const AppScoreRingsPainter(
      rings: rings,
    ).paint(canvas, const Size.square(140));

    // Every ring gets a faint track.
    expect(canvas.trackCircles, hasLength(3));
    // fraction 1 → a full circle; null → nothing; 0.5 → one half arc.
    expect(canvas.fullCircles.map((c) => c.toARGB32()), [
      AppColors.ringBmi.toARGB32(),
    ]);
    expect(canvas.arcs, hasLength(1));
    expect(canvas.arcs.single, closeTo(3.14159, 1e-3));
  });

  test('progress scales the sweep (entry animation)', () {
    final canvas = _RecordingCanvas();
    const AppScoreRingsPainter(
      rings: [AppScoreRing(fraction: 1, color: AppColors.ringBmi)],
      progress: 0.25,
    ).paint(canvas, const Size.square(140));
    expect(canvas.arcs.single, closeTo(3.14159 / 2, 1e-3));
  });

  test('a 0.2 component draws a visible opaque arc (light card data)', () {
    // Same data as both design-system previews: 1.0 / 0.2 / 1.0 → 73.
    final canvas = _RecordingCanvas();
    const AppScoreRingsPainter(
      rings: [
        AppScoreRing(fraction: 1, color: AppColors.ringBmi),
        AppScoreRing(fraction: 0.2, color: AppColors.ringLipids),
        AppScoreRing(fraction: 1, color: AppColors.ringGlucose),
      ],
    ).paint(canvas, const Size.square(130));

    expect(canvas.arcs, hasLength(1));
    expect(canvas.arcs.single, closeTo(2 * 3.14159 * 0.2, 1e-3));
    expect(canvas.arcColors.single.toARGB32(), AppColors.ringLipids.toARGB32());
    expect(canvas.arcColors.single.a, 1);
    expect(canvas.fullCircles, hasLength(2));
  });

  for (final direction in bothDirections) {
    testWidgets('shows the score and "of 100" in ${direction.name}', (
      tester,
    ) async {
      await pumpComponent(
        tester,
        const AppScoreRings(score: 73, rings: rings, onDark: false),
        direction: direction,
      );

      expect(find.text('73'), findsOneWidget);
      expect(
        find.text(direction == TextDirection.rtl ? 'من 100' : 'of 100'),
        findsOneWidget,
      );
      expect(tester.takeException(), isNull);
    });
  }

  testWidgets('null score shows an em dash', (tester) async {
    await pumpComponent(
      tester,
      const AppScoreRings(score: null, rings: rings, onDark: false),
    );
    expect(find.text('—'), findsOneWidget);
  });

  testWidgets('animate sweeps in over 600ms', (tester) async {
    await pumpComponent(
      tester,
      const AppScoreRings(score: 50, rings: rings, animate: true),
    );
    AppScoreRingsPainter painter() =>
        tester
                .widget<CustomPaint>(
                  find.byKey(const ValueKey('app-score-rings-paint')),
                )
                .painter!
            as AppScoreRingsPainter;

    expect(painter().progress, 0);
    await tester.pump(const Duration(milliseconds: 300));
    expect(painter().progress, inExclusiveRange(0, 1));
    await tester.pump(const Duration(milliseconds: 400));
    expect(painter().progress, 1);
  });
}
