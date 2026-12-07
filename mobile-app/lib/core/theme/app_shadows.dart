import 'package:flutter/material.dart';

/// Shared shadow styles for reusable surface components.
abstract final class AppShadows {
  /// Very subtle; white cards rely mainly on the `AppColors.border` outline.
  static const card = [
    BoxShadow(color: Color(0x0A0A1628), blurRadius: 2, offset: Offset(0, 1)),
    BoxShadow(color: Color(0x0A0A1628), blurRadius: 24, offset: Offset(0, 8)),
  ];

  /// Floating surfaces such as the bottom navigation bar.
  static const elevated = [
    BoxShadow(color: Color(0x1A0A1628), blurRadius: 34, offset: Offset(0, 14)),
  ];

  /// Navy hero cards.
  static const hero = [
    BoxShadow(color: Color(0x470B4FA3), blurRadius: 36, offset: Offset(0, 16)),
  ];

  /// Soft brand glow under the app logo tile.
  static const logo = [
    BoxShadow(color: Color(0x470B4FA3), blurRadius: 14, offset: Offset(0, 6)),
  ];

  /// The raised Ask button in the bottom navigation.
  static const askButton = [
    BoxShadow(color: Color(0x660B4FA3), blurRadius: 24, offset: Offset(0, 10)),
  ];

  /// The user's chat bubble (brand gradient).
  static const userBubble = [
    BoxShadow(color: Color(0x330B4FA3), blurRadius: 16, offset: Offset(0, 6)),
  ];

  /// Small white icon tiles sitting on a tinted card.
  static const tile = [
    BoxShadow(color: Color(0x140A1628), blurRadius: 8, offset: Offset(0, 3)),
  ];

  /// [elevated] plus a 4px brand focus ring (brand at 8%), for a focused
  /// floating input such as the chat composer.
  static const elevatedFocused = [
    ...elevated,
    BoxShadow(color: Color(0x141E6FE0), spreadRadius: 4),
  ];

  /// Outer ring of the active Ask button (`0 0 0 6px` brand at 14%).
  static const askActiveRing = BoxShadow(
    color: Color(0x241E6FE0),
    spreadRadius: 6,
  );

  /// Selected pill inside a segmented control.
  static const segment = [
    BoxShadow(color: Color(0x140A1628), blurRadius: 3, offset: Offset(0, 1)),
  ];
}
