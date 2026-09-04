import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';

import 'app_colors.dart';
import 'app_radius.dart';

// Builds the shared Material theme used across RepoCare screens.
abstract final class AppTheme {
  static ThemeData get light {
    // Uses an Arabic-capable font so English and Arabic text render consistently.
    final fontFamily = GoogleFonts.ibmPlexSansArabic().fontFamily;
    final colorScheme = ColorScheme.fromSeed(
      seedColor: AppColors.primary,
      brightness: Brightness.light,
      surface: AppColors.surface,
      error: AppColors.error,
    );

    final baseTheme = ThemeData(
      useMaterial3: true,
      colorScheme: colorScheme,
      fontFamily: fontFamily,
    );

    // Applies the same font family to Material text styles.
    final textTheme = GoogleFonts.ibmPlexSansArabicTextTheme(
      baseTheme.textTheme,
    );
    final primaryTextTheme = GoogleFonts.ibmPlexSansArabicTextTheme(
      baseTheme.primaryTextTheme,
    );

    // Customizes only app-wide defaults such as colors, buttons, and inputs.
    return baseTheme.copyWith(
      scaffoldBackgroundColor: AppColors.background,
      textTheme: textTheme,
      primaryTextTheme: primaryTextTheme,
      appBarTheme: baseTheme.appBarTheme.copyWith(
        titleTextStyle: primaryTextTheme.titleLarge,
        toolbarTextStyle: primaryTextTheme.bodyMedium,
      ),
      chipTheme: baseTheme.chipTheme.copyWith(
        labelStyle: textTheme.labelLarge,
        secondaryLabelStyle: textTheme.labelLarge,
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(textStyle: textTheme.labelLarge),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(textStyle: textTheme.labelLarge),
      ),
      textButtonTheme: TextButtonThemeData(
        style: TextButton.styleFrom(textStyle: textTheme.labelLarge),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: AppColors.surface,
        labelStyle: textTheme.bodyLarge,
        hintStyle: textTheme.bodyLarge,
        helperStyle: textTheme.bodySmall,
        errorStyle: textTheme.bodySmall?.copyWith(color: AppColors.error),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(AppRadius.md),
        ),
      ),
    );
  }
}
