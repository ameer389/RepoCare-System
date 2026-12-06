import 'package:flutter/material.dart';

import '../theme/app_gradients.dart';
import '../theme/app_radius.dart';
import '../theme/app_shadows.dart';
import '../theme/app_text_styles.dart';
import '../theme/app_colors.dart';

/// The navy brand "moment" — one per screen, used for the health score and
/// for everything AI. Text and icons default to white.
class AppHeroCard extends StatelessWidget {
  const AppHeroCard({
    required this.child,
    this.padding = const EdgeInsetsDirectional.fromSTEB(20, 22, 20, 18),
    this.radius = AppRadius.hero,
    this.overlay,
    this.onTap,
    super.key,
  });

  final Widget child;
  final EdgeInsetsGeometry padding;

  /// [AppRadius.hero] by default; secondary hero cards use [AppRadius.xl].
  final double radius;

  /// Optional decorative layer painted behind the content (e.g.
  /// [AppHeroPulseLine]). It never receives taps.
  final Widget? overlay;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final borderRadius = BorderRadius.circular(radius);
    Widget content = Padding(
      padding: padding,
      child: DefaultTextStyle.merge(
        style: AppTextStyles.body.copyWith(color: AppColors.onDark),
        child: IconTheme.merge(
          data: const IconThemeData(color: AppColors.onDark),
          child: child,
        ),
      ),
    );

    if (onTap != null) {
      content = Material(
        type: MaterialType.transparency,
        child: InkWell(
          onTap: onTap,
          borderRadius: borderRadius,
          child: content,
        ),
      );
    }

    return DecoratedBox(
      decoration: AppGradients.heroCard(
        borderRadius: borderRadius,
        boxShadow: AppShadows.hero,
      ),
      child: ClipRRect(
        borderRadius: borderRadius,
        child: Stack(
          children: [
            if (overlay != null)
              Positioned.fill(child: IgnorePointer(child: overlay!)),
            content,
          ],
        ),
      ),
    );
  }
}

/// Faint heartbeat line used as the decorative overlay of the score card.
class AppHeroPulseLine extends StatelessWidget {
  const AppHeroPulseLine({this.top = 18, super.key});

  final double top;

  @override
  Widget build(BuildContext context) {
    return Align(
      alignment: Alignment.topCenter,
      child: Padding(
        padding: EdgeInsets.only(top: top),
        child: const Opacity(
          opacity: 0.16,
          child: SizedBox(
            height: 60,
            width: double.infinity,
            child: CustomPaint(painter: _PulseLinePainter()),
          ),
        ),
      ),
    );
  }
}

class _PulseLinePainter extends CustomPainter {
  const _PulseLinePainter();

  @override
  void paint(Canvas canvas, Size size) {
    // Mockup path (390×60): M0 30h120l10-18 14 40 12-30 8 8h226.
    final sx = size.width / 390;
    final sy = size.height / 60;
    final path = Path()
      ..moveTo(0, 30 * sy)
      ..lineTo(120 * sx, 30 * sy)
      ..lineTo(130 * sx, 12 * sy)
      ..lineTo(144 * sx, 52 * sy)
      ..lineTo(156 * sx, 22 * sy)
      ..lineTo(164 * sx, 30 * sy)
      ..lineTo(size.width, 30 * sy);
    canvas.drawPath(
      path,
      Paint()
        ..color = const Color(0xFFA9CCFF)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round,
    );
  }

  @override
  bool shouldRepaint(_PulseLinePainter oldDelegate) => false;
}
