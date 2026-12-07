import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_radius.dart';
import '../theme/app_text_styles.dart';

/// Colour family of an [AppInfoNote].
enum AppInfoNoteTone {
  /// Brand blue on [AppColors.infoTint] (privacy notes, hints).
  info,

  /// Amber on [AppColors.lowTint] (something needs attention: an expired
  /// connection, a failed action, a safety notice).
  warning,

  /// Green on [AppColors.normalTint] (an action succeeded).
  success,

  /// Red on [AppColors.highTint] (an action failed and needs the user, e.g.
  /// a form that could not be saved or a sign-in error).
  error,
}

/// Small informational note: an icon and a short text on a tinted
/// background (privacy notes, hints under a form, banners).
///
/// [tone] picks the colours. An optional [action] (usually a dense
/// [AppButton]) sits under the text, e.g. "Reconnect" in an expired-access
/// banner. With [liveRegion] screen readers announce changes (feedback that
/// appears after an action).
class AppInfoNote extends StatelessWidget {
  const AppInfoNote({
    required this.text,
    this.icon = Icons.info_outline_rounded,
    this.tone = AppInfoNoteTone.info,
    this.action,
    this.liveRegion = false,
    super.key,
  });

  final String text;
  final IconData icon;
  final AppInfoNoteTone tone;

  /// Optional widget under the text, aligned to the start edge.
  final Widget? action;
  final bool liveRegion;

  static ({Color tint, Color mark}) colorsOf(AppInfoNoteTone tone) {
    return switch (tone) {
      AppInfoNoteTone.info => (tint: AppColors.infoTint, mark: AppColors.brand),
      AppInfoNoteTone.warning => (
        tint: AppColors.lowTint,
        mark: AppColors.lowText,
      ),
      AppInfoNoteTone.success => (
        tint: AppColors.normalTint,
        mark: AppColors.normalText,
      ),
      AppInfoNoteTone.error => (
        tint: AppColors.highTint,
        mark: AppColors.highText,
      ),
    };
  }

  @override
  Widget build(BuildContext context) {
    final colors = colorsOf(tone);
    final note = Container(
      padding: const EdgeInsetsDirectional.fromSTEB(12, 10, 14, 10),
      decoration: BoxDecoration(
        color: colors.tint,
        borderRadius: BorderRadius.circular(AppRadius.sm),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.only(top: 1),
            child: Icon(icon, size: 18, color: colors.mark),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(
                  text,
                  style: AppTextStyles.caption.copyWith(
                    color: AppColors.textBody,
                  ),
                ),
                if (action != null) ...[const SizedBox(height: 10), action!],
              ],
            ),
          ),
        ],
      ),
    );
    return liveRegion ? Semantics(liveRegion: true, child: note) : note;
  }
}
