/// Shared spacing scale used to keep layouts consistent.
abstract final class AppSpacing {
  static const double xs = 4;
  static const double sm = 8;
  static const double md = 16;
  static const double lg = 24;
  static const double xl = 32;

  /// Horizontal padding of scrollable screens.
  static const double screenPadding = 18;

  /// Default inner padding of cards.
  static const double cardPadding = 16;

  /// Vertical gap between sections on a screen.
  static const double sectionGap = 16;

  // Floating bottom navigation geometry.
  static const double navBarHeight = 70;
  static const double navHorizontalInset = 16;
  static const double navBottomInset = 22;

  /// How far the centre Ask button rises above the bar.
  static const double navAskLift = 13;

  /// Bottom padding scrollable screens need so content is never hidden behind
  /// the floating navigation (bar + its bottom inset + breathing room).
  /// Add `MediaQuery.paddingOf(context).bottom` when the scroll view is not
  /// already inside a `SafeArea`.
  static const double navClearance = navBottomInset + navBarHeight + 32;
}
