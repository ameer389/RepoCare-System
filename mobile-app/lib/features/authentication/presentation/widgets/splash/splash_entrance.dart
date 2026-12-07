import 'package:flutter/material.dart';

/// Fades and slides the splash content in once (350 ms). Shows it at rest
/// straight away when the platform asks for reduced motion.
class SplashEntrance extends StatefulWidget {
  const SplashEntrance({required this.child, super.key});

  final Widget child;

  static const duration = Duration(milliseconds: 350);

  /// How far (as a fraction of the child's height) the content rises.
  static const double slideOffset = 0.04;

  @override
  State<SplashEntrance> createState() => _SplashEntranceState();
}

class _SplashEntranceState extends State<SplashEntrance>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: SplashEntrance.duration,
  );
  late final Animation<double> _curve = CurvedAnimation(
    parent: _controller,
    curve: Curves.easeOutCubic,
  );
  late final Animation<Offset> _slide = Tween<Offset>(
    begin: const Offset(0, SplashEntrance.slideOffset),
    end: Offset.zero,
  ).animate(_curve);
  bool _started = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    if (MediaQuery.disableAnimationsOf(context)) {
      _controller.value = 1;
    } else {
      _controller.forward();
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return FadeTransition(
      opacity: _curve,
      child: SlideTransition(position: _slide, child: widget.child),
    );
  }
}
