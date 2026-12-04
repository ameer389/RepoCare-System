import 'package:flutter/material.dart';

import '../../../../core/theme/app_text_styles.dart';

/// Backend insight text laid out in the insight's own language direction
/// (`ar` → RTL, anything else → LTR), whatever the app locale is.
class BackendInsightText extends StatelessWidget {
  const BackendInsightText(this.text, this.language, {super.key, this.style});

  final String text;

  /// Backend insight language; null follows the ambient direction.
  final String? language;
  final TextStyle? style;

  static TextDirection? directionFor(String? language) {
    if (language == null) return null;
    return language == 'ar' ? TextDirection.rtl : TextDirection.ltr;
  }

  @override
  Widget build(BuildContext context) {
    return Text(
      text,
      textDirection: directionFor(language),
      textAlign: TextAlign.start,
      style: style ?? AppTextStyles.bodyLong,
    );
  }
}
