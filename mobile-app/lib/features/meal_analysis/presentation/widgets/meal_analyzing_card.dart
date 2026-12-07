import 'dart:io';

import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../l10n/app_localizations.dart';
import 'meal_photo.dart';

/// Shown while the analysis request runs: the picked photo under a scanning
/// line, "Analyzing your meal…" and a muted "This may take a few seconds."
///
/// The line sweeps up and down; with animations disabled (accessibility
/// setting) it rests in the middle.
class MealAnalyzingCard extends StatelessWidget {
  const MealAnalyzingCard({required this.file, super.key});

  final File file;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      liveRegion: true,
      label: l10n.mealAnalyzing,
      child: Column(
        key: const ValueKey('meal-analyzing'),
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          ClipRRect(
            borderRadius: BorderRadius.circular(AppRadius.xl),
            child: Stack(
              children: [
                MealPhoto(file: file),
                Positioned.fill(
                  child: ColoredBox(
                    color: AppColors.navy.withValues(alpha: 0.28),
                  ),
                ),
                const Positioned.fill(child: _ScanLine()),
              ],
            ),
          ),
          const SizedBox(height: 16),
          ExcludeSemantics(
            child: Text(
              l10n.mealAnalyzing,
              textAlign: TextAlign.center,
              style: AppTextStyles.title,
            ),
          ),
          const SizedBox(height: 2),
          Text(
            l10n.mealAnalyzingHint,
            textAlign: TextAlign.center,
            style: AppTextStyles.bodySmall.copyWith(
              color: AppColors.textSecondary,
            ),
          ),
        ],
      ),
    );
  }
}

class _ScanLine extends StatefulWidget {
  const _ScanLine();

  @override
  State<_ScanLine> createState() => _ScanLineState();
}

class _ScanLineState extends State<_ScanLine>
    with SingleTickerProviderStateMixin {
  static const _sweep = Duration(milliseconds: 1600);
  static const double _glowHeight = 56;

  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: _sweep,
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final reduceMotion = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    if (reduceMotion) {
      _controller
        ..stop()
        ..value = 0.5;
    } else if (!_controller.isAnimating) {
      _controller.repeat(reverse: true);
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return IgnorePointer(
      child: LayoutBuilder(
        builder: (context, constraints) {
          final travel = (constraints.maxHeight - _glowHeight).clamp(
            0.0,
            double.infinity,
          );
          return AnimatedBuilder(
            animation: _controller,
            builder: (context, child) => Stack(
              children: [
                Positioned(
                  left: 0,
                  right: 0,
                  top: travel * Curves.easeInOut.transform(_controller.value),
                  child: child!,
                ),
              ],
            ),
            child: Container(
              key: const ValueKey('meal-scan-line'),
              height: _glowHeight,
              decoration: BoxDecoration(
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [
                    AppColors.brandLight.withValues(alpha: 0),
                    AppColors.brandLight.withValues(alpha: 0.35),
                    AppColors.brandLight.withValues(alpha: 0),
                  ],
                ),
              ),
              alignment: Alignment.center,
              child: Container(
                height: 2,
                color: AppColors.surface.withValues(alpha: 0.9),
              ),
            ),
          );
        },
      ),
    );
  }
}
