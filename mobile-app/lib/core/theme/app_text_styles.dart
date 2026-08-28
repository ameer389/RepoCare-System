import 'package:flutter/material.dart';

import 'app_colors.dart';

abstract final class AppTextStyles {
  static const pageTitle = TextStyle(
    color: AppColors.textPrimary,
    fontSize: 24,
    fontWeight: FontWeight.w600,
  );
  static const body = TextStyle(color: AppColors.textSecondary, fontSize: 16);
  static const button = TextStyle(fontSize: 16, fontWeight: FontWeight.w600);
}
