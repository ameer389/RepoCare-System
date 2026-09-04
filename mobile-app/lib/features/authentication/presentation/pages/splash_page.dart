import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../widgets/auth_header.dart';

// First screen that introduces RepoCare and routes users into auth flows.
class SplashPage extends StatelessWidget {
  const SplashPage({super.key});

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: LayoutBuilder(
          builder: (context, constraints) {
            final isCompact = constraints.maxHeight < 720;

            return SingleChildScrollView(
              padding: EdgeInsets.fromLTRB(
                AppSpacing.lg,
                isCompact ? AppSpacing.md : AppSpacing.xl,
                AppSpacing.lg,
                AppSpacing.lg,
              ),
              child: ConstrainedBox(
                constraints: BoxConstraints(
                  minHeight:
                      constraints.maxHeight -
                      (isCompact ? AppSpacing.md : AppSpacing.xl) -
                      AppSpacing.lg,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    // Top brand area with a small AI health badge.
                    const Row(
                      children: [RepoCareBrand(), Spacer(), _AiHealthBadge()],
                    ),
                    SizedBox(height: isCompact ? AppSpacing.lg : 30),
                    const _SplashIllustration(),
                    SizedBox(height: isCompact ? AppSpacing.lg : 28),
                    // Main introduction text and primary navigation actions.
                    const _SplashTitle(),
                    const SizedBox(height: AppSpacing.sm),
                    Text(
                      l10n.splashDescription,
                      textAlign: TextAlign.center,
                      style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                        color: AppColors.textSecondary,
                        height: 1.35,
                        fontWeight: FontWeight.w500,
                      ),
                    ),
                    SizedBox(height: isCompact ? AppSpacing.lg : 26),
                    AppButton(
                      label: l10n.getStarted,
                      icon: Icons.arrow_forward_rounded,
                      iconPosition: AppButtonIconPosition.trailing,
                      onPressed: () => context.go('/register/account'),
                    ),
                    const SizedBox(height: AppSpacing.sm),
                    AppButton(
                      label: l10n.alreadyHaveAccount,
                      variant: AppButtonVariant.secondary,
                      onPressed: () => context.go('/login'),
                    ),
                    SizedBox(height: isCompact ? AppSpacing.lg : AppSpacing.xl),
                    Text(
                      l10n.splashDisclaimer,
                      textAlign: TextAlign.center,
                      style: Theme.of(context).textTheme.bodySmall?.copyWith(
                        color: AppColors.textSecondary.withValues(alpha: 0.66),
                        height: 1.35,
                        fontSize: 11,
                        fontWeight: FontWeight.w500,
                      ),
                    ),
                  ],
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}

// Small badge that highlights the app's AI-assisted health focus.
class _AiHealthBadge extends StatelessWidget {
  const _AiHealthBadge();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: AppSpacing.sm,
        vertical: 6,
      ),
      decoration: BoxDecoration(
        color: AppColors.sky.withValues(alpha: 0.1),
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: AppColors.sky.withValues(alpha: 0.24)),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(Icons.auto_awesome_rounded, size: 13, color: AppColors.blue),
          const SizedBox(width: 4),
          Text(
            l10n.splashAiHealthBadge,
            style: Theme.of(context).textTheme.labelSmall?.copyWith(
              color: AppColors.deep,
              fontWeight: FontWeight.w700,
            ),
          ),
        ],
      ),
    );
  }
}

// Localized splash headline with emphasis on key words.
class _SplashTitle extends StatelessWidget {
  const _SplashTitle();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return RichText(
      textAlign: TextAlign.center,
      text: TextSpan(
        style: Theme.of(context).textTheme.headlineMedium?.copyWith(
          color: AppColors.ink,
          fontSize: 28,
          height: 1.08,
          fontWeight: FontWeight.w800,
        ),
        children: [
          TextSpan(text: l10n.splashTitleYourHealth),
          TextSpan(
            text: l10n.splashTitleIntelligently,
            style: const TextStyle(color: AppColors.blue),
          ),
          TextSpan(
            text: l10n.splashTitleUnderstood,
            style: const TextStyle(color: AppColors.teal),
          ),
        ],
      ),
    );
  }
}

// Decorative health illustration built from lightweight Flutter widgets.
class _SplashIllustration extends StatelessWidget {
  const _SplashIllustration();

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 235,
      child: Stack(
        clipBehavior: Clip.none,
        children: [
          Positioned.fill(
            child: CustomPaint(painter: _DottedBackdropPainter()),
          ),
          Positioned(
            top: 12,
            left: 34,
            child: Transform.rotate(
              angle: -0.12,
              child: const _LabReportCard(),
            ),
          ),
          Positioned(
            top: 36,
            right: 48,
            child: Container(
              width: 48,
              height: 48,
              decoration: BoxDecoration(
                color: AppColors.blue,
                borderRadius: BorderRadius.circular(15),
                boxShadow: [
                  BoxShadow(
                    color: AppColors.blue.withValues(alpha: 0.28),
                    blurRadius: 22,
                    offset: const Offset(0, 12),
                  ),
                ],
              ),
              child: const Icon(
                Icons.auto_awesome_rounded,
                color: Colors.white,
                size: 22,
              ),
            ),
          ),
          const Positioned(top: 112, right: 30, child: _HeartRateCard()),
          const Positioned(bottom: 16, left: 52, child: _SensorLivePill()),
        ],
      ),
    );
  }
}

// Small report preview used inside the splash illustration.
class _LabReportCard extends StatelessWidget {
  const _LabReportCard();

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 150,
      height: 200,
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(18),
        boxShadow: [
          BoxShadow(
            color: AppColors.deep.withValues(alpha: 0.09),
            blurRadius: 28,
            offset: const Offset(0, 16),
          ),
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 10,
            height: 10,
            decoration: BoxDecoration(
              color: AppColors.blue,
              borderRadius: BorderRadius.circular(3),
            ),
          ),
          const SizedBox(height: 10),
          const _MetricRow(label: 'HbA1c', color: AppColors.teal, value: '5.4'),
          const SizedBox(height: 6),
          const _MetricRow(
            label: 'LDL',
            color: Color(0xFFF6A400),
            value: '108',
          ),
          const SizedBox(height: 6),
          const _MetricRow(label: 'TSH', color: AppColors.teal, value: '2.1'),
          const SizedBox(height: 6),
          const _MetricRow(label: 'Vit D', color: AppColors.teal, value: ''),
          const SizedBox(height: 10),
          SizedBox(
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
    return Row(
      children: [
        SizedBox(
          width: 34,
          child: Text(
            label,
            style: const TextStyle(
              color: AppColors.ink,
              fontSize: 9,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
        Expanded(
          child: Container(
            height: 4,
            decoration: BoxDecoration(
              color: color,
              borderRadius: BorderRadius.circular(99),
            ),
          ),
        ),
        const SizedBox(width: 7),
        SizedBox(
          width: 18,
          child: Text(
            value,
            textAlign: TextAlign.right,
            style: TextStyle(
              color: color,
              fontSize: 8,
              fontWeight: FontWeight.w800,
            ),
          ),
        ),
      ],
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
        color: Colors.white,
        borderRadius: BorderRadius.circular(17),
        boxShadow: [
          BoxShadow(
            color: AppColors.deep.withValues(alpha: 0.1),
            blurRadius: 26,
            offset: const Offset(0, 14),
          ),
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 18,
                height: 18,
                decoration: BoxDecoration(
                  color: const Color(0xFFFFEEF3),
                  borderRadius: BorderRadius.circular(99),
                ),
                child: const Icon(
                  Icons.favorite_border_rounded,
                  color: Color(0xFFFF5F88),
                  size: 12,
                ),
              ),
              const SizedBox(width: 5),
              Expanded(
                child: Text(
                  l10n.heartRate,
                  style: const TextStyle(
                    color: AppColors.ink,
                    fontSize: 10,
                    fontWeight: FontWeight.w800,
                  ),
                ),
              ),
              Container(
                width: 6,
                height: 6,
                decoration: const BoxDecoration(
                  color: Color(0xFFFF5F88),
                  shape: BoxShape.circle,
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              const Text(
                '72',
                style: TextStyle(
                  color: AppColors.ink,
                  fontSize: 25,
                  height: 0.9,
                  fontWeight: FontWeight.w800,
                ),
              ),
              const SizedBox(width: 4),
              Text(
                l10n.beatsPerMinute,
                style: TextStyle(
                  color: AppColors.textSecondary,
                  fontSize: 10,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          SizedBox(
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
        color: Colors.white,
        borderRadius: BorderRadius.circular(999),
        boxShadow: [
          BoxShadow(
            color: AppColors.deep.withValues(alpha: 0.08),
            blurRadius: 18,
            offset: const Offset(0, 8),
          ),
        ],
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Container(
            width: 7,
            height: 7,
            decoration: const BoxDecoration(
              color: AppColors.teal,
              shape: BoxShape.circle,
            ),
          ),
          const SizedBox(width: 7),
          Text(
            l10n.sensorLive,
            style: const TextStyle(
              color: AppColors.textSecondary,
              fontSize: 10,
              fontWeight: FontWeight.w800,
            ),
          ),
        ],
      ),
    );
  }
}

class _MiniLinePainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = AppColors.blue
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
  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = const Color(0xFFFF5F88)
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

// Draws the dotted background behind the splash illustration.
class _DottedBackdropPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()..color = AppColors.sky.withValues(alpha: 0.08);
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
