import 'dart:math' as math;
import 'package:flutter/material.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/trends_response.dart';
import 'trend_display_format.dart';

class TrendChart extends StatefulWidget {
  const TrendChart({
    required this.trend,
    this.detailed = false,
    this.color = AppColors.blue,
    super.key,
  });
  final Trend trend;
  final bool detailed;
  final Color color;
  @override
  State<TrendChart> createState() => _TrendChartState();
}

class _TrendChartState extends State<TrendChart> {
  int? selected;
  TrendPoint? _selectedPoint;

  @override
  void didUpdateWidget(covariant TrendChart oldWidget) {
    super.didUpdateWidget(oldWidget);
    final index = selected;
    final points = widget.trend.points;
    if (!identical(oldWidget.trend, widget.trend) ||
        !identical(oldWidget.trend.points, points) ||
        (index != null &&
            (index < 0 ||
                index >= points.length ||
                !identical(_selectedPoint, points[index])))) {
      selected = null;
      _selectedPoint = null;
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final points = widget.trend.points;
    if (points.length < 2) return Text(l10n.trendChartUnavailable);
    final selectedIndex = selected;
    final selectedPoint =
        selectedIndex != null &&
            selectedIndex >= 0 &&
            selectedIndex < points.length &&
            identical(_selectedPoint, points[selectedIndex])
        ? points[selectedIndex]
        : null;
    final height = widget.detailed ? 250.0 : 56.0;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        SizedBox(
          height: height,
          child: LayoutBuilder(
            builder: (context, constraints) => GestureDetector(
              behavior: HitTestBehavior.opaque,
              onTapDown: widget.detailed
                  ? (details) {
                      final scale = _ChartScale(
                        points,
                        constraints.maxWidth,
                        height,
                      );
                      var nearest = 0;
                      var distance = double.infinity;
                      for (var i = 0; i < points.length; i++) {
                        final point = scale.offset(i);
                        final d =
                            (point - details.localPosition).distanceSquared;
                        if (d < distance) {
                          distance = d;
                          nearest = i;
                        }
                      }
                      setState(() {
                        selected = nearest;
                        _selectedPoint = points[nearest];
                      });
                    }
                  : null,
              child: CustomPaint(
                size: Size(constraints.maxWidth, height),
                painter: _TrendPainter(
                  points: points,
                  color: widget.color,
                  selected: selectedPoint == null ? null : selectedIndex,
                  detailed: widget.detailed,
                ),
              ),
            ),
          ),
        ),
        if (widget.detailed) ...[
          const SizedBox(height: 8),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12),
            child: points.first.recordedDate == points.last.recordedDate
                ? Center(
                    child: Text(
                      trendDate(points.first.recordedDate, l10n.localeName),
                      textDirection: TextDirection.ltr,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: Theme.of(context).textTheme.labelSmall,
                    ),
                  )
                : Directionality(
                    textDirection: TextDirection.ltr,
                    child: Row(
                      children: [
                        Expanded(
                          child: Text(
                            trendDate(
                              points.first.recordedDate,
                              l10n.localeName,
                            ),
                            key: const ValueKey('trend-first-date'),
                            textDirection: TextDirection.ltr,
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                            style: Theme.of(context).textTheme.labelSmall,
                          ),
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: Text(
                            trendDate(
                              points.last.recordedDate,
                              l10n.localeName,
                            ),
                            key: const ValueKey('trend-last-date'),
                            textDirection: TextDirection.ltr,
                            textAlign: TextAlign.right,
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                            style: Theme.of(context).textTheme.labelSmall,
                          ),
                        ),
                      ],
                    ),
                  ),
          ),
          if (selectedPoint != null) ...[
            const SizedBox(height: 12),
            Semantics(
              liveRegion: true,
              child: Container(
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: widget.color.withValues(alpha: .09),
                  borderRadius: BorderRadius.circular(AppRadius.md),
                ),
                child: Wrap(
                  textDirection: TextDirection.ltr,
                  spacing: 8,
                  runSpacing: 2,
                  children: [
                    Text(
                      trendDate(selectedPoint.recordedDate, l10n.localeName),
                      textDirection: TextDirection.ltr,
                    ),
                    Text(
                      '• ${trendValueWithUnit(selectedPoint.value, selectedPoint.unit, l10n.localeName)}',
                      textDirection: TextDirection.ltr,
                      style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ],
        ],
      ],
    );
  }
}

class _ChartScale {
  _ChartScale(this.points, this.width, this.height) {
    final values = points.map((p) => p.value).toList();
    minValue = values.reduce(math.min);
    maxValue = values.reduce(math.max);
    final span = maxValue - minValue;
    padding = span == 0 ? math.max(minValue.abs() * .05, 1) : span * .18;
    firstDay = _calendarDay(points.first.recordedDate);
    lastDay = _calendarDay(points.last.recordedDate);
  }
  final List<TrendPoint> points;
  final double width, height;
  late final double minValue, maxValue, padding;
  late final int firstDay, lastDay;
  Offset offset(int index) {
    final daySpan = lastDay - firstDay;
    final xFraction = daySpan == 0
        ? .5
        : (_calendarDay(points[index].recordedDate) - firstDay) / daySpan;
    final range = maxValue - minValue + padding * 2;
    final yFraction = (points[index].value - minValue + padding) / range;
    return Offset(
      12 + xFraction * (width - 24),
      8 + (1 - yFraction) * (height - 16),
    );
  }

  int _calendarDay(DateTime value) =>
      DateTime.utc(value.year, value.month, value.day).millisecondsSinceEpoch;
}

class _TrendPainter extends CustomPainter {
  const _TrendPainter({
    required this.points,
    required this.color,
    required this.selected,
    required this.detailed,
  });
  final List<TrendPoint> points;
  final Color color;
  final int? selected;
  final bool detailed;

  @override
  void paint(Canvas canvas, Size size) {
    if (points.length < 2 || size.width <= 24 || size.height <= 16) return;
    final scale = _ChartScale(points, size.width, size.height);
    final offsets = [for (var i = 0; i < points.length; i++) scale.offset(i)];
    final path = Path()..moveTo(offsets.first.dx, offsets.first.dy);
    for (final point in offsets.skip(1)) {
      path.lineTo(point.dx, point.dy);
    }
    final fill = Path.from(path)
      ..lineTo(offsets.last.dx, size.height - 4)
      ..lineTo(offsets.first.dx, size.height - 4)
      ..close();
    canvas.drawPath(fill, Paint()..color = color.withValues(alpha: .11));
    canvas.drawPath(
      path,
      Paint()
        ..color = color
        ..style = PaintingStyle.stroke
        ..strokeWidth = detailed ? 2.5 : 2
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round,
    );
    if (detailed) {
      for (var i = 0; i < offsets.length; i++) {
        canvas.drawCircle(
          offsets[i],
          selected == i ? 6 : 3,
          Paint()..color = color,
        );
        canvas.drawCircle(
          offsets[i],
          selected == i ? 3 : 1.5,
          Paint()..color = Colors.white,
        );
      }
    }
  }

  @override
  bool shouldRepaint(covariant _TrendPainter old) =>
      old.points != points ||
      old.color != color ||
      old.selected != selected ||
      old.detailed != detailed;
}
