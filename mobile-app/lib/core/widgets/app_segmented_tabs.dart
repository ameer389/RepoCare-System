import 'package:flutter/material.dart';
import 'package:flutter/semantics.dart';

import '../theme/app_colors.dart';
import '../theme/app_shadows.dart';
import '../theme/app_text_styles.dart';

/// Segmented tab switcher: grey track, selected segment as a white pill.
/// Exposed to assistive tech as a tab bar with selectable tabs.
///
/// [sublabels] adds an optional small second line under a segment's label
/// (null or empty for none), e.g. "Follows your device" under "Auto".
class AppSegmentedTabs extends StatelessWidget {
  const AppSegmentedTabs({
    required this.labels,
    required this.selectedIndex,
    required this.onChanged,
    this.segmentKeys,
    this.sublabels,
    this.enabled = true,
    super.key,
  }) : assert(
         segmentKeys == null || segmentKeys.length == labels.length,
         'one key per label',
       ),
       assert(
         sublabels == null || sublabels.length == labels.length,
         'one sublabel (or null) per label',
       );

  final List<String> labels;
  final int selectedIndex;
  final ValueChanged<int> onChanged;

  /// Optional key per segment (flows and tests find a segment by key);
  /// defaults to `app-segment-<index>`.
  final List<Key>? segmentKeys;

  /// Optional second line per segment (null or empty for none).
  final List<String?>? sublabels;

  /// While false (e.g. the selected period is still loading) taps are
  /// ignored; the selection stays visible.
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(4),
      decoration: BoxDecoration(
        color: AppColors.segmentedTrack,
        borderRadius: BorderRadius.circular(16),
      ),
      // The tab bar node covers the segments only (not the track's padding),
      // so whenever it is on screen its tabs are too: a tab bar scrolled
      // until only the padding shows would otherwise be empty.
      child: Semantics(
        role: SemanticsRole.tabBar,
        container: true,
        child: Row(
          children: [
            for (var i = 0; i < labels.length; i++) ...[
              if (i > 0) const SizedBox(width: 6),
              Expanded(
                child: _Segment(
                  key: segmentKeys?[i] ?? ValueKey('app-segment-$i'),
                  label: labels[i],
                  sublabel: sublabels?[i],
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
    this.sublabel,
    this.enabled = true,
    super.key,
  });

  final String label;
  final String? sublabel;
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
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(
                    label,
                    textAlign: TextAlign.center,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: AppTextStyles.bodySmall.copyWith(
                      color: selected ? AppColors.ink : AppColors.textSecondary,
                      fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
                    ),
                  ),
                  if (sublabel case final line? when line.isNotEmpty)
                    Text(
                      line,
                      textAlign: TextAlign.center,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: AppTextStyles.caption.copyWith(
                        fontSize: 11,
                        color: AppColors.textTertiary,
                      ),
                    ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
