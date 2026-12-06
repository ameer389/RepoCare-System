import 'package:flutter/material.dart';

import '../../l10n/app_localizations.dart';
import '../theme/app_colors.dart';
import '../theme/app_text_styles.dart';

/// Semantic tone of an [AppStatusChip].
enum AppStatusTone { normal, high, low, fluctuating, info, neutral }

/// Colors for one [AppStatusTone].
@immutable
class AppStatusColors {
  const AppStatusColors({
    required this.tint,
    required this.text,
    required this.mark,
  });

  /// Chip background.
  final Color tint;

  /// Chip label.
  final Color text;

  /// Dots, markers, strong accents.
  final Color mark;

  static AppStatusColors of(AppStatusTone tone) {
    return switch (tone) {
      AppStatusTone.normal => const AppStatusColors(
        tint: AppColors.normalTint,
        text: AppColors.normalText,
        mark: AppColors.normal,
      ),
      AppStatusTone.high => const AppStatusColors(
        tint: AppColors.highTint,
        text: AppColors.highText,
        mark: AppColors.high,
      ),
      AppStatusTone.low => const AppStatusColors(
        tint: AppColors.lowTint,
        text: AppColors.lowText,
        mark: AppColors.low,
      ),
      AppStatusTone.fluctuating => const AppStatusColors(
        tint: AppColors.fluctuatingTint,
        text: AppColors.fluctuatingText,
        mark: AppColors.fluctuating,
      ),
      AppStatusTone.info => const AppStatusColors(
        tint: AppColors.brandTint,
        text: AppColors.brandDark,
        mark: AppColors.brand,
      ),
      AppStatusTone.neutral => const AppStatusColors(
        tint: AppColors.neutralTint,
        text: AppColors.textSecondary,
        mark: AppColors.neutralMark,
      ),
    };
  }
}

/// Small status pill (biomarker flags, trend directions, report status).
class AppStatusChip extends StatelessWidget {
  const AppStatusChip({
    required this.tone,
    required this.label,
    this.dense = false,
    this.icon,
    this.busy = false,
    this.onDark = false,
    super.key,
  }) : flag = null;

  /// Maps a backend biomarker flag to a chip:
  /// `NORMAL → normal`, `HIGH`/`CRITICAL_HIGH → high`,
  /// `LOW`/`CRITICAL_LOW → low`, anything else (or null) → neutral.
  ///
  /// The label comes from the existing flag l10n keys; an unknown flag shows
  /// the raw backend value (as report screens already do), and a missing flag
  /// shows `l10n.unknown`. Pass [label] to override.
  const AppStatusChip.fromFlag(
    this.flag, {
    String? label,
    this.dense = false,
    this.icon,
    this.busy = false,
    super.key,
  }) : tone = null,
       label = label ?? '',
       onDark = false;

  /// Shortcut for a "fluctuating" trend chip; label defaults to
  /// `l10n.trendFluctuating`.
  const AppStatusChip.fluctuating({
    this.label = '',
    this.dense = false,
    this.icon,
    this.busy = false,
    super.key,
  }) : tone = AppStatusTone.fluctuating,
       flag = null,
       onDark = false;

  const AppStatusChip.info({
    required this.label,
    this.dense = false,
    this.icon,
    this.busy = false,
    super.key,
  }) : tone = AppStatusTone.info,
       flag = null,
       onDark = false;

  const AppStatusChip.neutral({
    required this.label,
    this.dense = false,
    this.icon,
    this.busy = false,
    super.key,
  }) : tone = AppStatusTone.neutral,
       flag = null,
       onDark = false;

  final AppStatusTone? tone;
  final String? flag;
  final String label;

  /// Smaller variant used inside list rows (11px, tighter padding).
  final bool dense;
  final IconData? icon;

  /// Shows a small spinning ring in place of [icon] (e.g. a report that is
  /// still processing). Static when animations are disabled.
  final bool busy;

  /// Frosted glass pill with white text, for a chip on the navy hero card
  /// (e.g. a glucose trend). The [tone] is ignored.
  final bool onDark;

  /// Key of the [busy] ring.
  static const busyIndicatorKey = ValueKey('app-status-chip-busy');

  /// Pure mapping from a backend flag to a tone.
  static AppStatusTone toneForFlag(String? flag) {
    return switch (flag?.trim().toUpperCase()) {
      'NORMAL' => AppStatusTone.normal,
      'HIGH' || 'CRITICAL_HIGH' => AppStatusTone.high,
      'LOW' || 'CRITICAL_LOW' => AppStatusTone.low,
      _ => AppStatusTone.neutral,
    };
  }

  /// Localized label for a backend flag.
  static String labelForFlag(String? flag, AppLocalizations l10n) {
    final normalized = flag?.trim();
    if (normalized == null || normalized.isEmpty) return l10n.unknown;
    return switch (toneForFlag(normalized)) {
      AppStatusTone.normal => l10n.normal,
      AppStatusTone.high => l10n.high,
      AppStatusTone.low => l10n.low,
      _ => normalized,
    };
  }

  AppStatusTone get resolvedTone => tone ?? toneForFlag(flag);

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final resolved = resolvedTone;
    final colors = onDark
        ? const AppStatusColors(
            tint: AppColors.onDarkGlass,
            text: AppColors.onDark,
            mark: AppColors.onDark,
          )
        : AppStatusColors.of(resolved);
    final text = label.isNotEmpty
        ? label
        : tone == null
        ? labelForFlag(flag, l10n)
        : resolved == AppStatusTone.fluctuating
        ? l10n.trendFluctuating
        : '';
    final textStyle = (dense ? AppTextStyles.micro : AppTextStyles.caption)
        .copyWith(color: colors.text, fontWeight: FontWeight.w500);

    return Container(
      padding: dense
          ? const EdgeInsets.symmetric(horizontal: 8, vertical: 1)
          : const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
      decoration: BoxDecoration(
        color: colors.tint,
        borderRadius: BorderRadius.circular(dense ? 8 : 10),
        border: onDark ? Border.all(color: AppColors.onDarkGlassBorder) : null,
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (busy) ...[
            _BusyRing(size: dense ? 10 : 12, color: colors.text),
            const SizedBox(width: 5),
          ] else if (icon != null) ...[
            Icon(icon, size: dense ? 12 : 14, color: colors.text),
            const SizedBox(width: 4),
          ],
          Flexible(
            child: Text(
              text,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: textStyle,
            ),
          ),
        ],
      ),
    );
  }
}

class _BusyRing extends StatelessWidget {
  const _BusyRing({required this.size, required this.color});

  final double size;
  final Color color;

  @override
  Widget build(BuildContext context) {
    final reduceMotion = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    return SizedBox.square(
      dimension: size,
      child: CircularProgressIndicator(
        key: AppStatusChip.busyIndicatorKey,
        // A fixed three-quarter ring when motion is reduced.
        value: reduceMotion ? 0.75 : null,
        strokeWidth: 1.6,
        color: color,
        backgroundColor: color.withValues(alpha: 0.18),
      ),
    );
  }
}
