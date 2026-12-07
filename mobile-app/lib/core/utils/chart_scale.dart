import 'dart:math' as math;

/// The value window a chart's vertical axis spans for data from [min] to
/// [max], so small changes are not drawn as dramatic ones.
///
/// The window is centred on the data and at least
/// `max(actual range × 1.4, 10% of the largest absolute value)` wide:
/// `12.3 → 12` spans 1.23 (a gentle slope, not a cliff), while
/// `10.9 → 15` keeps a clear rise. A flat series sits on the middle line.
/// Returns `low == high` only when every value is zero (or not finite).
({double low, double high}) chartValueWindow(double min, double max) {
  if (!min.isFinite || !max.isFinite) return (low: 0, high: 0);
  final range = max - min;
  final largest = math.max(min.abs(), max.abs());
  final span = math.max(range * 1.4, largest * 0.1);
  final mid = (min + max) / 2;
  return (low: mid - span / 2, high: mid + span / 2);
}

/// Position of [value] in the window of [min]..[max] as a fraction from the
/// bottom (0) to the top (1); 0.5 when the window is empty.
double chartValueFraction(double value, double min, double max) {
  final window = chartValueWindow(min, max);
  final span = window.high - window.low;
  if (span <= 0 || !value.isFinite) return 0.5;
  return (value - window.low) / span;
}
