import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_sparkline.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/core/widgets/app_trend_chart.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/trends/data/models/trends_response.dart';
import 'package:mobile/features/trends/presentation/trend_presentation.dart';
import 'package:mobile/features/trends/presentation/widgets/trend_display_format.dart';
import 'package:mobile/l10n/app_localizations.dart';

final en = lookupAppLocalizations(const Locale('en'));
final ar = lookupAppLocalizations(const Locale('ar'));

TrendPoint point(
  double value,
  DateTime date, {
  String? unit = 'mg/dL',
  String? flag,
  String source = 'MEDICAL_REPORT',
}) => TrendPoint(
  value: value,
  unit: unit,
  recordedDate: date,
  sourceType: source,
  sourceId: null,
  flag: flag,
  quality: null,
);

Trend trend(
  String code, {
  TrendDirection direction = TrendDirection.unknown,
  List<TrendPoint> points = const [],
  String category = 'BIOMARKER',
  String? name,
  String message = 'LDL values increased across the available results.',
}) => Trend(
  trendId: '${category.toLowerCase()}:$code',
  category: category,
  name: name ?? code,
  code: code,
  unit: points.isEmpty ? null : points.first.unit,
  direction: direction,
  points: points,
  summary: TrendSummary(title: '$code history', message: message),
);

void main() {
  setUpAll(() async {
    await initializeDateFormatting('ar');
    await initializeDateFormatting('en');
  });

  group('direction', () {
    test('plain words in both languages', () {
      expect(trendDirectionLabel(TrendDirection.increasing, en), 'Rising');
      expect(trendDirectionLabel(TrendDirection.decreasing, en), 'Falling');
      expect(trendDirectionLabel(TrendDirection.stable, en), 'Stable');
      expect(
        trendDirectionLabel(TrendDirection.fluctuating, en),
        'Up and down',
      );
      expect(
        trendDirectionLabel(TrendDirection.unknown, en),
        'Not enough readings',
      );
      expect(trendDirectionLabel(TrendDirection.increasing, ar), 'يرتفع');
      expect(trendDirectionLabel(TrendDirection.decreasing, ar), 'ينخفض');
      expect(trendDirectionLabel(TrendDirection.stable, ar), 'مستقر');
      expect(
        trendDirectionLabel(TrendDirection.fluctuating, ar),
        'يتغير صعودًا ونزولًا',
      );
      expect(
        trendDirectionLabel(TrendDirection.unknown, ar),
        'قراءات غير كافية',
      );
    });

    test('chips use the short fluctuating word only', () {
      expect(trendDirectionChipLabel(TrendDirection.fluctuating, ar), 'متقلب');
      expect(trendDirectionChipLabel(TrendDirection.increasing, ar), 'يرتفع');
      expect(
        trendDirectionChipLabel(TrendDirection.unknown, ar),
        'قراءات غير كافية',
      );
    });

    test('one neutral brand style for every direction', () {
      for (final direction in TrendDirection.values) {
        final chip = trendDirectionChip(direction, ar);
        expect(chip.tone, AppStatusTone.info);
        expect(chip.icon, trendDirectionIcon(direction));
      }
      final colors = AppStatusColors.of(trendDirectionTone);
      expect(colors.tint, AppColors.brandTint);
      expect(colors.text, AppColors.brandDark);
      expect(trendLineColor, AppColors.brand);
      expect(
        trendDirectionIcon(TrendDirection.increasing),
        Icons.north_east_rounded,
      );
      expect(trendDirectionIcon(TrendDirection.unknown), Icons.remove_rounded);
    });
  });

  group('shapes', () {
    final d = DateTime(2026, 1, 1);
    List<TrendPoint> pts(int n) => [
      for (var i = 0; i < n; i++) point(10.0 + i, d.add(Duration(days: i))),
    ];

    test('sparkline mode from points and direction', () {
      expect(
        trendSparklineMode(
          trend('A', direction: TrendDirection.increasing, points: pts(3)),
        ),
        AppSparklineMode.line,
      );
      expect(
        trendSparklineMode(
          trend('A', direction: TrendDirection.increasing, points: pts(2)),
        ),
        AppSparklineMode.dashed,
      );
      expect(
        trendSparklineMode(trend('A', points: pts(3))),
        AppSparklineMode.dotsOnly,
      );
      expect(
        trendSparklineMode(trend('A', points: pts(2))),
        AppSparklineMode.dotsOnly,
      );
      expect(
        trendSparklineMode(
          trend('A', direction: TrendDirection.stable, points: pts(1)),
        ),
        AppSparklineMode.dotsOnly,
      );
    });

    test('chart line follows the sparkline mode', () {
      expect(
        trendChartLine(
          trend('A', direction: TrendDirection.stable, points: pts(4)),
        ),
        AppTrendChartLine.solid,
      );
      expect(
        trendChartLine(
          trend('A', direction: TrendDirection.stable, points: pts(2)),
        ),
        AppTrendChartLine.dashed,
      );
      expect(
        trendChartLine(trend('A', points: pts(4))),
        AppTrendChartLine.none,
      );
    });
  });

  group('names, units, dates', () {
    test('sensor names are localized by code', () {
      Trend sensor(String code) => trend(
        code,
        category: 'SENSOR',
        name: 'Backend $code',
        points: [point(1, DateTime(2026, 1, 1))],
      );
      expect(trendDisplayName(sensor('heartRate'), ar), 'معدل النبض');
      expect(trendDisplayName(sensor('spo2'), ar), 'الأكسجين');
      expect(trendDisplayName(sensor('bodyTemperature'), ar), 'حرارة المعصم');
      expect(trendDisplayName(sensor('heartRate'), en), 'Heart Rate');
      expect(trendDisplayName(sensor('steps'), ar), 'Backend steps');
      expect(trendNameIsLocalized(sensor('spo2')), isTrue);
      expect(trendNameIsLocalized(sensor('steps')), isFalse);
      expect(
        trendDisplayName(trend('LDL', name: 'LDL Cholesterol'), ar),
        'LDL Cholesterol',
      );
    });

    test('units: percent shows %, celsius °C', () {
      expect(trendDisplayUnit('percent'), '%');
      expect(trendDisplayUnit('celsius'), '°C');
      expect(trendDisplayUnit(' mg/dL '), 'mg/dL');
      expect(trendDisplayUnit(''), isNull);
      final spo2 = trend(
        'spo2',
        category: 'SENSOR',
        points: [point(97.46, DateTime(2026, 1, 1), unit: 'percent')],
      );
      expect(
        trendPointValueText(spo2.points.single, spo2, 'en'),
        bidiValueUnit('97.5', '%'),
      );
    });

    test('dates are localized, isolated and never the old 122026/11/21', () {
      final date = DateTime(2026, 11, 21);
      final arDate = trendDate(date, 'ar', withYear: true);
      expect(arDate, bidiIsolate('21 نوفمبر 2026'));
      expect(arDate, isNot(contains('/')));
      expect(trendDate(date, 'en'), bidiIsolate('Nov 21'));
      final now = DateTime(2026, 12, 5);
      expect(
        trendDateRange(
          DateTime(2026, 10, 17),
          DateTime(2026, 11, 20),
          'ar',
          now: now,
        ),
        '${bidiIsolate('17 أكتوبر')} – ${bidiIsolate('20 نوفمبر')}',
      );
      expect(
        trendDateRange(
          DateTime(2025, 12, 1),
          DateTime(2026, 1, 2),
          'en',
          now: now,
        ),
        '${bidiIsolate('Dec 1, 2025')} – ${bidiIsolate('Jan 2, 2026')}',
      );
      expect(
        trendDateRange(
          DateTime(2026, 3, 1),
          DateTime(2026, 3, 1),
          'en',
          now: now,
        ),
        bidiIsolate('Mar 1'),
      );
    });

    test('period wording', () {
      final start = DateTime(2026, 1, 1);
      String? period(int days, AppLocalizations l10n) =>
          trendPeriodLabel(start, start.add(Duration(days: days)), l10n);
      expect(period(0, en), isNull);
      expect(period(1, en), '1 day');
      expect(period(6, en), '6 days');
      expect(period(6, ar), '6 أيام');
      expect(period(2, ar), 'يومين');
      expect(period(16, en), '2 weeks');
      expect(period(34, en), '1 month');
      expect(period(34, ar), 'شهر');
      expect(period(92, ar), '3 أشهر');
      expect(period(800, en), '2 years');
    });
  });

  group('what changed', () {
    final first = DateTime(2026, 8, 20);
    final last = DateTime(2026, 11, 20);

    test('2+ points: from first to last over a period', () {
      final t = trend(
        'LDL',
        direction: TrendDirection.increasing,
        points: [
          point(112, first),
          point(125, DateTime(2026, 10, 1)),
          point(138, last, flag: 'HIGH'),
        ],
      );
      expect(
        trendChangeSentence(t, en),
        'From ${bidiLtrRun('112 mg/dL')} to '
        '${bidiLtrRun('138 mg/dL')} over 3 months',
      );
      expect(
        trendChangeSentence(t, ar),
        'من ${bidiLtrRun('112 mg/dL')} إلى '
        '${bidiLtrRun('138 mg/dL')} خلال 3 أشهر',
      );
    });

    test('1 point: one reading so far', () {
      final t = trend('ALB', points: [point(4.3, last, unit: 'g/dL')]);
      expect(
        trendChangeSentence(t, en),
        'One reading so far: ${bidiLtrRun('4.3 g/dL')}',
      );
      expect(
        trendChangeSentence(t, ar),
        'قراءة واحدة حتى الآن: ${bidiLtrRun('4.3 g/dL')}',
      );
    });

    test('Arabic examples from the device review', () {
      final rdw = trend(
        'RDW_CV',
        direction: TrendDirection.stable,
        points: [
          point(12.3, first, unit: '%'),
          point(12, DateTime(2026, 9, 20), unit: '%'),
        ],
      );
      expect(
        trendChangeSentence(rdw, ar),
        'من ${bidiLtrRun('12.3%')} إلى ${bidiLtrRun('12%')} خلال شهر',
      );
      final hgb = trend(
        'HGB',
        direction: TrendDirection.increasing,
        points: [
          point(33, first, unit: 'g/dL'),
          point(37.5, DateTime(2026, 9, 20), unit: 'g/dL'),
        ],
      );
      expect(
        trendChangeSentence(hgb, ar),
        'من ${bidiLtrRun('33 g/dL')} إلى ${bidiLtrRun('37.5 g/dL')} خلال شهر',
      );
    });

    test('same day and no points', () {
      final t = trend('A', points: [point(1, last), point(2, last)]);
      expect(trendChangeSentence(t, en), contains('on the same day'));
      expect(trendChangeSentence(trend('A'), en), isEmpty);
    });
  });

  group('backend free text language', () {
    test('matches only the UI language', () {
      const english = 'LDL values increased across the available results.';
      const arabic = 'ارتفعت قيم LDL في النتائج المتاحة.';
      expect(backendTextMatchesLocale(english, 'en'), isTrue);
      expect(backendTextMatchesLocale(english, 'ar'), isFalse);
      expect(backendTextMatchesLocale(arabic, 'ar'), isTrue);
      expect(backendTextMatchesLocale(arabic, 'en'), isFalse);
      expect(backendTextMatchesLocale('123 – 456', 'en'), isFalse);
    });

    test('English summary hidden in Arabic, shown in English', () {
      final t = trend('LDL', points: [point(1, DateTime(2026, 1, 1))]);
      expect(trendBackendSentence(t, ar), isNull);
      expect(trendBackendSentence(t, en), t.summary.message);
    });
  });

  group('highlight', () {
    final d1 = DateTime(2026, 1, 1);
    final d2 = DateTime(2026, 2, 1);
    Trend t(String code, TrendDirection dir, String? lastFlag) => trend(
      code,
      direction: dir,
      points: [
        point(1, d1),
        point(2, d2, flag: lastFlag),
      ],
    );

    test('first rising/falling trend whose latest flag is not NORMAL', () {
      final result = trendHighlight([
        t('STABLE', TrendDirection.stable, 'HIGH'),
        t('UP_NORMAL', TrendDirection.increasing, 'NORMAL'),
        t('DOWN_LOW', TrendDirection.decreasing, 'LOW'),
        t('UP_HIGH', TrendDirection.increasing, 'HIGH'),
      ]);
      expect(result?.code, 'DOWN_LOW');
    });

    test('otherwise the first rising/falling trend', () {
      final result = trendHighlight([
        t('FLUCT', TrendDirection.fluctuating, 'HIGH'),
        t('UP_NORMAL', TrendDirection.increasing, 'NORMAL'),
        t('DOWN_NONE', TrendDirection.decreasing, null),
      ]);
      expect(result?.code, 'UP_NORMAL');
    });

    test('otherwise none', () {
      expect(
        trendHighlight([
          t('STABLE', TrendDirection.stable, 'HIGH'),
          t('UNKNOWN', TrendDirection.unknown, 'LOW'),
        ]),
        isNull,
      );
      expect(trendHighlight(const []), isNull);
    });
  });

  group('flags and legend', () {
    final d = DateTime(2026, 1, 1);

    test('sparkline dots by their own flag; none without flags', () {
      expect(
        trendDotColors(
          trend(
            'HGB',
            direction: TrendDirection.increasing,
            points: [
              point(10.9, d, flag: 'LOW'),
              point(15, d, flag: 'NORMAL'),
              point(16, d),
            ],
          ),
        ),
        [AppColors.low, AppColors.normal, AppColors.neutralMark],
      );
      expect(trendDotColors(trend('A', points: [point(1, d)])), isNull);
    });

    test('points colored by their own flag', () {
      expect(trendFlagColor('HIGH'), AppColors.high);
      expect(trendFlagColor('LOW'), AppColors.low);
      expect(trendFlagColor('NORMAL'), AppColors.normal);
      expect(trendFlagColor(null), AppColors.neutralMark);
      expect(
        trendLastFlagColor(trend('A', points: [point(1, d, flag: 'HIGH')])),
        AppColors.high,
      );
      expect(trendLastFlagColor(trend('A', points: [point(1, d)])), isNull);
    });

    test('legend only when more than one colour is shown', () {
      expect(
        trendLegendItems([
          point(1, d, flag: 'NORMAL'),
          point(2, d, flag: 'NORMAL'),
        ], ar),
        isEmpty,
      );
      final items = trendLegendItems([
        point(1, d, flag: 'NORMAL'),
        point(2, d, flag: 'HIGH'),
      ], ar);
      expect(items.map((i) => i.label), ['ضمن النطاق', 'مرتفع']);
      expect(items.map((i) => i.color), [AppColors.normal, AppColors.high]);
    });
  });

  group('wearable and chat', () {
    test('"Last 7 days" only when true for the data', () {
      final generated = DateTime(2026, 12, 4, 10);
      Trend sensor(List<DateTime> dates) => trend(
        'heartRate',
        category: 'SENSOR',
        points: [for (final d in dates) point(70, d, unit: 'bpm')],
      );
      expect(
        trendsCoverLast7Days([
          sensor([DateTime(2026, 11, 28), DateTime(2026, 12, 4)]),
        ], generated),
        isTrue,
      );
      expect(
        trendsCoverLast7Days([
          sensor([DateTime(2026, 11, 20), DateTime(2026, 12, 4)]),
        ], generated),
        isFalse,
      );
      expect(trendsCoverLast7Days(const [], generated), isFalse);
    });

    test('sensor colours', () {
      expect(trendSensorColor('heartRate'), AppColors.heartRate);
      expect(trendSensorColor('spo2'), AppColors.spo2);
      expect(trendSensorColor('bodyTemperature'), AppColors.temperature);
    });

    test('chat intent asks in the GENERAL context', () {
      final t = trend('LDL', name: 'LDL Cholesterol');
      final intent = trendChatIntent(t, ar);
      expect(intent.contextType, 'GENERAL');
      expect(
        intent.question,
        'ماذا يعني اتجاه ${bidiIsolate('LDL Cholesterol')}؟',
      );
      expect(
        trendChatQuestion(t, en),
        'What does my ${bidiIsolate('LDL Cholesterol')} trend mean?',
      );
    });
  });
}
