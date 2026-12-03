import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/medtronic_models.dart';
import 'medtronic_formatting.dart';

// Readings further apart than this are not joined: the line breaks to show the
// missing data instead of drawing an invented path between two readings.
const Duration glucoseGapThreshold = Duration(minutes: 15);

// Splits chronologically ordered readings into runs without gaps.
List<List<GlucoseReading>> glucoseSegments(List<GlucoseReading> readings) {
  final segments = <List<GlucoseReading>>[];
  for (final reading in readings) {
    final current = segments.isEmpty ? null : segments.last;
    if (current == null ||
        reading.recordedAt.difference(current.last.recordedAt) >
            glucoseGapThreshold) {
      segments.add([reading]);
    } else {
      current.add(reading);
    }
  }
  return segments;
}

// Interactive glucose history: real readings at their real times, the
// 70–180 mg/dL band shaded, gaps left as gaps. Tap or drag to inspect the
// nearest actual reading.
class GlucoseChart extends StatefulWidget {
  const GlucoseChart({required this.history, required this.now, super.key});

  final GlucoseHistory history;
  final DateTime now;

  @override
  State<GlucoseChart> createState() => _GlucoseChartState();
}

class _GlucoseChartState extends State<GlucoseChart> {
  int? _selected;

  @override
  void didUpdateWidget(GlucoseChart oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.history != widget.history) {
      _selected = null;
    }
  }

  void _select(double dx, double width) {
    final history = widget.history;
    if (history.readings.isEmpty || width <= 0) {
      return;
    }
    final geometry = _ChartGeometry(history, width, 1);
    final time = geometry.timeAt(dx);
    var best = 0;
    var bestDistance = double.infinity;
    for (var i = 0; i < history.readings.length; i++) {
      final distance =
          (history.readings[i].recordedAt.difference(time).inSeconds)
              .abs()
              .toDouble();
      if (distance < bestDistance) {
        bestDistance = distance;
        best = i;
      }
    }
    setState(() => _selected = best);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = l10n.localeName;
    final history = widget.history;
    final selected = _selected == null ? null : history.readings[_selected!];
    final textTheme = Theme.of(context).textTheme;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        SizedBox(
          height: 22,
          child: selected == null
              ? null
              : Text(
                  l10n.medtronicChartPointSemantics(
                    l10n.medtronicValueMgDl(formatMgDl(selected.value, locale)),
                    formatReadingTime(selected.recordedAt, widget.now, locale),
                  ),
                  key: const ValueKey('glucose-chart-selection'),
                  textAlign: TextAlign.center,
                  style: textTheme.labelLarge?.copyWith(
                    color: AppColors.textPrimary,
                    fontWeight: FontWeight.w700,
                  ),
                ),
        ),
        Semantics(
          label: l10n.medtronicChartSemantics(
            history.readings.length,
            formatReadingTime(history.from, widget.now, locale),
            formatReadingTime(history.to, widget.now, locale),
          ),
          child: ExcludeSemantics(
            // Time runs left to right in both languages.
            child: Directionality(
              textDirection: TextDirection.ltr,
              child: LayoutBuilder(
                builder: (context, constraints) {
                  final width = constraints.maxWidth;
                  return GestureDetector(
                    key: const ValueKey('glucose-chart'),
                    behavior: HitTestBehavior.opaque,
                    onTapDown: (details) =>
                        _select(details.localPosition.dx, width),
                    onHorizontalDragUpdate: (details) =>
                        _select(details.localPosition.dx, width),
                    child: CustomPaint(
                      size: Size(width, 200),
                      painter: _GlucoseChartPainter(
                        history: history,
                        selected: _selected,
                        localeName: locale,
                        labelStyle: (textTheme.labelSmall ?? const TextStyle())
                            .copyWith(
                              color: AppColors.textSecondary,
                              fontSize: 11,
                            ),
                      ),
                    ),
                  );
                },
              ),
            ),
          ),
        ),
      ],
    );
  }
}

// Maps times and mg/dL values to pixels inside the plot area.
class _ChartGeometry {
  _ChartGeometry(this.history, double width, double height)
    : plot = Rect.fromLTRB(
        _leftAxis,
        8,
        math.max(_leftAxis + 1, width - 8),
        math.max(9, height - _bottomAxis),
      ) {
    final values = history.readings.map((r) => r.value);
    final dataMin = values.isEmpty ? 70.0 : values.reduce(math.min);
    final dataMax = values.isEmpty ? 180.0 : values.reduce(math.max);
    // Always shows the 70–180 band; widens to fit every real value.
    minValue = (math.min(50.0, dataMin - 10) / 10).floor() * 10.0;
    maxValue = (math.max(250.0, dataMax + 10) / 50).ceil() * 50.0;
  }

  static const double _leftAxis = 36;
  static const double _bottomAxis = 22;

  final GlucoseHistory history;
  final Rect plot;
  late final double minValue;
  late final double maxValue;

  double x(DateTime time) {
    final span = history.to.difference(history.from).inMilliseconds;
    final offset = time.difference(history.from).inMilliseconds;
    return plot.left + plot.width * (offset / span).clamp(0.0, 1.0);
  }

  double y(double value) {
    final ratio = (value - minValue) / (maxValue - minValue);
    return plot.bottom - plot.height * ratio.clamp(0.0, 1.0);
  }

  DateTime timeAt(double dx) {
    final ratio = ((dx - plot.left) / plot.width).clamp(0.0, 1.0);
    final span = history.to.difference(history.from).inMilliseconds;
    return history.from.add(Duration(milliseconds: (span * ratio).round()));
  }
}

class _GlucoseChartPainter extends CustomPainter {
  _GlucoseChartPainter({
    required this.history,
    required this.selected,
    required this.localeName,
    required this.labelStyle,
  });

  final GlucoseHistory history;
  final int? selected;
  final String localeName;
  final TextStyle labelStyle;

  @override
  void paint(Canvas canvas, Size size) {
    final g = _ChartGeometry(history, size.width, size.height);
    final plot = g.plot;
    final low = history.statistics.rangeLowMgDl.toDouble();
    final high = history.statistics.rangeHighMgDl.toDouble();

    // Target range band.
    canvas.drawRect(
      Rect.fromLTRB(plot.left, g.y(high), plot.right, g.y(low)),
      Paint()..color = const Color(0xFF14B8A6).withValues(alpha: 0.10),
    );
    final grid = Paint()
      ..color = const Color(0xFFE2E8F0)
      ..strokeWidth = 1;
    for (final value in {g.minValue, low, high, g.maxValue}) {
      canvas.drawLine(
        Offset(plot.left, g.y(value)),
        Offset(plot.right, g.y(value)),
        grid,
      );
      _label(
        canvas,
        formatMgDl(value, localeName),
        Offset(0, g.y(value) - 7),
        32,
        TextAlign.right,
      );
    }

    // Time axis: four evenly spaced local times across the window.
    for (var i = 0; i <= 3; i++) {
      final time = history.from.add(
        Duration(
          milliseconds:
              history.to.difference(history.from).inMilliseconds * i ~/ 3,
        ),
      );
      final dx = g.x(time);
      canvas.drawLine(
        Offset(dx, plot.bottom),
        Offset(dx, plot.bottom + 3),
        grid,
      );
      final align = i == 0
          ? TextAlign.left
          : i == 3
          ? TextAlign.right
          : TextAlign.center;
      final left = i == 0
          ? dx
          : i == 3
          ? dx - 70
          : dx - 35;
      _label(
        canvas,
        formatAxisTime(time, localeName),
        Offset(left, plot.bottom + 5),
        70,
        align,
      );
    }

    // Real readings only; a gap breaks the line.
    final line = Paint()
      ..color = AppColors.primary
      ..strokeWidth = 2.2
      ..style = PaintingStyle.stroke
      ..strokeJoin = StrokeJoin.round
      ..strokeCap = StrokeCap.round;
    final dot = Paint()..color = AppColors.primary;
    for (final segment in glucoseSegments(history.readings)) {
      if (segment.length == 1) {
        canvas.drawCircle(
          Offset(g.x(segment.first.recordedAt), g.y(segment.first.value)),
          2.8,
          dot,
        );
        continue;
      }
      final path = Path()
        ..moveTo(g.x(segment.first.recordedAt), g.y(segment.first.value));
      for (final reading in segment.skip(1)) {
        path.lineTo(g.x(reading.recordedAt), g.y(reading.value));
      }
      canvas.drawPath(path, line);
    }

    final index = selected;
    if (index != null && index < history.readings.length) {
      final reading = history.readings[index];
      final point = Offset(g.x(reading.recordedAt), g.y(reading.value));
      canvas.drawLine(
        Offset(point.dx, plot.top),
        Offset(point.dx, plot.bottom),
        Paint()..color = AppColors.textSecondary.withValues(alpha: 0.35),
      );
      canvas.drawCircle(point, 5, Paint()..color = Colors.white);
      canvas.drawCircle(point, 4, dot);
    }
  }

  void _label(
    Canvas canvas,
    String text,
    Offset at,
    double width,
    TextAlign align,
  ) {
    final painter = TextPainter(
      text: TextSpan(text: text, style: labelStyle),
      textAlign: align,
      textDirection: TextDirection.ltr,
      maxLines: 1,
    )..layout(minWidth: width, maxWidth: width);
    painter.paint(canvas, at);
  }

  @override
  bool shouldRepaint(_GlucoseChartPainter old) =>
      old.history != history ||
      old.selected != selected ||
      old.localeName != localeName;
}
