import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';

import '../../features/dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../l10n/app_localizations.dart';
import '../theme/app_colors.dart';
import '../theme/app_gradients.dart';
import '../theme/app_radius.dart';
import '../theme/app_shadows.dart';
import '../theme/app_spacing.dart';
import '../theme/app_text_styles.dart';
import '../widgets/app_ask_bar.dart';
import '../widgets/app_button.dart';
import '../widgets/app_card.dart';
import '../widgets/app_empty_state.dart';
import '../widgets/app_error_state.dart';
import '../widgets/app_hero_card.dart';
import '../widgets/app_icon_tile.dart';
import '../widgets/app_list_group.dart';
import '../widgets/app_metric_tile.dart';
import '../widgets/app_page_header.dart';
import '../widgets/app_range_bar.dart';
import '../widgets/app_score_rings.dart';
import '../widgets/app_section_header.dart';
import '../widgets/app_segmented_tabs.dart';
import '../widgets/app_skeleton.dart';
import '../widgets/app_sparkline.dart';
import '../widgets/app_status_chip.dart';
import '../widgets/bidi_text.dart';

/// DEBUG ONLY — visual review page for the design-system foundation.
///
/// Reachable at `/dev/design-system` (route registered only when
/// [kDebugMode]) and from Profile → Settings in debug builds. Developer
/// labels here (token and component names) are intentionally not localized:
/// this page never ships in release builds. Sample copy reuses l10n keys.
class DesignSystemPreviewPage extends StatefulWidget {
  const DesignSystemPreviewPage({super.key});

  @override
  State<DesignSystemPreviewPage> createState() =>
      _DesignSystemPreviewPageState();
}

class _DesignSystemPreviewPageState extends State<DesignSystemPreviewPage> {
  TextDirection? _direction;
  int _tab = 0;

  @override
  Widget build(BuildContext context) {
    assert(kDebugMode, 'DesignSystemPreviewPage must not ship in release');
    final direction = _direction ?? Directionality.of(context);

    return Directionality(
      textDirection: direction,
      child: Scaffold(
        backgroundColor: AppColors.background,
        body: Stack(
          children: [
            SafeArea(
              bottom: false,
              child: ListView(
                padding: EdgeInsets.fromLTRB(
                  AppSpacing.screenPadding,
                  AppSpacing.md,
                  AppSpacing.screenPadding,
                  DashboardBottomNavigation.scrollClearance(context),
                ),
                children: [
                  AppPageHeader(
                    title: 'Design system',
                    largeTitle: 'RepoCare UI',
                    subtitle: 'Phase 1 · tokens & components',
                    fallbackRoute: '/profile',
                    trailing: AppHeaderButton(
                      icon: Icons.format_textdirection_r_to_l_rounded,
                      semanticLabel: 'Toggle RTL / LTR',
                      onPressed: () => setState(() {
                        _direction = direction == TextDirection.rtl
                            ? TextDirection.ltr
                            : TextDirection.rtl;
                      }),
                    ),
                  ),
                  const SizedBox(height: 8),
                  Text(
                    'Direction: ${direction.name.toUpperCase()}',
                    style: AppTextStyles.caption,
                  ),
                  ..._section('Colors', const [_ColorSwatches()]),
                  ..._section('Gradients, radii & shadows', const [
                    _GradientsAndShadows(),
                  ]),
                  ..._section('Typography', const [_TypeScale()]),
                  ..._section('Navy hero moment', [const _HeroDemo()]),
                  ..._section('Buttons', const [_Buttons()]),
                  ..._section('Status chips', const [_Chips()]),
                  ..._section('Range bars', const [_RangeBars()]),
                  ..._section('Score rings', const [_Rings()]),
                  ..._section('Sparklines', const [_Sparklines()]),
                  ..._section('Segmented tabs', [
                    AppSegmentedTabs(
                      labels: const [
                        'Out of range · 3',
                        'Normal · 3',
                        'All · 6',
                      ],
                      selectedIndex: _tab,
                      onChanged: (i) => setState(() => _tab = i),
                    ),
                  ]),
                  ..._section('Cards, tiles & lists', const [_CardsAndLists()]),
                  ..._section('Ask bar (on white)', [
                    AppAskBar(
                      text: AppLocalizations.of(context).chatEmpty,
                      onAsk: () {},
                      onDark: false,
                    ),
                  ]),
                  ..._section('Skeleton', const [_Skeletons()]),
                  ..._section('Empty & error states', const [_States()]),
                  ..._section('Bidi text', const [_Bidi()]),
                ],
              ),
            ),
            PositionedDirectional(
              start: AppSpacing.navHorizontalInset,
              end: AppSpacing.navHorizontalInset,
              bottom:
                  MediaQuery.paddingOf(context).bottom +
                  AppSpacing.navBottomInset,
              child: const DashboardBottomNavigation(
                activeTab: null,
                showProfileBadge: true,
              ),
            ),
          ],
        ),
      ),
    );
  }

  List<Widget> _section(String title, List<Widget> children) {
    return [
      const SizedBox(height: 28),
      AppSectionHeader(title: title),
      const SizedBox(height: 10),
      ...children,
    ];
  }
}

class _ColorSwatches extends StatelessWidget {
  const _ColorSwatches();

  static const _colors = <String, Color>{
    'brandLight': AppColors.brandLight,
    'brand': AppColors.brand,
    'brandDark': AppColors.brandDark,
    'navy': AppColors.navy,
    'brandTint': AppColors.brandTint,
    'infoTint': AppColors.infoTint,
    'ink': AppColors.ink,
    'textSecondary': AppColors.textSecondary,
    'textTertiary': AppColors.textTertiary,
    'textBody': AppColors.textBody,
    'background': AppColors.background,
    'border': AppColors.border,
    'divider': AppColors.divider,
    'segmentedTrack': AppColors.segmentedTrack,
    'normal': AppColors.normal,
    'normalTint': AppColors.normalTint,
    'high': AppColors.high,
    'highTint': AppColors.highTint,
    'low': AppColors.low,
    'lowTint': AppColors.lowTint,
    'fluctuating': AppColors.fluctuating,
    'fluctuatingTint': AppColors.fluctuatingTint,
    'neutralTint': AppColors.neutralTint,
    'neutralMark': AppColors.neutralMark,
    'zoneLow': AppColors.zoneLow,
    'zoneNormal': AppColors.zoneNormal,
    'zoneHigh': AppColors.zoneHigh,
    'ringBmi': AppColors.ringBmi,
    'ringLipids': AppColors.ringLipids,
    'ringGlucose': AppColors.ringGlucose,
    'heartRate': AppColors.heartRate,
    'spo2': AppColors.spo2,
    'temperature': AppColors.temperature,
    'onDarkMuted': AppColors.onDarkMuted,
  };

  @override
  Widget build(BuildContext context) {
    return Wrap(
      spacing: 8,
      runSpacing: 8,
      children: [
        for (final entry in _colors.entries)
          SizedBox(
            width: 76,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Container(
                  height: 40,
                  decoration: BoxDecoration(
                    color: entry.value,
                    borderRadius: BorderRadius.circular(AppRadius.sm),
                    border: Border.all(color: AppColors.border),
                  ),
                ),
                const SizedBox(height: 4),
                Text(
                  entry.key,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.micro,
                ),
              ],
            ),
          ),
      ],
    );
  }
}

class _GradientsAndShadows extends StatelessWidget {
  const _GradientsAndShadows();

  @override
  Widget build(BuildContext context) {
    Widget box(String label, Decoration decoration) {
      return Column(
        children: [
          Container(width: 92, height: 64, decoration: decoration),
          const SizedBox(height: 6),
          Text(label, style: AppTextStyles.micro),
        ],
      );
    }

    return Wrap(
      spacing: 12,
      runSpacing: 16,
      children: [
        box(
          'brandButton',
          BoxDecoration(
            gradient: AppGradients.brandButton,
            borderRadius: BorderRadius.circular(AppRadius.md),
          ),
        ),
        box(
          'askButton',
          BoxDecoration(
            gradient: AppGradients.askButton,
            borderRadius: BorderRadius.circular(AppRadius.md),
          ),
        ),
        box(
          'heroCard',
          AppGradients.heroCard(
            borderRadius: BorderRadius.circular(AppRadius.md),
          ),
        ),
        for (final entry in const {
          'card · lg': (AppShadows.card, AppRadius.lg),
          'elevated · xl': (AppShadows.elevated, AppRadius.xl),
          'hero · hero': (AppShadows.hero, AppRadius.hero),
          'sm': (<BoxShadow>[], AppRadius.sm),
        }.entries)
          box(
            entry.key,
            BoxDecoration(
              color: AppColors.surface,
              border: Border.all(color: AppColors.border),
              boxShadow: entry.value.$1,
              borderRadius: BorderRadius.circular(entry.value.$2),
            ),
          ),
      ],
    );
  }
}

class _TypeScale extends StatelessWidget {
  const _TypeScale();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final styles = <String, TextStyle>{
      'display 28': AppTextStyles.display,
      'headline 24': AppTextStyles.headline,
      'titleLarge 17': AppTextStyles.titleLarge,
      'title 16': AppTextStyles.title,
      'cardTitle 15': AppTextStyles.cardTitle,
      'body 14': AppTextStyles.body,
      'bodySmall 13': AppTextStyles.bodySmall,
      'bodyLong 13': AppTextStyles.bodyLong,
      'caption 12': AppTextStyles.caption,
      'micro 11': AppTextStyles.micro,
      'button 15': AppTextStyles.button.copyWith(color: AppColors.ink),
    };
    final metrics = <String, TextStyle>{
      'metricXL': AppTextStyles.metricXL,
      'metricL': AppTextStyles.metricL,
      'metricM': AppTextStyles.metricM,
      'metricS': AppTextStyles.metricS,
    };

    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          for (final entry in styles.entries) ...[
            Text(entry.key, style: AppTextStyles.micro),
            Text('${l10n.home} · ${l10n.reports} · Health', style: entry.value),
            const SizedBox(height: 8),
          ],
          const Divider(),
          Wrap(
            spacing: 16,
            crossAxisAlignment: WrapCrossAlignment.end,
            children: [
              for (final entry in metrics.entries)
                BidiValueUnit(
                  value: '73',
                  unit: 'mg/dL',
                  valueStyle: entry.value,
                  unitStyle: AppTextStyles.unit,
                ),
            ],
          ),
        ],
      ),
    );
  }
}

class _HeroDemo extends StatelessWidget {
  const _HeroDemo();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget legend(String label, String value, Color color) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 8,
                height: 8,
                decoration: BoxDecoration(color: color, shape: BoxShape.circle),
              ),
              const SizedBox(width: 6),
              Text(
                label,
                style: AppTextStyles.caption.copyWith(
                  color: AppColors.onDarkSecondary,
                ),
              ),
            ],
          ),
          Text(
            value,
            style: AppTextStyles.metricS.copyWith(
              color: AppColors.onDark,
              fontSize: 16,
              fontWeight: FontWeight.w500,
            ),
          ),
        ],
      );
    }

    return Column(
      children: [
        AppHeroCard(
          overlay: const AppHeroPulseLine(),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(
                      l10n.home,
                      style: AppTextStyles.cardTitle.copyWith(
                        color: AppColors.onDark,
                      ),
                    ),
                  ),
                  const AppStatusChip.info(label: '3 sources', dense: true),
                ],
              ),
              const SizedBox(height: 16),
              Row(
                children: [
                  const AppScoreRings(
                    key: ValueKey('preview-rings-dark'),
                    score: demoScore,
                    animate: true,
                    rings: demoScoreRings,
                  ),
                  const SizedBox(width: 18),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        legend('BMI', '100', AppColors.ringBmi),
                        const SizedBox(height: 12),
                        legend('Lipids', '20', AppColors.ringLipids),
                        const SizedBox(height: 12),
                        legend('Glucose', '100', AppColors.ringGlucose),
                      ],
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 16),
              AppAskBar(text: l10n.chatEmpty, onAsk: () {}),
            ],
          ),
        ),
        const SizedBox(height: 16),
        AppHeroCard(
          radius: AppRadius.xl,
          padding: const EdgeInsets.all(18),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                'HDL',
                style: AppTextStyles.titleLarge.copyWith(
                  color: AppColors.onDark,
                ),
              ),
              const SizedBox(height: 12),
              const AppSparkline(
                values: [48, 36, 22.5],
                color: AppColors.onDark,
                fill: true,
                height: 90,
                highlightFill: Color(0xFFFFB27A),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _Buttons extends StatelessWidget {
  const _Buttons();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      children: [
        AppButton(label: l10n.retry, onPressed: () {}),
        const SizedBox(height: 10),
        AppButton(
          label: l10n.retry,
          onPressed: () {},
          useGradient: true,
          icon: Icons.arrow_forward_rounded,
          iconPosition: AppButtonIconPosition.trailing,
        ),
        const SizedBox(height: 10),
        AppButton(
          label: l10n.reports,
          onPressed: () {},
          variant: AppButtonVariant.secondary,
          icon: Icons.description_outlined,
        ),
        const SizedBox(height: 10),
        Row(
          children: [
            Expanded(
              child: AppButton(
                label: l10n.ask,
                onPressed: () {},
                variant: AppButtonVariant.soft,
                icon: Icons.auto_awesome,
              ),
            ),
            const SizedBox(width: 10),
            AppButton(
              label: '',
              semanticLabel: 'Delete',
              onPressed: () {},
              variant: AppButtonVariant.destructiveIcon,
              icon: Icons.delete_outline_rounded,
            ),
          ],
        ),
        const SizedBox(height: 10),
        Row(
          children: [
            Expanded(
              child: AppButton(
                label: l10n.retry,
                onPressed: () {},
                isLoading: true,
              ),
            ),
            const SizedBox(width: 10),
            Expanded(child: AppButton(label: l10n.retry, onPressed: null)),
          ],
        ),
      ],
    );
  }
}

class _Chips extends StatelessWidget {
  const _Chips();

  @override
  Widget build(BuildContext context) {
    return const Wrap(
      spacing: 8,
      runSpacing: 8,
      children: [
        AppStatusChip.fromFlag('NORMAL'),
        AppStatusChip.fromFlag('HIGH'),
        AppStatusChip.fromFlag('CRITICAL_HIGH'),
        AppStatusChip.fromFlag('LOW'),
        AppStatusChip.fromFlag(null),
        AppStatusChip.fluctuating(),
        AppStatusChip.info(label: 'Info'),
        AppStatusChip.neutral(label: 'Neutral'),
        AppStatusChip.fromFlag('HIGH', dense: true),
        AppStatusChip.fluctuating(dense: true),
      ],
    );
  }
}

class _RangeBars extends StatelessWidget {
  const _RangeBars();

  @override
  Widget build(BuildContext context) {
    Widget row(String label, AppRangeBar bar) {
      return Padding(
        padding: const EdgeInsets.only(bottom: 14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(label, style: AppTextStyles.micro),
            const SizedBox(height: 6),
            bar,
          ],
        ),
      );
    }

    return AppCard(
      child: Column(
        children: [
          row(
            'value 15 in 10–20 · NORMAL',
            const AppRangeBar(
              value: 15,
              referenceMin: 10,
              referenceMax: 20,
              flag: 'NORMAL',
            ),
          ),
          row(
            'value 9 in 10–20 · LOW',
            const AppRangeBar(
              value: 9,
              referenceMin: 10,
              referenceMax: 20,
              flag: 'LOW',
            ),
          ),
          row(
            'value 1315 in 0–150 · HIGH (clamped)',
            const AppRangeBar(
              value: 1315,
              referenceMin: 0,
              referenceMax: 150,
              flag: 'HIGH',
            ),
          ),
          row(
            'no reference · zones only',
            const AppRangeBar(
              value: 3,
              referenceMin: null,
              referenceMax: null,
              referenceRule: 'NONE',
            ),
          ),
          row(
            'comparator <5 · zones only',
            const AppRangeBar(
              value: 5,
              referenceMin: 1,
              referenceMax: 10,
              valueComparator: 'LT',
            ),
          ),
        ],
      ),
    );
  }
}

/// Same score data for the navy and the white previews, so they can be
/// compared directly: BMI 100% · lipids 20% · glucose 100% → 73.
const demoScore = 73;
const demoScoreRings = [
  AppScoreRing(fraction: 1, color: AppColors.ringBmi),
  AppScoreRing(fraction: 0.2, color: AppColors.ringLipids),
  AppScoreRing(fraction: 1, color: AppColors.ringGlucose),
];

class _Rings extends StatelessWidget {
  const _Rings();

  @override
  Widget build(BuildContext context) {
    return const AppCard(
      child: Wrap(
        spacing: 16,
        runSpacing: 16,
        alignment: WrapAlignment.spaceAround,
        children: [
          AppScoreRings(
            key: ValueKey('preview-rings-light'),
            score: demoScore,
            size: 130,
            onDark: false,
            rings: demoScoreRings,
          ),
          // Separate example: every component unavailable, no score yet.
          AppScoreRings(
            score: null,
            size: 130,
            onDark: false,
            rings: [
              AppScoreRing(fraction: null, color: AppColors.ringBmi),
              AppScoreRing(fraction: null, color: AppColors.ringLipids),
              AppScoreRing(fraction: null, color: AppColors.ringGlucose),
            ],
          ),
        ],
      ),
    );
  }
}

class _Sparklines extends StatelessWidget {
  const _Sparklines();

  @override
  Widget build(BuildContext context) {
    Widget item(String label, Widget chart) {
      return Expanded(
        child: AppCard(
          padding: const EdgeInsets.all(14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(label, style: AppTextStyles.micro),
              const SizedBox(height: 8),
              chart,
            ],
          ),
        ),
      );
    }

    return Column(
      children: [
        Row(
          children: [
            item(
              '≥3 · line',
              const AppSparkline(
                values: [72, 81, 75],
                color: AppColors.heartRate,
              ),
            ),
            const SizedBox(width: 10),
            item(
              '2 · dashed',
              const AppSparkline(values: [97, 98], color: AppColors.spo2),
            ),
          ],
        ),
        const SizedBox(height: 10),
        Row(
          children: [
            item(
              '1 · single dot',
              const AppSparkline(values: [44], color: AppColors.neutralMark),
            ),
            const SizedBox(width: 10),
            item(
              'dotsOnly',
              const AppSparkline(
                values: [44, 41, 46],
                color: AppColors.neutralMark,
                mode: AppSparklineMode.dotsOnly,
              ),
            ),
          ],
        ),
      ],
    );
  }
}

class _CardsAndLists extends StatelessWidget {
  const _CardsAndLists();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppCard(
          onTap: () {},
          child: const Row(
            children: [
              Expanded(
                child: AppMetricTile(
                  label: 'HR',
                  value: '75',
                  unit: 'bpm',
                  icon: Icons.favorite_rounded,
                  iconColor: AppColors.heartRate,
                ),
              ),
              Expanded(
                child: AppMetricTile(
                  label: 'SpO₂',
                  value: '98',
                  unit: '%',
                  icon: Icons.water_drop_outlined,
                  iconColor: AppColors.spo2,
                ),
              ),
              Expanded(
                child: AppMetricTile(
                  label: 'Temp',
                  value: '33.5',
                  unit: '°',
                  icon: Icons.thermostat_rounded,
                  iconColor: AppColors.temperature,
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 12),
        const Wrap(
          spacing: 10,
          children: [
            AppIconTile(icon: Icons.description_outlined),
            AppIconTile(
              icon: Icons.favorite_rounded,
              color: AppColors.heartRate,
              tint: AppColors.highTint,
              size: 40,
            ),
            AppIconTile(
              icon: Icons.restaurant_rounded,
              color: AppColors.normal,
              tint: AppColors.normalTint,
            ),
          ],
        ),
        const SizedBox(height: 12),
        AppListGroup(
          children: [
            AppListRow(
              onTap: () {},
              leading: const _Dot(color: AppColors.normal),
              title: const Text('LDL', style: AppTextStyles.label),
              subtitle: Text(l10n.lipidProfile, style: AppTextStyles.caption),
              trailing: const BidiValueUnit(
                value: '36',
                unit: 'mg/dL',
                valueStyle: AppTextStyles.metricS,
                unitStyle: AppTextStyles.unit,
              ),
            ),
            AppListRow(
              onTap: () {},
              leading: const _Dot(color: AppColors.normal),
              title: const Text('HbA1c', style: AppTextStyles.label),
              subtitle: const AppStatusChip.fluctuating(dense: true),
              trailing: const SizedBox(
                width: 76,
                child: AppSparkline(
                  values: [5.6, 5.2, 5.4],
                  color: AppColors.fluctuating,
                  height: 32,
                ),
              ),
            ),
          ],
        ),
      ],
    );
  }
}

class _Dot extends StatelessWidget {
  const _Dot({required this.color});

  final Color color;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 8,
      height: 8,
      decoration: BoxDecoration(color: color, shape: BoxShape.circle),
    );
  }
}

class _Skeletons extends StatelessWidget {
  const _Skeletons();

  @override
  Widget build(BuildContext context) {
    return AppCard(
      child: Row(
        children: [
          const AppSkeleton.circle(size: 44),
          const SizedBox(width: 12),
          const Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                AppSkeleton.line(width: 140),
                SizedBox(height: 8),
                AppSkeleton.line(),
                SizedBox(height: 8),
                AppSkeleton.box(width: 90, height: 24, radius: 10),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _States extends StatelessWidget {
  const _States();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AppCard(
          child: AppEmptyState(
            title: l10n.dashboardTrendsEmptyTitle,
            message: l10n.dashboardTrendsEmptyExplanation,
            icon: Icons.show_chart_rounded,
            actionLabel: l10n.reports,
            onAction: () {},
          ),
        ),
        const SizedBox(height: 12),
        AppCard(
          child: AppErrorState(
            title: l10n.heartScoreError,
            message: l10n.authErrorDefault,
            onRetry: () {},
          ),
        ),
      ],
    );
  }
}

class _Bidi extends StatelessWidget {
  const _Bidi();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AppCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Without isolation:', style: AppTextStyles.micro),
          Text(
            '${l10n.high}: 1315 mg/dL · 20/11/2026',
            style: AppTextStyles.body,
          ),
          const SizedBox(height: 8),
          Text('With BidiText:', style: AppTextStyles.micro),
          Text.rich(
            TextSpan(
              children: [
                TextSpan(text: '${l10n.high}: '),
                TextSpan(text: bidiValueUnit('1315', 'mg/dL')),
                const TextSpan(text: ' · '),
                TextSpan(text: bidiIsolate('20/11/2026')),
              ],
            ),
            style: AppTextStyles.body,
          ),
        ],
      ),
    );
  }
}
