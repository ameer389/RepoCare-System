import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../../l10n/app_localizations.dart';
import '../theme/app_colors.dart';
import '../theme/app_text_styles.dart';

/// One score component ring.
@immutable
class AppScoreRing {
  const AppScoreRing({required this.fraction, required this.color});

  /// 0…1, or null when the component is unavailable (track only).
  final double? fraction;
  final Color color;

  @override
  bool operator ==(Object other) =>
      other is AppScoreRing &&
      other.fraction == fraction &&
      other.color == color;

  @override
  int get hashCode => Object.hash(fraction, color);
}

/// Up to three concentric score rings (r 60/48/36 in a 140 box, stroke 9,
/// round caps, faint ~16% track) with the score in the centre.
///
/// A null [score] shows "—"; a ring with a null fraction shows only its track.
class AppScoreRings extends StatefulWidget {
  const AppScoreRings({
    required this.rings,
    required this.score,
    this.size = 150,
    this.onDark = true,
    this.animate = false,
    super.key,
  });

  /// Up to three rings (outer → inner); extra entries are ignored.
  final List<AppScoreRing> rings;
  final int? score;
  final double size;

  /// White centre text for navy cards; ink text on white.
  final bool onDark;

  /// Sweeps the rings in over 600ms (easeOutCubic).
  final bool animate;

  static const animationDuration = Duration(milliseconds: 600);

  @override
  State<AppScoreRings> createState() => _AppScoreRingsState();
}

class _AppScoreRingsState extends State<AppScoreRings>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: AppScoreRings.animationDuration,
    value: widget.animate ? 0 : 1,
  );
  late final Animation<double> _progress = CurvedAnimation(
    parent: _controller,
    curve: Curves.easeOutCubic,
  );

  @override
  void initState() {
    super.initState();
    if (widget.animate) _controller.forward();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final score = widget.score;
    final scoreText = score == null ? '—' : '$score';

    return Semantics(
      label: '$scoreText ${l10n.scoreOutOf100}',
      excludeSemantics: true,
      child: SizedBox.square(
        dimension: widget.size,
        child: Stack(
          alignment: Alignment.center,
          children: [
            Positioned.fill(
              child: AnimatedBuilder(
                animation: _progress,
                builder: (context, _) => CustomPaint(
                  key: const ValueKey('app-score-rings-paint'),
                  painter: AppScoreRingsPainter(
                    rings: widget.rings,
                    progress: _progress.value,
                  ),
                ),
              ),
            ),
            Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(
                  scoreText,
                  style: AppTextStyles.metricXL.copyWith(
                    color: widget.onDark ? AppColors.onDark : AppColors.ink,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  l10n.scoreOutOf100,
                  style: AppTextStyles.micro.copyWith(
                    fontSize: 10,
                    color: widget.onDark
                        ? AppColors.onDarkSecondary
                        : AppColors.textSecondary,
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

class AppScoreRingsPainter extends CustomPainter {
  const AppScoreRingsPainter({required this.rings, this.progress = 1});

  final List<AppScoreRing> rings;
  final double progress;

  static const double viewBox = 140;
  static const radii = [60.0, 48.0, 36.0];
  static const double stroke = 9;
  static const double trackAlpha = 0.16;

  @override
  void paint(Canvas canvas, Size size) {
    final scale = size.shortestSide / viewBox;
    final center = size.center(Offset.zero);

    for (var i = 0; i < rings.length && i < radii.length; i++) {
      final ring = rings[i];
      final radius = radii[i] * scale;
      final rect = Rect.fromCircle(center: center, radius: radius);
      final paint = Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = stroke * scale
        ..strokeCap = StrokeCap.round;

      canvas.drawCircle(
        center,
        radius,
        paint..color = ring.color.withValues(alpha: trackAlpha),
      );

      final fraction = ring.fraction;
      if (fraction == null || fraction <= 0) continue;
      final sweep = fraction.clamp(0.0, 1.0) * progress.clamp(0.0, 1.0);
      if (sweep >= 1) {
        canvas.drawCircle(center, radius, paint..color = ring.color);
      } else if (sweep > 0) {
        // Starts at 12 o'clock and runs clockwise, as in the mockup.
        canvas.drawArc(
          rect,
          -math.pi / 2,
          2 * math.pi * sweep,
          false,
          paint..color = ring.color,
        );
      }
    }
  }

  @override
  bool shouldRepaint(AppScoreRingsPainter oldDelegate) {
    return progress != oldDelegate.progress ||
        !_listEquals(rings, oldDelegate.rings);
  }

  static bool _listEquals(List<AppScoreRing> a, List<AppScoreRing> b) {
    if (a.length != b.length) return false;
    for (var i = 0; i < a.length; i++) {
      if (a[i] != b[i]) return false;
    }
    return true;
  }
}
