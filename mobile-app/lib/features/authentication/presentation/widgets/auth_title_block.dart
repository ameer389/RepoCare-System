import 'package:flutter/material.dart';

import '../../../../core/theme/app_text_styles.dart';

/// Large screen title (Alexandria 28/600) with its subtitle line.
class AuthTitleBlock extends StatelessWidget {
  const AuthTitleBlock({
    required this.title,
    required this.subtitle,
    super.key,
  });

  final String title;
  final String subtitle;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        Semantics(
          header: true,
          child: Text(title, style: AppTextStyles.display),
        ),
        const SizedBox(height: 6),
        Text(subtitle, style: AppTextStyles.bodySecondary),
      ],
    );
  }
}
