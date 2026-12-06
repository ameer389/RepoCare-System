import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_gradients.dart';
import '../../../../core/theme/app_shadows.dart';

/// The AI sparkle, the same icon as the raised Ask button.
const IconData aiSparkleIcon = Icons.auto_awesome;

/// Round AI badge: the Ask gradient with a white sparkle. 38 in the chat
/// header (with a soft brand shadow), 28 next to an assistant message.
class AiBadge extends StatelessWidget {
  const AiBadge({this.size = 28, this.shadow = false, super.key});

  final double size;

  /// Soft brand glow under the badge ([AppShadows.logo]).
  final bool shadow;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: Container(
        width: size,
        height: size,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          gradient: AppGradients.askButton,
          boxShadow: shadow ? AppShadows.logo : null,
        ),
        alignment: Alignment.center,
        child: Icon(aiSparkleIcon, color: AppColors.onDark, size: size * 0.5),
      ),
    );
  }
}

/// The large AI orb of the empty chat: a 72 gradient circle with the sparkle,
/// an inner top highlight and a glow, inside two faint brand rings (96 and
/// 116) that slowly "breathe". The rings stay still with reduced motion.
class AiOrb extends StatefulWidget {
  const AiOrb({super.key});

  static const double orbSize = 72;
  static const double innerRingSize = 96;
  static const double outerRingSize = 116;
  static const breathDuration = Duration(milliseconds: 2800);

  @override
  State<AiOrb> createState() => _AiOrbState();
}

class _AiOrbState extends State<AiOrb> with SingleTickerProviderStateMixin {
  late final AnimationController _breath = AnimationController(
    vsync: this,
    duration: AiOrb.breathDuration,
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final reduceMotion = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    if (reduceMotion) {
      _breath
        ..stop()
        ..value = 0;
    } else if (!_breath.isAnimating) {
      _breath.repeat(reverse: true);
    }
  }

  @override
  void dispose() {
    _breath.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final breath = CurvedAnimation(parent: _breath, curve: Curves.easeInOut);
    Widget ring(double size, double alpha, {Color? fill, double grow = 0.04}) {
      return AnimatedBuilder(
        animation: breath,
        builder: (context, child) => Transform.scale(
          scale: 1 + grow * breath.value,
          child: Opacity(opacity: 1 - 0.35 * breath.value, child: child),
        ),
        child: Container(
          width: size,
          height: size,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: fill,
            border: Border.all(color: AppColors.brand.withValues(alpha: alpha)),
          ),
        ),
      );
    }

    return ExcludeSemantics(
      child: SizedBox.square(
        key: const ValueKey('chat-ai-orb'),
        dimension: AiOrb.outerRingSize,
        child: Stack(
          alignment: Alignment.center,
          children: [
            ring(AiOrb.outerRingSize, 0.12, grow: 0.05),
            ring(
              AiOrb.innerRingSize,
              0.2,
              fill: AppColors.surface.withValues(alpha: 0.4),
            ),
            Container(
              width: AiOrb.orbSize,
              height: AiOrb.orbSize,
              decoration: const BoxDecoration(
                shape: BoxShape.circle,
                gradient: AppGradients.askButton,
                boxShadow: AppShadows.askButton,
              ),
              // Inner highlight along the top edge (CSS inset 0 1px 0 white).
              foregroundDecoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: LinearGradient(
                  begin: Alignment.topCenter,
                  end: Alignment.bottomCenter,
                  colors: [
                    AppColors.surface.withValues(alpha: 0.28),
                    AppColors.surface.withValues(alpha: 0),
                  ],
                  stops: const [0, 0.3],
                ),
              ),
              alignment: Alignment.center,
              child: const Icon(
                aiSparkleIcon,
                color: AppColors.onDark,
                size: AiOrb.orbSize * 0.53,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
