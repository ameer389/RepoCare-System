import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_shadows.dart';

/// Rounded-square tinted icon container.
class AppIconTile extends StatelessWidget {
  const AppIconTile({
    required this.icon,
    this.color = AppColors.brand,
    this.tint = AppColors.brandTint,
    this.size = 44,
    this.iconSize,
    this.radius,
    this.shadow,
    super.key,
  });

  final IconData icon;
  final Color color;
  final Color tint;

  /// 40–44 in the mockups.
  final double size;
  final double? iconSize;

  /// Defaults to 12 for ≤40 tiles, 14 otherwise.
  final double? radius;

  /// Optional lift, e.g. [AppShadows.tile] for a white tile on a tinted card.
  final List<BoxShadow>? shadow;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        color: tint,
        borderRadius: BorderRadius.circular(radius ?? (size <= 40 ? 12 : 14)),
        boxShadow: shadow,
      ),
      alignment: Alignment.center,
      child: Icon(icon, color: color, size: iconSize ?? size * 0.5),
    );
  }
}
