import 'package:flutter/material.dart';

import '../../../../core/theme/app_radius.dart';

/// The RepoCare app icon as a small rounded tile (auth headers, brand row).
class AuthLogo extends StatelessWidget {
  const AuthLogo({this.size = defaultSize, super.key});

  final double size;

  static const double defaultSize = 40;
  static const String asset = 'assets/images/repocare_app_icon.png';

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: ClipRRect(
        borderRadius: BorderRadius.circular(AppRadius.sm),
        child: Image.asset(
          asset,
          width: size,
          height: size,
          fit: BoxFit.contain,
        ),
      ),
    );
  }
}
