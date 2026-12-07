import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../health_profile_labels.dart';
import 'profile_health_chip.dart';

/// One labelled list of a profile card (e.g. Chronic conditions): its saved
/// values as coloured chips, or — when empty — a muted "None" (or, for
/// [missingText], a small amber line) with an "Add" button that opens Edit
/// profile.
class ProfileValueGroup extends StatelessWidget {
  const ProfileValueGroup({
    required this.list,
    required this.title,
    required this.values,
    this.missingText,
    this.missingKey,
    super.key,
  });

  final HealthProfileList list;
  final String title;
  final List<String> values;

  /// When set, an empty list is a missing detail: shown as a small amber
  /// line with this text instead of the muted "None".
  final String? missingText;
  final Key? missingKey;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final cleanValues = values
        .map((value) => value.trim())
        .where((value) => value.isNotEmpty)
        .toList(growable: false);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        Text(title, style: AppTextStyles.caption),
        const SizedBox(height: AppSpacing.sm),
        if (cleanValues.isEmpty)
          Row(
            children: [
              Expanded(
                child: missingText == null
                    ? Text(
                        l10n.profileNone,
                        key: missingKey,
                        style: AppTextStyles.bodySmall.copyWith(
                          color: AppColors.textTertiary,
                        ),
                      )
                    : _MissingLine(key: missingKey, text: missingText!),
              ),
              TextButton(
                key: ValueKey('profile-add-${list.name}'),
                onPressed: () => context.go(AppRoutes.profileEdit),
                style: TextButton.styleFrom(
                  padding: const EdgeInsets.symmetric(
                    horizontal: AppSpacing.sm,
                  ),
                  minimumSize: const Size(44, 32),
                  tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                  textStyle: AppTextStyles.label.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                child: Text(l10n.add),
              ),
            ],
          )
        else
          Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.sm,
            children: [
              for (final value in cleanValues)
                ProfileHealthChip(
                  key: ValueKey('profile-chip-${list.name}-$value'),
                  list: list,
                  value: value,
                ),
            ],
          ),
      ],
    );
  }
}

/// Small amber line for a missing optional detail.
class _MissingLine extends StatelessWidget {
  const _MissingLine({required this.text, super.key});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        const Icon(Icons.error_outline_rounded, size: 16, color: AppColors.low),
        const SizedBox(width: 6),
        Flexible(
          child: Text(
            text,
            style: AppTextStyles.caption.copyWith(
              color: AppColors.lowText,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
      ],
    );
  }
}
