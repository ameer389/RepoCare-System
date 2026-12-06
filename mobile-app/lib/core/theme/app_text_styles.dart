import 'package:flutter/material.dart';

import 'app_colors.dart';

/// Bundled font families (declared in `pubspec.yaml` under `flutter: fonts:`
/// with weights 400/500/600/700). Neither family ships heavier weights, so
/// avoid `FontWeight.w800`/`w900` — they would be synthesized.
abstract final class AppFonts {
  /// Headings, card titles and all numeric values.
  static const display = 'Alexandria';

  /// Body, labels, buttons, chips.
  static const body = 'IBMPlexSansArabic';

  static const fallback = <String>[body];
}

/// Reusable text styles. Sizes come from the approved mockups.
abstract final class AppTextStyles {
  // ---- Alexandria: headings ----
  static const display = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 28,
    fontWeight: FontWeight.w600,
    height: 1.3,
    color: AppColors.ink,
  );
  static const headline = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 24,
    fontWeight: FontWeight.w600,
    height: 1.35,
    color: AppColors.ink,
  );

  /// Centred greeting of the AI chat (22/600).
  static const headlineMedium = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 22,
    fontWeight: FontWeight.w600,
    height: 1.4,
    color: AppColors.ink,
  );

  /// Greeting / small headline (20/600).
  static const headlineSmall = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 20,
    fontWeight: FontWeight.w600,
    height: 1.3,
    color: AppColors.ink,
  );

  /// A name on a navy hero card, e.g. the highlighted trend (18/500).
  static const heroName = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 18,
    fontWeight: FontWeight.w500,
    height: 1.35,
    color: AppColors.ink,
  );

  /// Section headings (16/600).
  static const title = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 16,
    fontWeight: FontWeight.w600,
    height: 1.4,
    color: AppColors.ink,
  );

  /// Larger title variant (17/600).
  static const titleLarge = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 17,
    fontWeight: FontWeight.w600,
    height: 1.4,
    color: AppColors.ink,
  );

  /// Small sub-heading inside a card (Alexandria 14/600).
  static const subheading = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 14,
    fontWeight: FontWeight.w600,
    height: 1.4,
    color: AppColors.ink,
  );
  static const cardTitle = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 15,
    fontWeight: FontWeight.w500,
    height: 1.4,
    color: AppColors.ink,
  );

  // ---- IBM Plex Sans Arabic: body ----
  static const body = TextStyle(
    fontFamily: AppFonts.body,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 14,
    fontWeight: FontWeight.w400,
    height: 1.5,
    color: AppColors.ink,
  );

  /// Emphasised list-item title, e.g. a biomarker name (15/600).
  static const itemTitle = TextStyle(
    fontFamily: AppFonts.body,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 15,
    fontWeight: FontWeight.w600,
    height: 1.4,
    color: AppColors.ink,
  );
  static const bodySecondary = TextStyle(
    fontFamily: AppFonts.body,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 14,
    fontWeight: FontWeight.w400,
    height: 1.5,
    color: AppColors.textSecondary,
  );

  /// Long explanatory text.
  static const bodyLong = TextStyle(
    fontFamily: AppFonts.body,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 13,
    fontWeight: FontWeight.w400,
    height: 1.7,
    color: AppColors.textBody,
  );
  static const bodySmall = TextStyle(
    fontFamily: AppFonts.body,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 13,
    fontWeight: FontWeight.w400,
    height: 1.5,
    color: AppColors.ink,
  );
  static const label = TextStyle(
    fontFamily: AppFonts.body,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 13,
    fontWeight: FontWeight.w500,
    height: 1.4,
    color: AppColors.ink,
  );
  static const caption = TextStyle(
    fontFamily: AppFonts.body,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 12,
    fontWeight: FontWeight.w400,
    height: 1.4,
    color: AppColors.textSecondary,
  );
  static const micro = TextStyle(
    fontFamily: AppFonts.body,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 11,
    fontWeight: FontWeight.w400,
    height: 1.3,
    color: AppColors.textSecondary,
  );
  static const button = TextStyle(
    fontFamily: AppFonts.body,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 15,
    fontWeight: FontWeight.w600,
    height: 1.3,
  );

  // ---- Alexandria: numeric values ----
  /// A live reading that is the whole point of its card, e.g. the latest
  /// glucose value on the device hero (48/600).
  static const metricJumbo = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 48,
    fontWeight: FontWeight.w600,
    height: 1,
    color: AppColors.ink,
  );

  /// The single headline value of a detail screen (40/600).
  static const metricHero = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 40,
    fontWeight: FontWeight.w600,
    height: 1,
    color: AppColors.ink,
  );
  static const metricXL = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 34,
    fontWeight: FontWeight.w600,
    height: 1,
    color: AppColors.ink,
  );
  static const metricL = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 26,
    fontWeight: FontWeight.w600,
    height: 1.1,
    color: AppColors.ink,
  );
  static const metricM = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 24,
    fontWeight: FontWeight.w600,
    height: 1.15,
    color: AppColors.ink,
  );
  static const metricS = TextStyle(
    fontFamily: AppFonts.display,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 17,
    fontWeight: FontWeight.w600,
    height: 1.2,
    color: AppColors.ink,
  );

  /// Units next to a metric (`mg/dL`, `bpm`, `%`).
  static const unit = TextStyle(
    fontFamily: AppFonts.body,
    fontFamilyFallback: AppFonts.fallback,
    fontSize: 11,
    fontWeight: FontWeight.w400,
    height: 1.3,
    color: AppColors.textTertiary,
  );

  // ---- Backward-compatible names ----
  static const pageTitle = headline;
}
