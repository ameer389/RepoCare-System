import 'package:flutter/material.dart';

import '../theme/app_colors.dart';

enum _SkeletonShape { box, line, circle }

/// Pulsing loading placeholder (opacity pulse, no extra package).
///
/// The pulse stops when animations are disabled (accessibility setting).
class AppSkeleton extends StatefulWidget {
  /// Rectangular block (cards, images).
  const AppSkeleton.box({
    required this.width,
    required this.height,
    this.radius = 16,
    this.color,
    super.key,
  }) : _shape = _SkeletonShape.box;

  /// A text line. Width defaults to the available width. Pass [color] (e.g.
  /// [AppColors.onDarkSkeleton]) for a line on a navy hero card.
  const AppSkeleton.line({this.width, this.height = 12, this.color, super.key})
    : radius = 6,
      _shape = _SkeletonShape.line;

  /// Avatar / ring placeholder.
  const AppSkeleton.circle({required double size, super.key})
    : width = size,
      height = size,
      radius = size / 2,
      color = null,
      _shape = _SkeletonShape.circle;

  final double? width;
  final double height;
  final double radius;

  /// Fill colour; defaults to [AppColors.segmentedTrack]. Pass e.g.
  /// [AppColors.navy] for a placeholder standing in for a hero card.
  final Color? color;
  final _SkeletonShape _shape;

  static const pulseDuration = Duration(milliseconds: 900);

  @override
  State<AppSkeleton> createState() => _AppSkeletonState();
}

class _AppSkeletonState extends State<AppSkeleton>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: AppSkeleton.pulseDuration,
    lowerBound: 0.45,
    upperBound: 1,
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final reduceMotion = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    if (reduceMotion) {
      _controller
        ..stop()
        ..value = 1;
    } else if (!_controller.isAnimating) {
      _controller.repeat(reverse: true);
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: FadeTransition(
        opacity: _controller,
        child: Container(
          width: widget.width ?? double.infinity,
          height: widget.height,
          decoration: BoxDecoration(
            color: widget.color ?? AppColors.segmentedTrack,
            shape: widget._shape == _SkeletonShape.circle
                ? BoxShape.circle
                : BoxShape.rectangle,
            borderRadius: widget._shape == _SkeletonShape.circle
                ? null
                : BorderRadius.circular(widget.radius),
          ),
        ),
      ),
    );
  }
}
