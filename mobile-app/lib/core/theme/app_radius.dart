/// Shared corner radius values for cards, fields, and buttons.
abstract final class AppRadius {
  /// Tiny marks such as chart legend squares.
  static const double xs = 3;

  /// Small tiles, chips, inner pills.
  static const double sm = 12;

  /// Buttons, inputs, segmented tracks.
  static const double md = 16;

  /// Chat message bubbles.
  static const double bubble = 20;

  /// The one tighter corner of a chat bubble, on the speaker's side.
  static const double bubbleTail = 6;

  /// Small cards laid out in a grid (e.g. detected foods).
  static const double tileCard = 20;

  /// Standard white cards.
  static const double lg = 22;

  /// Summary cards, dialogs, bottom sheets, the bottom navigation bar.
  static const double xl = 26;

  /// The navy hero "moment" card.
  static const double hero = 30;

  /// Fully rounded pills.
  static const double pill = 999;
}
