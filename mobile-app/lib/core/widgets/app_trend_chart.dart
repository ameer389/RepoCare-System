import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/material.dart';

import '../theme/app_colors.dart';
import '../theme/app_radius.dart';
import '../theme/app_text_styles.dart';
import '../utils/chart_scale.dart';

/// How an [AppTrendChart] joins its points.
enum AppTrendChartLine {
  /// Solid line with an optional area fill (a confirmed direction).
  solid,

  /// Dashed line, no fill (two points: a direction is implied only).
  dashed,

  /// Dots only (direction undetermined): never a line.
  none,
}

/// One plotted point.
@immutable
class AppTrendChartPoint {
  const AppTrendChartPoint({
    required this.value,
    required this.color,
    this.date,
    this.hollow = false,
  });

  final double value;

  /// Calendar date; used for the horizontal position when every point has
  /// one and they are strictly increasing, otherwise points are spaced
  /// evenly.
  final DateTime? date;

  /// Fill colour of a filled dot, or ring colour of a [hollow] dot.
  final Color color;

  /// Drawn as a ring (card-coloured centre) instead of a filled dot.
  final bool hollow;

  @override
  bool operator ==(Object other) =>
      other is AppTrendChartPoint &&
      other.value == value &&
      other.date == date &&
      other.color == color &&
      other.hollow == hollow;

  @override
  int get hashCode => Object.hash(value, date, color, hollow);
}

/// Where [AppTrendChart] places its points. Pure geometry, exposed for tests.
@immutable
class AppTrendChartGeometry {
  const AppTrendChartGeometry({
    required this.points,
    required this.size,
    this.padding = const EdgeInsets.fromLTRB(12, 10, 12, 10),
  });

  final List<AppTrendChartPoint> points;
  final Size size;

  /// Space kept free around the plotted area (value tags, axis labels).
  final EdgeInsets padding;

  Rect get plotRect => Rect.fromLTRB(
    padding.left,
    padding.top,
    math.max(padding.left, size.width - padding.right),
    math.max(padding.top, size.height - padding.bottom),
  );

  double get minValue => points.map((p) => p.value).reduce(math.min);
  double get maxValue => points.map((p) => p.value).reduce(math.max);

  /// Whether x follows the calendar dates (otherwise even spacing).
  bool get usesDates {
    if (points.length < 2) return false;
    for (var i = 0; i < points.length; i++) {
      final date = points[i].date;
      if (date == null) return false;
      if (i > 0 && !_day(date).isAfter(_day(points[i - 1].date!))) {
        return false;
      }
    }
    return true;
  }

  /// Vertical position of [value] inside [plotRect], in the value window of
  /// [chartValueWindow]: small changes stay small and a flat series sits on
  /// the middle line.
  double yFor(double value) {
    final rect = plotRect;
    return rect.bottom -
        chartValueFraction(value, minValue, maxValue) * rect.height;
  }

  /// Grid line positions: at the highest, middle and lowest data value (one
  /// line for a flat series).
  Set<double> gridLines() => {
    yFor(maxValue),
    yFor((minValue + maxValue) / 2),
    yFor(minValue),
  };

  List<Offset> offsets() {
    if (points.isEmpty) return const [];
    final rect = plotRect;
    if (points.length == 1) {
      return [Offset(rect.center.dx, yFor(points.single.value))];
    }
    final byDate = usesDates;
    final first = byDate ? _day(points.first.date!) : null;
    final daySpan = byDate
        ? _day(points.last.date!).difference(first!).inDays
        : 0;
    return [
      for (var i = 0; i < points.length; i++)
        Offset(
          rect.left +
              rect.width *
                  (byDate
                      ? _day(points[i].date!).difference(first!).inDays /
                            daySpan
                      : i / (points.length - 1)),
          yFor(points[i].value),
        ),
    ];
  }

  /// Index of the point nearest to [dx] horizontally.
  int nearestIndex(double dx) {
    final all = offsets();
    var nearest = 0;
    var best = double.infinity;
    for (var i = 0; i < all.length; i++) {
      final d = (all[i].dx - dx).abs();
      if (d < best) {
        best = d;
        nearest = i;
      }
    }
    return nearest;
  }

  static DateTime _day(DateTime d) => DateTime.utc(d.year, d.month, d.day);
}

/// A larger trend chart: always plotted oldest → newest, left → right (LTR
/// in both languages). Draws soft horizontal grid lines with min / max
/// labels on the side ([showGrid]), small value tags at the first and last
/// points, dots coloured by the caller, and — when [tooltipText] is given —
/// lets the user tap or drag to select a point and see a tooltip.
///
/// Never draws a reference band, a line for a single point or for
/// [AppTrendChartLine.none], or a vertical line.
class AppTrendChart extends StatefulWidget {
  const AppTrendChart({
    required this.points,
    required this.lineColor,
    this.line = AppTrendChartLine.solid,
    this.fill = true,
    this.onDark = false,
    this.height = 110,
    this.showGrid = false,
    this.minLabel,
    this.maxLabel,
    this.firstValueLabel,
    this.lastValueLabel,
    this.tooltipText,
    this.semanticLabel,
    super.key,
  });

  final List<AppTrendChartPoint> points;
  final Color lineColor;
  final AppTrendChartLine line;

  /// Soft area fill under a solid line.
  final bool fill;

  /// Colours for a navy hero card.
  final bool onDark;
  final double height;

  /// Horizontal grid lines at the highest, middle and lowest value.
  final bool showGrid;

  /// Side labels on the lowest / highest grid line (with [showGrid]).
  final String? minLabel;
  final String? maxLabel;

  /// Value tag near the first point (not shown for a single point).
  final String? firstValueLabel;

  /// Value tag near the last point (or the only point).
  final String? lastValueLabel;

  /// Tooltip text of a selected point; null makes the chart non-interactive.
  final String Function(int index)? tooltipText;

  /// What a screen reader announces for the whole chart.
  final String? semanticLabel;

  static const paintKey = ValueKey('app-trend-chart-paint');
  static const firstValueKey = ValueKey('app-trend-chart-first-value');
  static const lastValueKey = ValueKey('app-trend-chart-last-value');
  static const tooltipKey = ValueKey('app-trend-chart-tooltip');
  static const minLabelKey = ValueKey('app-trend-chart-min');
  static const maxLabelKey = ValueKey('app-trend-chart-max');

  /// Space reserved above the plot for the value tags.
  static const double tagSpace = 26;

  /// Width of the side gutter holding the min / max labels.
  static const double axisGutter = 44;

  /// Smallest vertical distance between the max and min labels.
  static const double axisLabelMinGap = 16;

  static const _tooltipDuration = Duration(milliseconds: 150);

  /// Padding around the plot for the given options.
  static EdgeInsets plotPadding({
    required bool hasTags,
    required bool hasAxisLabels,
  }) {
    return EdgeInsets.fromLTRB(
      12,
      hasTags ? tagSpace : 10,
      12 + (hasAxisLabels ? axisGutter : 0),
      10,
    );
  }

  @override
  State<AppTrendChart> createState() => _AppTrendChartState();
}

class _AppTrendChartState extends State<AppTrendChart> {
  int? _selected;

  @override
  void didUpdateWidget(covariant AppTrendChart oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (!_samePoints(oldWidget.points, widget.points)) _selected = null;
  }

  static bool _samePoints(
    List<AppTrendChartPoint> a,
    List<AppTrendChartPoint> b,
  ) {
    if (identical(a, b)) return true;
    if (a.length != b.length) return false;
    for (var i = 0; i < a.length; i++) {
      if (a[i] != b[i]) return false;
    }
    return true;
  }

  bool get _hasAxisLabels =>
      widget.showGrid && (widget.minLabel != null || widget.maxLabel != null);

  @override
  Widget build(BuildContext context) {
    final points = widget.points;
    if (points.isEmpty) return SizedBox(height: widget.height);
    final hasTags =
        widget.lastValueLabel != null ||
        (widget.firstValueLabel != null && points.length > 1);
    final padding = AppTrendChart.plotPadding(
      hasTags: hasTags,
      hasAxisLabels: _hasAxisLabels,
    );
    final reduceMotion = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    final selected = _selected != null && _selected! < points.length
        ? _selected
        : null;

    Widget chart = Directionality(
      textDirection: TextDirection.ltr,
      child: SizedBox(
        height: widget.height,
        child: LayoutBuilder(
          builder: (context, constraints) {
            final size = Size(constraints.maxWidth, widget.height);
            final geometry = AppTrendChartGeometry(
              points: points,
              size: size,
              padding: padding,
            );
            final offsets = geometry.offsets();

            void select(Offset position) {
              setState(() => _selected = geometry.nearestIndex(position.dx));
            }

            return GestureDetector(
              behavior: HitTestBehavior.opaque,
              onTapDown: widget.tooltipText == null
                  ? null
                  : (details) => select(details.localPosition),
              onHorizontalDragStart: widget.tooltipText == null
                  ? null
                  : (details) => select(details.localPosition),
              onHorizontalDragUpdate: widget.tooltipText == null
                  ? null
                  : (details) => select(details.localPosition),
              child: Stack(
                clipBehavior: Clip.none,
                children: [
                  Positioned.fill(
                    child: CustomPaint(
                      key: AppTrendChart.paintKey,
                      painter: AppTrendChartPainter(
                        points: points,
                        padding: padding,
                        lineColor: widget.lineColor,
                        line: widget.line,
                        fill: widget.fill,
                        onDark: widget.onDark,
                        showGrid: widget.showGrid,
                        selected: selected,
                      ),
                    ),
                  ),
                  if (_hasAxisLabels) ...[
                    if (widget.maxLabel != null)
                      _axisLabel(
                        AppTrendChart.maxLabelKey,
                        widget.maxLabel!,
                        geometry.yFor(geometry.maxValue),
                      ),
                    // Only when it does not collide with the max label.
                    if (widget.minLabel != null &&
                        geometry.yFor(geometry.minValue) -
                                geometry.yFor(geometry.maxValue) >=
                            AppTrendChart.axisLabelMinGap)
                      _axisLabel(
                        AppTrendChart.minLabelKey,
                        widget.minLabel!,
                        geometry.yFor(geometry.minValue),
                      ),
                  ],
                  if (points.length > 1 && widget.firstValueLabel != null)
                    Positioned(
                      left: math.max(0, offsets.first.dx - 8),
                      top: _tagTop(offsets.first.dy),
                      child: _ValueTag(
                        key: AppTrendChart.firstValueKey,
                        text: widget.firstValueLabel!,
                        onDark: widget.onDark,
                      ),
                    ),
                  if (widget.lastValueLabel != null)
                    points.length == 1
                        ? Positioned(
                            left: 0,
                            right: 0,
                            top: _tagTop(offsets.last.dy),
                            child: Center(
                              child: _ValueTag(
                                key: AppTrendChart.lastValueKey,
                                text: widget.lastValueLabel!,
                                onDark: widget.onDark,
                              ),
                            ),
                          )
                        : Positioned(
                            right: math.max(
                              0,
                              size.width - offsets.last.dx - 8,
                            ),
                            top: _tagTop(offsets.last.dy),
                            child: _ValueTag(
                              key: AppTrendChart.lastValueKey,
                              text: widget.lastValueLabel!,
                              onDark: widget.onDark,
                            ),
                          ),
                  Positioned.fill(
                    child: IgnorePointer(
                      child: AnimatedSwitcher(
                        duration: reduceMotion
                            ? Duration.zero
                            : AppTrendChart._tooltipDuration,
                        child: selected == null || widget.tooltipText == null
                            ? const SizedBox.shrink()
                            : CustomSingleChildLayout(
                                key: ValueKey('tooltip-$selected'),
                                delegate: _TooltipLayout(offsets[selected]),
                                child: _Tooltip(
                                  text: widget.tooltipText!(selected),
                                ),
                              ),
                      ),
                    ),
                  ),
                ],
              ),
            );
          },
        ),
      ),
    );

    if (widget.semanticLabel != null) {
      chart = Semantics(
        container: true,
        label: widget.semanticLabel,
        child: chart,
      );
    }
    return chart;
  }

  static double _tagTop(double dotY) {
    const tagHeight = 18.0;
    final above = dotY - tagHeight - 6;
    return above >= 0 ? above : dotY + 8;
  }

  Widget _axisLabel(Key key, String text, double y) {
    return Positioned(
      right: 0,
      width: AppTrendChart.axisGutter,
      top: y - 8,
      child: Text(
        text,
        key: key,
        textAlign: TextAlign.right,
        maxLines: 1,
        overflow: TextOverflow.ellipsis,
        style: AppTextStyles.micro.copyWith(
          color: widget.onDark ? AppColors.onDarkMuted : AppColors.textTertiary,
        ),
      ),
    );
  }
}

/// Positions the tooltip above the selected point, centred on it and kept
/// inside the chart; below the point when there is no room above.
class _TooltipLayout extends SingleChildLayoutDelegate {
  const _TooltipLayout(this.anchor);

  final Offset anchor;

  @override
  BoxConstraints getConstraintsForChild(BoxConstraints constraints) =>
      constraints.loosen();

  @override
  Offset getPositionForChild(Size size, Size childSize) {
    final maxX = math.max(0.0, size.width - childSize.width);
    final x = (anchor.dx - childSize.width / 2).clamp(0.0, maxX);
    final above = anchor.dy - childSize.height - 10;
    final y = above >= 0 ? above : anchor.dy + 10;
    return Offset(x, y);
  }

  @override
  bool shouldRelayout(_TooltipLayout oldDelegate) =>
      oldDelegate.anchor != anchor;
}

class _Tooltip extends StatelessWidget {
  const _Tooltip({required this.text});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      liveRegion: true,
      child: Container(
        key: AppTrendChart.tooltipKey,
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
        decoration: BoxDecoration(
          color: AppColors.navy,
          borderRadius: BorderRadius.circular(AppRadius.sm),
        ),
        child: Text(
          text,
          maxLines: 2,
          textAlign: TextAlign.center,
          style: AppTextStyles.caption.copyWith(
            color: AppColors.onDark,
            fontWeight: FontWeight.w500,
          ),
        ),
      ),
    );
  }
}

class _ValueTag extends StatelessWidget {
  const _ValueTag({required this.text, required this.onDark, super.key});

  final String text;
  final bool onDark;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
      decoration: BoxDecoration(
        color: onDark ? AppColors.onDarkGlass : AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.xs * 2),
        border: Border.all(
          color: onDark ? AppColors.onDarkGlassBorder : AppColors.border,
        ),
      ),
      child: Text(
        text,
        maxLines: 1,
        style: AppTextStyles.micro.copyWith(
          fontWeight: FontWeight.w600,
          color: onDark ? AppColors.onDark : AppColors.ink,
        ),
      ),
    );
  }
}

class AppTrendChartPainter extends CustomPainter {
  const AppTrendChartPainter({
    required this.points,
    required this.padding,
    required this.lineColor,
    required this.line,
    required this.fill,
    required this.onDark,
    required this.showGrid,
    this.selected,
  });

  final List<AppTrendChartPoint> points;
  final EdgeInsets padding;
  final Color lineColor;
  final AppTrendChartLine line;
  final bool fill;
  final bool onDark;
  final bool showGrid;
  final int? selected;

  static const double dotRadius = 4.5;
  static const double selectedRadius = 7;

  /// Whether a line (solid or dashed) is drawn for these options.
  bool get drawsLine => points.length >= 2 && line != AppTrendChartLine.none;

  @override
  void paint(Canvas canvas, Size size) {
    if (points.isEmpty || size.isEmpty) return;
    final geometry = AppTrendChartGeometry(
      points: points,
      size: size,
      padding: padding,
    );
    final offsets = geometry.offsets();
    final rect = geometry.plotRect;

    if (showGrid) {
      final grid = Paint()
        ..color = onDark
            ? AppColors.onDark.withValues(alpha: 0.12)
            : AppColors.divider
        ..strokeWidth = 1;
      for (final y in geometry.gridLines()) {
        canvas.drawLine(Offset(rect.left, y), Offset(rect.right, y), grid);
      }
    }

    if (drawsLine) {
      final path = Path()..moveTo(offsets.first.dx, offsets.first.dy);
      for (final p in offsets.skip(1)) {
        path.lineTo(p.dx, p.dy);
      }
      if (line == AppTrendChartLine.solid && fill) {
        final area = Path.from(path)
          ..lineTo(offsets.last.dx, size.height)
          ..lineTo(offsets.first.dx, size.height)
          ..close();
        canvas.drawPath(
          area,
          Paint()
            ..shader = ui.Gradient.linear(
              Offset(0, rect.top),
              Offset(0, size.height),
              [
                lineColor.withValues(alpha: onDark ? 0.3 : 0.22),
                lineColor.withValues(alpha: 0),
              ],
            ),
        );
      }
      final stroke = Paint()
        ..color = lineColor
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.4
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round;
      if (line == AppTrendChartLine.dashed) {
        _drawDashed(canvas, path, stroke);
      } else {
        canvas.drawPath(path, stroke);
      }
    }

    final centre = onDark ? AppColors.navy : AppColors.surface;
    for (var i = 0; i < points.length; i++) {
      final point = points[i];
      final isSelected = i == selected;
      final radius = isSelected ? selectedRadius : dotRadius;
      if (isSelected) {
        canvas.drawCircle(
          offsets[i],
          radius + 5,
          Paint()..color = point.color.withValues(alpha: 0.18),
        );
      }
      if (point.hollow) {
        canvas.drawCircle(offsets[i], radius, Paint()..color = centre);
        canvas.drawCircle(
          offsets[i],
          radius,
          Paint()
            ..color = point.color
            ..style = PaintingStyle.stroke
            ..strokeWidth = 2,
        );
      } else {
        canvas.drawCircle(offsets[i], radius, Paint()..color = point.color);
        canvas.drawCircle(
          offsets[i],
          radius,
          Paint()
            ..color = onDark ? AppColors.onDark : AppColors.surface
            ..style = PaintingStyle.stroke
            ..strokeWidth = 2,
        );
      }
    }
  }

  void _drawDashed(Canvas canvas, Path path, Paint paint) {
    const dash = 4.0;
    const gap = 5.0;
    for (final metric in path.computeMetrics()) {
      var distance = 0.0;
      while (distance < metric.length) {
        final end = math.min(distance + dash, metric.length);
        canvas.drawPath(metric.extractPath(distance, end), paint);
        distance += dash + gap;
      }
    }
  }

  @override
  bool shouldRepaint(AppTrendChartPainter oldDelegate) {
    return oldDelegate.lineColor != lineColor ||
        oldDelegate.line != line ||
        oldDelegate.fill != fill ||
        oldDelegate.onDark != onDark ||
        oldDelegate.showGrid != showGrid ||
        oldDelegate.selected != selected ||
        oldDelegate.padding != padding ||
        !_AppTrendChartState._samePoints(oldDelegate.points, points);
  }
}

/// One entry of a chart legend.
@immutable
class AppChartLegendItem {
  const AppChartLegendItem({
    required this.color,
    required this.label,
    this.hollow = false,
  });

  final Color color;
  final String label;
  final bool hollow;
}

/// A one-line legend of coloured dots under a chart ("● In range ● High").
class AppChartLegend extends StatelessWidget {
  const AppChartLegend({required this.items, this.onDark = false, super.key});

  final List<AppChartLegendItem> items;
  final bool onDark;

  @override
  Widget build(BuildContext context) {
    final textColor = onDark ? AppColors.onDarkMuted : AppColors.textSecondary;
    return Wrap(
      spacing: 14,
      runSpacing: 4,
      children: [
        for (final item in items)
          Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Container(
                width: 8,
                height: 8,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: item.hollow ? null : item.color,
                  border: item.hollow
                      ? Border.all(color: item.color, width: 1.6)
                      : null,
                ),
              ),
              const SizedBox(width: 5),
              Text(
                item.label,
                style: AppTextStyles.micro.copyWith(color: textColor),
              ),
            ],
          ),
      ],
    );
  }
}
