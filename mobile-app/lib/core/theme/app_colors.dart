import 'package:flutter/material.dart';

/// Central color palette for the RepoCare UI.
///
/// Identity: calm white clinical surfaces plus one dark brand "moment" per
/// screen (the navy hero card), built on the logo's blue gradient.
abstract final class AppColors {
  // Brand (from the logo gradient).
  static const brandLight = Color(0xFF4A90E8);
  static const brand = Color(0xFF1E6FE0);
  static const brandDark = Color(0xFF0B4FA3);

  /// Base of the dark "moment" card (health score, everything AI).
  static const navy = Color(0xFF0A2A5E);

  /// Icon tiles and soft buttons.
  static const brandTint = Color(0xFFE6EFFC);

  /// Informational notes.
  static const infoTint = Color(0xFFEAF1FC);

  /// Outline of white brand pills and chips (AI capability pills,
  /// follow-up chips).
  static const brandOutline = Color(0xFFDCE7F8);

  /// Outline of a focused or filled brand input (the chat composer).
  static const brandFocus = Color(0xFFCFE0F7);

  /// The soft brand aura at the top of the AI chat.
  static const brandAura = Color(0xFFDCE9FC);

  // Slightly stronger outlines for cards filled with a status tint.
  static const brandTintBorder = Color(0xFFD3E3FA);
  static const highTintBorder = Color(0xFFF9D6D1);
  static const normalTintBorder = Color(0xFFCBEDE6);
  static const fluctuatingTintBorder = Color(0xFFDFD9F6);

  // Neutrals.
  static const ink = Color(0xFF0A1628);
  static const textSecondary = Color(0xFF5A6B80);
  static const textTertiary = Color(0xFF8696A9);

  /// Long explanatory text.
  static const textBody = Color(0xFF33445A);
  static const background = Color(0xFFF3F5F8);
  static const surface = Colors.white;
  static const border = Color(0xFFE8EDF3);
  static const divider = Color(0xFFEEF2F6);
  static const segmentedTrack = Color(0xFFE9EDF3);

  // Status (biomarker flags, alerts).
  static const normal = Color(0xFF12A594);
  static const normalTint = Color(0xFFE5F6F3);
  static const normalText = Color(0xFF0B7A6E);
  static const high = Color(0xFFE5484D);
  static const highTint = Color(0xFFFFECE9);
  static const highText = Color(0xFFC2311F);
  static const low = Color(0xFFF59E0B);
  static const lowTint = Color(0xFFFFF3E0);
  static const lowText = Color(0xFF8A4B06);
  static const fluctuating = Color(0xFF6D5BD0);
  static const fluctuatingTint = Color(0xFFF0EDFB);
  static const fluctuatingText = Color(0xFF4A3AA8);
  static const neutralTint = Color(0xFFF1F4F8);
  static const neutralMark = Color(0xFF94A3B8);

  // Range-bar zones.
  static const zoneNormal = Color(0xFFCDEFEA);
  static const zoneLow = Color(0xFFFDE7C7);
  static const zoneHigh = Color(0xFFFFD3CD);

  // Score rings (one per score component).
  static const ringBmi = Color(0xFF2DD4BF);
  static const ringLipids = Color(0xFFFF7A66);
  static const ringGlucose = Color(0xFF60A5FA);

  // Vitals.
  static const heartRate = Color(0xFFE5484D);
  static const spo2 = Color(0xFF6D5BD0);
  static const temperature = Color(0xFFC27A0A);

  // On-dark text (inside navy cards).
  static const onDarkSecondary = Color(0xFFC7D3E3);
  static const onDarkMuted = Color(0xFFA9C1E2);
  static const onDarkBody = Color(0xFFE3ECF9);

  /// Warm accent on navy (e.g. the score factor pulling the score down).
  static const onDarkWarning = Color(0xFFFFB4A8);

  /// Frosted "glass" fill of icon circles on navy (white at 14%).
  static const onDarkGlass = Color(0x24FFFFFF);

  /// Outline of the glass circles on navy (white at 22%).
  static const onDarkGlassBorder = Color(0x38FFFFFF);

  /// Skeleton placeholder lines on navy (white at 16%).
  static const onDarkSkeleton = Color(0x29FFFFFF);

  static const error = Color(0xFFC2311F);

  // ---- Backward-compatible aliases (used across existing screens) ----
  static const primary = brand;
  static const secondary = brandLight;
  static const blue = brand;
  static const sky = brandLight;
  static const deep = brandDark;
  static const teal = normal;
  static const textPrimary = ink;
}
