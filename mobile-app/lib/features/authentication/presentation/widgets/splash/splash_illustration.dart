import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_radius.dart';
import '../../../../../core/theme/app_shadows.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_icon_tile.dart';
import '../../../../../l10n/app_localizations.dart';

/// Decorative health illustration: a lab report, an AI tile, a heart rate
/// card and a "sensor live" pill over a dotted backdrop. Hidden from screen
/// readers and drawn at a fixed text size so it never overflows.
class SplashIllustration extends StatelessWidget {
  const SplashIllustration({super.key});

  static const double height = 235;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: MediaQuery.withNoTextScaling(
        child: SizedBox(
          key: const ValueKey('splash-illustration'),
          height: height,
          child: Stack(
            clipBehavior: Clip.none,
            children: [
              const Positioned.fill(
                child: CustomPaint(painter: _DottedBackdropPainter()),
              ),
              PositionedDirectional(
                top: 12,
                start: 34,
                child: Transform.rotate(
                  angle: -0.12,
                  child: const _LabReportCard(),
                ),
              ),
              const PositionedDirectional(
                top: 36,
                end: 48,
                child: AppIconTile(
                  icon: Icons.auto_awesome_rounded,
                  size: 48,
                  color: AppColors.surface,
                  tint: AppColors.brand,
                  shadow: AppShadows.logo,
                ),
              ),
              const PositionedDirectional(
                top: 112,
                end: 30,
                child: _HeartRateCard(),
              ),
              const PositionedDirectional(
                bottom: 16,
                start: 52,
                child: _SensorLivePill(),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

// Small report preview with four marker bars and a trend line.
class _LabReportCard extends StatelessWidget {
  const _LabReportCard();

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 150,
      height: 200,
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.md),
        boxShadow: AppShadows.elevated,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 10,
            height: 10,
            decoration: BoxDecoration(
              color: AppColors.brand,
              borderRadius: BorderRadius.circular(AppRadius.xs),
            ),
          ),
          const SizedBox(height: 10),
          const _MetricRow(
            label: 'HbA1c',
            color: AppColors.normal,
            value: '5.4',
          ),
          const SizedBox(height: 6),
          const _MetricRow(label: 'LDL', color: AppColors.low, value: '108'),
          const SizedBox(height: 6),
          const _MetricRow(label: 'TSH', color: AppColors.normal, value: '2.1'),
          const SizedBox(height: 6),
          const _MetricRow(label: 'Vit D', color: AppColors.normal, value: ''),
          const Spacer(),
          const SizedBox(
            height: 22,
            width: double.infinity,
            child: CustomPaint(painter: _MiniLinePainter()),
          ),
        ],
      ),
    );
  }
}

class _MetricRow extends StatelessWidget {
  const _MetricRow({
    required this.label,
    required this.color,
    required this.value,
  });

  final String label;
  final Color color;
  final String value;

  @override
  Widget build(BuildContext context) {
    // Marker names and values are Latin, so the row keeps LTR order.
    return Directionality(
      textDirection: TextDirection.ltr,
      child: Row(
        children: [
          SizedBox(
            width: 38,
            child: Text(
              label,
              maxLines: 1,
              overflow: TextOverflow.clip,
              style: AppTextStyles.micro.copyWith(
                color: AppColors.ink,
                fontWeight: FontWeight.w600,
              ),
            ),
          ),
          Expanded(
            child: Container(
              height: 4,
              decoration: BoxDecoration(
                color: color,
                borderRadius: BorderRadius.circular(AppRadius.pill),
              ),
            ),
          ),
          const SizedBox(width: 6),
          SizedBox(
            width: 24,
            child: Text(
              value,
              maxLines: 1,
              textAlign: TextAlign.right,
              style: AppTextStyles.micro.copyWith(
                color: color,
                fontWeight: FontWeight.w600,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _HeartRateCard extends StatelessWidget {
  const _HeartRateCard();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      width: 134,
      height: 110,
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.md),
        boxShadow: AppShadows.elevated,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const AppIconTile(
                icon: Icons.favorite_border_rounded,
                size: 18,
                iconSize: 12,
                radius: AppRadius.pill,
                color: AppColors.heartRate,
                tint: AppColors.highTint,
              ),
              const SizedBox(width: 5),
              Expanded(
                child: Text(
                  l10n.heartRate,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.micro.copyWith(
                    color: AppColors.ink,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
              Container(
                width: 6,
                height: 6,
                decoration: const BoxDecoration(
                  color: AppColors.heartRate,
                  shape: BoxShape.circle,
                ),
              ),
            ],
          ),
          const Spacer(),
          Row(
            crossAxisAlignment: CrossAxisAlignment.baseline,
            textBaseline: TextBaseline.alphabetic,
            children: [
              Text('72', style: AppTextStyles.metricM.copyWith(height: 1)),
              const SizedBox(width: 4),
              Flexible(
                child: Text(
                  l10n.beatsPerMinute,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.unit.copyWith(
                    color: AppColors.textSecondary,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          const SizedBox(
            height: 15,
            width: double.infinity,
            child: CustomPaint(painter: _HeartbeatPainter()),
          ),
        ],
      ),
    );
  }
}

class _SensorLivePill extends StatelessWidget {
  const _SensorLivePill();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 8),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.pill),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Container(
            width: 7,
            height: 7,
            decoration: const BoxDecoration(
              color: AppColors.normal,
              shape: BoxShape.circle,
            ),
          ),
          const SizedBox(width: 7),
          Text(
            l10n.sensorLive,
            style: AppTextStyles.micro.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ),
    );
  }
}

class _MiniLinePainter extends CustomPainter {
  const _MiniLinePainter();

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = AppColors.brand
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2
      ..strokeCap = StrokeCap.round;

    final path = Path()
      ..moveTo(0, size.height * 0.72)
      ..lineTo(size.width * 0.22, size.height * 0.54)
      ..lineTo(size.width * 0.38, size.height * 0.6)
      ..lineTo(size.width * 0.56, size.height * 0.32)
      ..lineTo(size.width * 0.76, size.height * 0.38)
      ..lineTo(size.width, size.height * 0.18);

    canvas.drawPath(path, paint);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

class _HeartbeatPainter extends CustomPainter {
  const _HeartbeatPainter();

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = AppColors.heartRate
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.8
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    final y = size.height * 0.55;
    final path = Path()
      ..moveTo(0, y)
      ..lineTo(size.width * 0.18, y)
      ..lineTo(size.width * 0.25, y - 4)
      ..lineTo(size.width * 0.31, y + 5)
      ..lineTo(size.width * 0.36, y - 10)
      ..lineTo(size.width * 0.42, y + 2)
      ..lineTo(size.width * 0.56, y)
      ..lineTo(size.width * 0.66, y + 3)
      ..lineTo(size.width * 0.74, y - 2)
      ..lineTo(size.width, y);

    canvas.drawPath(path, paint);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

// Faint dots behind the illustration, sized along a gentle wave.
class _DottedBackdropPainter extends CustomPainter {
  const _DottedBackdropPainter();

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()..color = AppColors.brandAura;
    const gap = 22.0;

    for (var x = 4.0; x < size.width; x += gap) {
      for (var y = 4.0; y < size.height; y += gap) {
        final wave = math.sin((x + y) / 32) * 0.25;
        canvas.drawCircle(Offset(x, y), 1.0 + wave.abs(), paint);
      }
    }
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
