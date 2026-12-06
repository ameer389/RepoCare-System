import 'package:flutter/material.dart';

import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/widgets/app_card.dart';
import '../../../../../core/widgets/app_section_header.dart';

/// A titled block of the profile screens: an [AppSectionHeader] over a white
/// [AppCard] (or over [child] as is, with [card] off).
class ProfileSection extends StatelessWidget {
  const ProfileSection({
    required this.title,
    required this.child,
    this.card = true,
    super.key,
  });

  final String title;
  final Widget child;
  final bool card;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        AppSectionHeader(title: title),
        const SizedBox(height: AppSpacing.sm),
        card ? AppCard(child: child) : child,
      ],
    );
  }
}
