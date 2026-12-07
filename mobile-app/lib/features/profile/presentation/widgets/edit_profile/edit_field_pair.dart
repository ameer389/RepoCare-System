import 'package:flutter/material.dart';

import '../../../../../core/theme/app_spacing.dart';

/// Two form fields side by side, stacked on narrow screens.
class EditFieldPair extends StatelessWidget {
  const EditFieldPair({required this.first, required this.second, super.key});

  final Widget first;
  final Widget second;

  /// Below this width the fields are stacked.
  static const double stackBelowWidth = 300;

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(
      builder: (context, constraints) {
        if (constraints.maxWidth < stackBelowWidth) {
          return Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              first,
              const SizedBox(height: AppSpacing.md),
              second,
            ],
          );
        }

        return Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Expanded(child: first),
            const SizedBox(width: AppSpacing.sm),
            Expanded(child: second),
          ],
        );
      },
    );
  }
}
