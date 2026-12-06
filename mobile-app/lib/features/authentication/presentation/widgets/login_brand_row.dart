import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../l10n/app_localizations.dart';

/// The brand row at the top of Login: the name and tagline ("repoCare ·
/// Smart healthcare"), then a small strip with a report, a pulse line, an
/// "AI" pill and a health shield.
class LoginBrandRow extends StatelessWidget {
  const LoginBrandRow({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      key: const ValueKey('login-brand-row'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        Text(l10n.repoCareBrand, style: AppTextStyles.headlineSmall),
        Text(
          l10n.smartHealthcare,
          style: AppTextStyles.label.copyWith(
            color: AppColors.brand,
            fontWeight: FontWeight.w600,
          ),
        ),
        const SizedBox(height: 14),
        const _HealthSignalStrip(),
      ],
    );
  }
}

class _HealthSignalStrip extends StatelessWidget {
  const _HealthSignalStrip();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return ExcludeSemantics(
      child: Container(
        height: 58,
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
        decoration: BoxDecoration(
          color: AppColors.brandTint,
          borderRadius: BorderRadius.circular(AppRadius.lg),
        ),
        child: Row(
          children: [
            const _StripIcon(icon: Icons.description_outlined),
            const SizedBox(width: 14),
            const Expanded(child: CustomPaint(painter: _SignalLinePainter())),
            const SizedBox(width: 14),
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
              decoration: BoxDecoration(
                color: AppColors.surface,
                borderRadius: BorderRadius.circular(AppRadius.pill),
              ),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  const Icon(
                    Icons.auto_awesome_rounded,
                    size: 14,
                    color: AppColors.brand,
                  ),
                  const SizedBox(width: 4),
                  Text(
                    l10n.aiShortLabel,
                    style: AppTextStyles.caption.copyWith(
                      color: AppColors.brand,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: 10),
            const _StripIcon(icon: Icons.health_and_safety_outlined),
          ],
        ),
      ),
    );
  }
}

class _StripIcon extends StatelessWidget {
  const _StripIcon({required this.icon});

  final IconData icon;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 34,
      height: 34,
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.sm),
      ),
      child: Icon(icon, color: AppColors.brand, size: 18),
    );
  }
}

// Draws the pulse line inside the health signal strip.
class _SignalLinePainter extends CustomPainter {
  const _SignalLinePainter();

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = AppColors.brand
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.4
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    final centerY = size.height * 0.52;
    final path = Path()
      ..moveTo(0, centerY)
      ..lineTo(size.width * 0.18, centerY)
      ..lineTo(size.width * 0.22, centerY - 9)
      ..lineTo(size.width * 0.26, centerY + 8)
      ..lineTo(size.width * 0.30, centerY)
      ..lineTo(size.width * 0.56, centerY)
      ..lineTo(size.width * 0.60, centerY - 5)
      ..lineTo(size.width * 0.64, centerY + 6)
      ..lineTo(size.width * 0.70, centerY)
      ..lineTo(size.width * 0.82, centerY)
      ..lineTo(size.width * 0.86, centerY - 12)
      ..lineTo(size.width * 0.90, centerY + 10)
      ..lineTo(size.width * 0.94, centerY)
      ..lineTo(size.width, centerY);

    canvas.drawPath(path, paint);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
