import 'package:flutter/material.dart';
import 'package:flutter/semantics.dart';

import '../theme/app_colors.dart';
import '../theme/app_shadows.dart';
import '../theme/app_text_styles.dart';

/// Segmented tab switcher: grey track, selected segment as a white pill.
/// Exposed to assistive tech as a tab bar with selectable tabs.
class AppSegmentedTabs extends StatelessWidget {
  const AppSegmentedTabs({
    required this.labels,
    required this.selectedIndex,
    required this.onChanged,
    this.segmentKeys,
    this.enabled = true,
    super.key,
  }) : assert(
         segmentKeys == null || segmentKeys.length == labels.length,
         'one key per label',
       );

  final List<String> labels;
  final int selectedIndex;
  final ValueChanged<int> onChanged;

  /// Optional key per segment (flows and tests find a segment by key);
  /// defaults to `app-segment-<index>`.
  final List<Key>? segmentKeys;

  /// While false (e.g. the selected period is still loading) taps are
  /// ignored; the selection stays visible.
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      role: SemanticsRole.tabBar,
      container: true,
      child: Container(
        padding: const EdgeInsets.all(4),
        decoration: BoxDecoration(
          color: AppColors.segmentedTrack,
          borderRadius: BorderRadius.circular(16),
        ),
        child: Row(
          children: [
            for (var i = 0; i < labels.length; i++) ...[
              if (i > 0) const SizedBox(width: 6),
              Expanded(
                child: _Segment(
                  key: segmentKeys?[i] ?? ValueKey('app-segment-$i'),
                  label: labels[i],
                  selected: i == selectedIndex,
                  enabled: enabled,
                  onTap: () {
                    if (enabled && i != selectedIndex) onChanged(i);
                  },
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _Segment extends StatelessWidget {
  const _Segment({
    required this.label,
    required this.selected,
    required this.onTap,
    this.enabled = true,
    super.key,
  });

  final String label;
  final bool selected;
  final bool enabled;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(12);
    return Semantics(
      role: SemanticsRole.tab,
      selected: selected,
      button: true,
      enabled: enabled,
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 180),
        curve: Curves.easeOut,
        decoration: BoxDecoration(
          color: selected ? AppColors.surface : Colors.transparent,
          borderRadius: radius,
          boxShadow: selected ? AppShadows.segment : const [],
        ),
        child: Material(
          type: MaterialType.transparency,
          child: InkWell(
            borderRadius: radius,
            onTap: onTap,
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 10),
              child: Text(
                label,
                textAlign: TextAlign.center,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: AppTextStyles.bodySmall.copyWith(
                  color: selected ? AppColors.ink : AppColors.textSecondary,
                  fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
