import 'dart:ui' as ui;

import 'package:flutter/widgets.dart';

/// Updated by MaterialApp's builder from the locale Flutter actually chose.
/// Before the first build, use the same supported-locale resolution as Flutter.
class EffectiveAppLocale {
  static Locale? _builtLocale;

  static Locale get current =>
      _builtLocale ??
      basicLocaleListResolution(
        ui.PlatformDispatcher.instance.locales,
        const [Locale('en'), Locale('ar')],
      );

  static void setFromContext(BuildContext context) {
    _builtLocale = Localizations.localeOf(context);
  }
}
