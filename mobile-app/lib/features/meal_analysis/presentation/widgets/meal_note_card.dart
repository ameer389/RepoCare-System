import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../reports/presentation/report_formatting.dart';
import '../../data/models/meal_analysis.dart';
import '../meal_presentation.dart';

/// One backend note linking the meal to a report result: an amber info
/// tile (green check for a positive note), the note, "{biomarker} ·
/// {report date}" and the muted source.
class MealNoteCard extends StatelessWidget {
  const MealNoteCard({required this.note, super.key});

  final MealNote note;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final positive = note.kind.trim().toUpperCase() == 'POSITIVE';
    final biomarker = note.biomarker.trim();
    final date = formatReportDate(note.reportDate, l10n.localeName);
    final meta = [
      if (biomarker.isNotEmpty) bidiIsolate(biomarker),
      if (date.isNotEmpty) bidiIsolate(date),
    ].join(' · ');
    final source = note.source.trim();

    return AppCard(
      key: ValueKey('meal-note-${note.key}'),
      padding: const EdgeInsets.all(14),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          AppIconTile(
            icon: positive
                ? Icons.check_circle_outline_rounded
                : Icons.info_outline_rounded,
            color: positive ? AppColors.normalText : AppColors.lowText,
            tint: positive ? AppColors.normalTint : AppColors.lowTint,
            size: 36,
            iconSize: 19,
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  mealNoteText(note, l10n),
                  key: ValueKey('meal-note-text-${note.key}'),
                  style: AppTextStyles.bodySmall,
                ),
                if (meta.isNotEmpty) ...[
                  const SizedBox(height: 6),
                  Text(
                    meta,
                    key: ValueKey('meal-note-meta-${note.key}'),
                    style: AppTextStyles.caption,
                  ),
                ],
                if (source.isNotEmpty) ...[
                  const SizedBox(height: 2),
                  Text(
                    l10n.mealNoteSourceLine(bidiIsolate(source)),
                    key: ValueKey('meal-note-source-${note.key}'),
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: AppTextStyles.micro.copyWith(
                      color: AppColors.textTertiary,
                    ),
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}
