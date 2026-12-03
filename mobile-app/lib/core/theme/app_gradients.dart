import 'dart:math' as math;

import 'package:flutter/material.dart';

import 'app_colors.dart';
import 'app_radius.dart';
import 'app_shadows.dart';

/// Brand gradients. CSS `linear-gradient(160deg, …)` is approximated with
/// alignments along the 160° axis (down and slightly towards the right).
abstract final class AppGradients {
  static const _begin160 = Alignment(-0.342, -0.94);
  static const _end160 = Alignment(0.342, 0.94);

  /// Primary call-to-action fill: `#4A90E8 → #1E6FE0 (45%) → #0B4FA3`.
  static const brandButton = LinearGradient(
    begin: _begin160,
    end: _end160,
    colors: [AppColors.brandLight, AppColors.brand, AppColors.brandDark],
    stops: [0, 0.45, 1],
  );

  /// The raised Ask button: `#5A9CEC → #1E6FE0 (50%) → #0B4FA3`.
  static const askButton = LinearGradient(
    begin: _begin160,
    end: _end160,
    colors: [Color(0xFF5A9CEC), AppColors.brand, AppColors.brandDark],
    stops: [0, 0.5, 1],
  );

  /// The navy hero "moment": navy base + a light-blue glow at the top-left
  /// and a blue glow at the bottom-right.
  ///
  /// Returned as a [Decoration] (not a [BoxDecoration]) because it stacks two
  /// radial gradients whose radius depends on the painted size, exactly like
  /// the mockup's `radial-gradient(circle at 0% 0%, … 58%)` layers. Like the
  /// CSS, the glows are physical (not mirrored in RTL).
  static Decoration heroCard({
    BorderRadiusGeometry borderRadius = const BorderRadius.all(
      Radius.circular(AppRadius.hero),
    ),
    List<BoxShadow> boxShadow = AppShadows.hero,
  }) {
    return HeroCardDecoration(borderRadius: borderRadius, boxShadow: boxShadow);
  }
}

/// Paints the navy hero background with two stacked radial glows.
class HeroCardDecoration extends Decoration {
  const HeroCardDecoration({
    this.borderRadius = const BorderRadius.all(Radius.circular(AppRadius.hero)),
    this.boxShadow = AppShadows.hero,
  });

  final BorderRadiusGeometry borderRadius;
  final List<BoxShadow> boxShadow;

  static const baseColor = AppColors.navy;
  static const topGlow = Color(0xB34A90E8); // rgba(74,144,232,0.70)
  static const bottomGlow = Color(0x731E7AE0); // rgba(30,122,224,0.45)
  static const topGlowStop = 0.58;
  static const bottomGlowStop = 0.55;

  /// Builds the radial glow for a box of [size], matching CSS
  /// `circle farthest-corner` sizing (radius = the box diagonal).
  static RadialGradient glow({
    required Size size,
    required Alignment center,
    required Color color,
    required double stop,
  }) {
    final shortest = math.max(1.0, size.shortestSide);
    final diagonal = math.sqrt(
      size.width * size.width + size.height * size.height,
    );
    return RadialGradient(
      center: center,
      radius: diagonal / shortest,
      colors: [color, color.withValues(alpha: 0)],
      stops: [0, stop],
    );
  }

  @override
  bool hitTest(Size size, Offset position, {TextDirection? textDirection}) {
    return borderRadius
        .resolve(textDirection)
        .toRRect(Offset.zero & size)
        .contains(position);
  }

  @override
  BoxPainter createBoxPainter([VoidCallback? onChanged]) {
    return _HeroCardPainter(this);
  }

  @override
  bool operator ==(Object other) {
    return other is HeroCardDecoration &&
        other.borderRadius == borderRadius &&
        other.boxShadow == boxShadow;
  }

  @override
  int get hashCode => Object.hash(borderRadius, boxShadow);
}

class _HeroCardPainter extends BoxPainter {
  _HeroCardPainter(this.decoration);

  final HeroCardDecoration decoration;

  @override
  void paint(Canvas canvas, Offset offset, ImageConfiguration configuration) {
    final size = configuration.size;
    if (size == null || size.isEmpty) return;

    final rect = offset & size;
    final rrect = decoration.borderRadius
        .resolve(configuration.textDirection)
        .toRRect(rect);

    for (final shadow in decoration.boxShadow) {
      canvas.drawRRect(
        rrect.shift(shadow.offset).inflate(shadow.spreadRadius),
        shadow.toPaint(),
      );
    }

    canvas.save();
    canvas.clipRRect(rrect);
    canvas.drawRect(rect, Paint()..color = HeroCardDecoration.baseColor);
    canvas.drawRect(
      rect,
      Paint()
        ..shader = HeroCardDecoration.glow(
          size: size,
          center: Alignment.topLeft,
          color: HeroCardDecoration.topGlow,
          stop: HeroCardDecoration.topGlowStop,
        ).createShader(rect),
    );
    canvas.drawRect(
      rect,
      Paint()
        ..shader = HeroCardDecoration.glow(
          size: size,
          center: Alignment.bottomRight,
          color: HeroCardDecoration.bottomGlow,
          stop: HeroCardDecoration.bottomGlowStop,
        ).createShader(rect),
    );
    canvas.restore();
  }
}
