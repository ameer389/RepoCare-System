import 'package:flutter/material.dart';

import '../../l10n/app_localizations.dart';
import '../theme/app_colors.dart';
import 'app_empty_state.dart';

/// Error state with a retry action (label: `l10n.retry` unless overridden).
class AppErrorState extends StatelessWidget {
  const AppErrorState({
    required this.title,
    required this.onRetry,
    this.message,
    this.retryLabel,
    this.icon = Icons.error_outline_rounded,
    this.expand = true,
    this.retryKey,
    this.dense = false,
    super.key,
  });

  /// Optional key on the retry button.
  final Key? retryKey;

  final String title;
  final String? message;
  final VoidCallback onRetry;
  final String? retryLabel;
  final IconData icon;

  /// Take the full available width (default), like [AppEmptyState].
  final bool expand;

  /// Compact variant for use inside a card, like [AppEmptyState.dense].
  final bool dense;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AppEmptyState(
      title: title,
      message: message,
      icon: icon,
      iconColor: AppColors.highText,
      iconTint: AppColors.highTint,
      actionLabel: retryLabel ?? l10n.retry,
      actionIcon: Icons.refresh_rounded,
      onAction: onRetry,
      actionKey: retryKey,
      expand: expand,
      dense: dense,
    );
  }
}
