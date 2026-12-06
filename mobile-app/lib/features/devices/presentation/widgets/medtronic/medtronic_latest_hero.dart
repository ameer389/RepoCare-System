import 'package:flutter/material.dart';

import '../../../../../core/theme/app_colors.dart';
import '../../../../../core/theme/app_spacing.dart';
import '../../../../../core/theme/app_text_styles.dart';
import '../../../../../core/widgets/app_hero_card.dart';
import '../../../../../core/widgets/app_status_chip.dart';
import '../../../../../core/widgets/bidi_text.dart';
import '../../../../../l10n/app_localizations.dart';
import '../../controllers/medtronic_controller.dart';
import '../medtronic_formatting.dart';

/// The screen's brand moment: the latest glucose value, large, with the
/// trend CareLink reported, when it was measured and how old it is. An old
/// reading is dimmed and marked "Not current". A missing or failed reading
/// says so; it is never shown as 0.
class MedtronicLatestHero extends StatelessWidget {
  const MedtronicLatestHero({
    required this.state,
    required this.now,
    super.key,
  });

  final MedtronicState state;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final locale = l10n.localeName;
    final latest = state.latest;
    final reading = latest?.reading;
    // Recomputed on every tick: the backend's age is only true at load time.
    final stale = latest?.staleAt(now) ?? true;
    final age = latest?.ageAt(now);
    final trend = reading?.trend;
    final muted = AppTextStyles.body.copyWith(color: AppColors.onDarkSecondary);

    return AppHeroCard(
      key: const ValueKey('medtronic-latest'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  l10n.medtronicLatestTitle,
                  style: AppTextStyles.subheading.copyWith(
                    color: AppColors.onDarkSecondary,
                  ),
                ),
              ),
              if (reading != null && trend != null) ...[
                const SizedBox(width: AppSpacing.sm),
                Flexible(
                  child: AppStatusChip(
                    key: ValueKey('medtronic-trend-${trend.name}'),
                    tone: AppStatusTone.neutral,
                    label: trendLabel(trend, l10n),
                    icon: trendIcon(trend),
                    onDark: true,
                  ),
                ),
              ],
            ],
          ),
          const SizedBox(height: 14),
          if (state.latestFailed)
            Text(
              l10n.medtronicReadingUnavailable,
              key: const ValueKey('medtronic-latest-failed'),
              style: muted,
            )
          else if (reading == null && state.firstSyncPending)
            Text(
              l10n.medtronicFirstSyncPending,
              key: const ValueKey('medtronic-latest-pending'),
              style: muted,
            )
          else if (reading == null)
            Text(
              l10n.medtronicNoReading,
              key: const ValueKey('medtronic-latest-empty'),
              style: muted,
            )
          else ...[
            Semantics(
              container: true,
              label: [
                l10n.medtronicValueMgDl(formatMgDl(reading.value, locale)),
                if (trend != null) trendLabel(trend, l10n),
                l10n.medtronicMeasuredAt(
                  formatReadingTime(reading.recordedAt, now, locale),
                ),
                if (stale) l10n.medtronicStale,
              ].join(', '),
              child: ExcludeSemantics(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    // Value and unit shrink together on narrow screens with
                    // large text instead of overflowing.
                    FittedBox(
                      fit: BoxFit.scaleDown,
                      alignment: AlignmentDirectional.centerStart,
                      child: BidiValueUnit(
                        key: const ValueKey('medtronic-latest-value'),
                        value: formatMgDl(reading.value, locale),
                        unit: glucoseUnit,
                        valueStyle: AppTextStyles.metricJumbo.copyWith(
                          color: stale
                              ? AppColors.onDarkMuted
                              : AppColors.onDark,
                        ),
                        unitStyle: AppTextStyles.body.copyWith(
                          color: AppColors.onDarkSecondary,
                        ),
                      ),
                    ),
                    const SizedBox(height: 10),
                    Wrap(
                      spacing: 6,
                      runSpacing: 2,
                      children: [
                        Text(
                          l10n.medtronicMeasuredAt(
                            bidiIsolate(
                              formatReadingTime(
                                reading.recordedAt,
                                now,
                                locale,
                              ),
                            ),
                          ),
                          key: const ValueKey('medtronic-latest-time'),
                          style: AppTextStyles.caption.copyWith(
                            color: AppColors.onDarkBody,
                          ),
                        ),
                        if (age != null) ...[
                          Text(
                            '·',
                            style: AppTextStyles.caption.copyWith(
                              color: AppColors.onDarkMuted,
                            ),
                          ),
                          Text(
                            formatAge(age.inMinutes, l10n),
                            key: const ValueKey('medtronic-latest-age'),
                            style: AppTextStyles.caption.copyWith(
                              color: AppColors.onDarkBody,
                            ),
                          ),
                        ],
                      ],
                    ),
                  ],
                ),
              ),
            ),
            if (stale) ...[
              const SizedBox(height: 12),
              Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Padding(
                    padding: EdgeInsets.only(top: 1),
                    child: Icon(
                      Icons.schedule_rounded,
                      size: 16,
                      color: AppColors.onDarkWarning,
                    ),
                  ),
                  const SizedBox(width: 6),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          l10n.medtronicStale,
                          key: const ValueKey('medtronic-stale'),
                          style: AppTextStyles.label.copyWith(
                            color: AppColors.onDarkWarning,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                        Text(
                          l10n.medtronicStaleHint,
                          style: AppTextStyles.caption.copyWith(
                            color: AppColors.onDarkBody,
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ],
            if (trend != null) ...[
              const SizedBox(height: 10),
              Text(
                l10n.medtronicTrendReported,
                style: AppTextStyles.micro.copyWith(
                  color: AppColors.onDarkMuted,
                ),
              ),
            ],
          ],
        ],
      ),
    );
  }
}
