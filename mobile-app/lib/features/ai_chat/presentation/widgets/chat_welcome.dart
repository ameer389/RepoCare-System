import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_gradients.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../chat_presentation.dart';
import 'ai_identity.dart';

/// The new-chat screen: AI orb, greeting, capability pills and the 2×2
/// "Try asking" grid.
class ChatWelcome extends StatelessWidget {
  const ChatWelcome({
    required this.firstName,
    required this.suggestions,
    required this.onSuggestion,
    super.key,
  });

  /// Null greets without a name.
  final String? firstName;
  final List<ChatSuggestion> suggestions;
  final ValueChanged<ChatSuggestion> onSuggestion;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final name = firstName;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const Center(child: AiOrb()),
        const SizedBox(height: 12),
        Semantics(
          header: true,
          child: Text(
            name == null
                ? l10n.chatGreetingNoName
                : l10n.chatGreeting(bidiIsolate(name)),
            key: const ValueKey('chat-greeting'),
            textAlign: TextAlign.center,
            style: AppTextStyles.headlineMedium,
          ),
        ),
        const SizedBox(height: 12),
        Wrap(
          alignment: WrapAlignment.center,
          spacing: 6,
          runSpacing: 6,
          children: [
            _CapabilityPill(
              icon: Icons.description_outlined,
              label: l10n.chatCapabilityReports,
            ),
            _CapabilityPill(
              icon: Icons.monitor_heart_outlined,
              label: l10n.chatCapabilityReadings,
            ),
            _CapabilityPill(
              icon: Icons.verified_user_outlined,
              label: l10n.chatCapabilitySources,
            ),
          ],
        ),
        const SizedBox(height: 18),
        Text(
          l10n.chatSuggested,
          key: const ValueKey('chat-suggestions-title'),
          style: AppTextStyles.label.copyWith(color: AppColors.textSecondary),
        ),
        const SizedBox(height: AppSpacing.sm),
        for (var row = 0; row * 2 < suggestions.length; row++) ...[
          if (row > 0) const SizedBox(height: 10),
          IntrinsicHeight(
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                for (var col = 0; col < 2; col++) ...[
                  if (col > 0) const SizedBox(width: 10),
                  Expanded(
                    child: row * 2 + col < suggestions.length
                        ? _SuggestionCard(
                            key: ValueKey('chat-suggestion-${row * 2 + col}'),
                            suggestion: suggestions[row * 2 + col],
                            onTap: () =>
                                onSuggestion(suggestions[row * 2 + col]),
                          )
                        : const SizedBox.shrink(),
                  ),
                ],
              ],
            ),
          ),
        ],
      ],
    );
  }
}

/// Static, non-interactive "what I can use" pill.
class _CapabilityPill extends StatelessWidget {
  const _CapabilityPill({required this.icon, required this.label});

  final IconData icon;
  final String label;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.pill),
        border: Border.all(color: AppColors.brandOutline),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 13, color: AppColors.brandDark),
          const SizedBox(width: 5),
          Text(
            label,
            style: AppTextStyles.caption.copyWith(color: AppColors.brandDark),
          ),
        ],
      ),
    );
  }
}

/// A suggestion card: tinted wash, white icon tile and chevron, the
/// question (max 2 lines) and a hint from the user's data.
class _SuggestionCard extends StatelessWidget {
  const _SuggestionCard({
    required this.suggestion,
    required this.onTap,
    super.key,
  });

  final ChatSuggestion suggestion;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(AppRadius.lg);
    return Semantics(
      button: true,
      label: '${suggestion.question}, ${suggestion.hint}',
      excludeSemantics: true,
      onTap: onTap,
      child: DecoratedBox(
        decoration: BoxDecoration(
          borderRadius: radius,
          boxShadow: AppShadows.card,
        ),
        child: Material(
          type: MaterialType.transparency,
          child: Ink(
            decoration: BoxDecoration(
              gradient: AppGradients.tintedCard(suggestion.tint),
              borderRadius: radius,
              border: Border.all(color: suggestion.border),
            ),
            child: InkWell(
              onTap: onTap,
              borderRadius: radius,
              child: Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: 13,
                  vertical: 10,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        AppIconTile(
                          icon: suggestion.icon,
                          color: suggestion.color,
                          tint: AppColors.surface,
                          size: 34,
                          iconSize: 18,
                          shadow: AppShadows.tile,
                        ),
                        const Spacer(),
                        Container(
                          width: 24,
                          height: 24,
                          decoration: BoxDecoration(
                            shape: BoxShape.circle,
                            color: AppColors.surface.withValues(alpha: 0.8),
                          ),
                          alignment: Alignment.center,
                          // Mirrored in RTL: points toward the end edge.
                          child: Icon(
                            Icons.chevron_right_rounded,
                            size: 16,
                            color: suggestion.color,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 6),
                    Text(
                      suggestion.question,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: AppTextStyles.body.copyWith(
                        fontWeight: FontWeight.w600,
                        height: 1.45,
                      ),
                    ),
                    const Spacer(),
                    const SizedBox(height: 6),
                    Text(
                      suggestion.hint,
                      key: const ValueKey('chat-suggestion-hint'),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: AppTextStyles.micro,
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
