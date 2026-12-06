import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../l10n/app_localizations.dart';

/// Progress of the three registration steps (Account · Profile · Health):
/// brand circles with a check when done and the number when current or
/// upcoming, joined by lines (brand up to the current step,
/// [AppColors.segmentedTrack] after it), with the step names under them; the
/// current name is brand 600. Mirrors itself in RTL.
class AuthStepIndicator extends StatelessWidget {
  const AuthStepIndicator({required this.currentStep, super.key})
    : assert(currentStep >= 1 && currentStep <= totalSteps);

  /// 1-based step being filled in.
  final int currentStep;

  static const int totalSteps = 3;
  static const double circleSize = 32;
  static const double lineThickness = 2;

  /// Key of step [step]'s circle (1-based).
  static ValueKey<String> stepKey(int step) => ValueKey('auth-step-$step');

  /// Key of the line joining step [step] to the one before it.
  static ValueKey<String> lineKey(int step) => ValueKey('auth-step-line-$step');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final labels = [l10n.stepAccount, l10n.stepProfile, l10n.stepHealth];

    return Semantics(
      container: true,
      label: l10n.authStepLabel(currentStep, totalSteps),
      excludeSemantics: true,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          for (var step = 1; step <= totalSteps; step++)
            Expanded(
              child: _Step(
                step: step,
                label: labels[step - 1],
                currentStep: currentStep,
              ),
            ),
        ],
      ),
    );
  }
}

class _Step extends StatelessWidget {
  const _Step({
    required this.step,
    required this.label,
    required this.currentStep,
  });

  final int step;
  final String label;
  final int currentStep;

  @override
  Widget build(BuildContext context) {
    final done = step < currentStep;
    final current = step == currentStep;
    final filled = done || current;

    Widget halfLine({required bool visible, required bool reached, Key? key}) {
      return Expanded(
        child: visible
            ? Container(
                key: key,
                height: AuthStepIndicator.lineThickness,
                color: reached ? AppColors.brand : AppColors.segmentedTrack,
              )
            : const SizedBox.shrink(),
      );
    }

    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        SizedBox(
          height: AuthStepIndicator.circleSize,
          child: Row(
            children: [
              // The line into this step is brand once this step is reached.
              halfLine(
                visible: step > 1,
                reached: filled,
                key: AuthStepIndicator.lineKey(step),
              ),
              Container(
                key: AuthStepIndicator.stepKey(step),
                width: AuthStepIndicator.circleSize,
                height: AuthStepIndicator.circleSize,
                alignment: Alignment.center,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: filled ? AppColors.brand : AppColors.surface,
                  border: Border.all(
                    color: current
                        ? AppColors.brandTint
                        : filled
                        ? AppColors.brand
                        : AppColors.border,
                    width: current ? 3 : 1.5,
                  ),
                ),
                child: done
                    ? const Icon(
                        Icons.check_rounded,
                        size: 18,
                        color: AppColors.surface,
                      )
                    : Text(
                        '$step',
                        style: AppTextStyles.label.copyWith(
                          fontWeight: FontWeight.w600,
                          color: filled
                              ? AppColors.surface
                              : AppColors.textSecondary,
                        ),
                      ),
              ),
              halfLine(
                visible: step < AuthStepIndicator.totalSteps,
                reached: step < currentStep,
              ),
            ],
          ),
        ),
        const SizedBox(height: 6),
        Text(
          label,
          key: ValueKey('auth-step-label-$step'),
          textAlign: TextAlign.center,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: AppTextStyles.caption.copyWith(
            color: current ? AppColors.brand : AppColors.textSecondary,
            fontWeight: current ? FontWeight.w600 : FontWeight.w400,
          ),
        ),
      ],
    );
  }
}
