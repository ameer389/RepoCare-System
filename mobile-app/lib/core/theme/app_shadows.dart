import 'package:flutter/material.dart';

// Shared shadow styles for reusable surface components.
abstract final class AppShadows {
  static const card = [
    BoxShadow(color: Color(0x14000000), blurRadius: 12, offset: Offset(0, 4)),
  ];
}
