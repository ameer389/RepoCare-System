import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/ai_chat/presentation/providers/chat_hints_provider.dart';
import 'package:mobile/features/dashboard/data/models/health_summary_model.dart';
import 'package:mobile/features/dashboard/presentation/controllers/dashboard_controller.dart';
import 'package:mobile/features/dashboard/presentation/providers/dashboard_providers.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/presentation/providers/meal_providers.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/presentation/controllers/reports_controller.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';

MedicalReportSummary _report(
  String id, {
  String name = 'Report',
  String status = 'COMPLETED',
  String date = '2026-11-01',
}) => MedicalReportSummary(
  reportId: id,
  reportName: name,
  reportType: 'CBC',
  detectedReportTypes: const ['CBC'],
  status: status,
  reportDate: date,
  uploadedAt: '',
);

MealAnalysis _meal(
  String id,
  DateTime at, {
  int? kcal,
  String status = 'COMPLETED',
}) => MealAnalysis(
  mealId: id,
  status: status,
  detectedFoods: const [],
  createdAt: at,
  updatedAt: at,
  estimatedCalories: kcal,
  riskLevel: 'LOW',
);

class _Reports extends ReportsController {
  _Reports(this.reports);
  final List<MedicalReportSummary>? reports;

  @override
  Future<ReportsState> build() async {
    if (reports == null) throw Exception('offline');
    return ReportsState(reports: reports!);
  }
}

class _Dashboard extends DashboardController {
  _Dashboard(this.score);
  final int? score;

  @override
  Future<DashboardState> build() async => DashboardState(
    healthSummary: HealthSummaryModel(
      overallStatus: 'GOOD',
      latestSummary: '',
      healthScore: score,
    ),
    latestReadings: const [],
  );
}

Future<ChatHints> _hints({
  List<MedicalReportSummary>? reports = const [],
  int? score,
  List<MealAnalysis>? meals = const [],
}) async {
  final container = ProviderContainer(
    overrides: [
      reportsControllerProvider.overrideWith(() => _Reports(reports)),
      dashboardControllerProvider.overrideWith(() => _Dashboard(score)),
      mealUserIdProvider.overrideWithValue('user-1'),
      mealHistoryProvider.overrideWith((ref, uid) async {
        if (meals == null) throw Exception('offline');
        return meals;
      }),
    ],
  );
  addTearDown(container.dispose);
  container.listen(chatHintsProvider, (_, _) {});
  // Let the three sources load (or fail).
  for (var i = 0; i < 5; i++) {
    await Future<void>.delayed(Duration.zero);
  }
  return container.read(chatHintsProvider);
}

void main() {
  test('maps the reports list, health summary and meals history', () async {
    final hints = await _hints(
      reports: [
        _report('old', name: 'lipids', date: '2026-08-01'),
        _report('new', name: 'cbc4', date: '2026-09-30'),
        _report(
          'busy',
          name: 'pending',
          status: 'PROCESSING',
          date: '2026-12-01',
        ),
      ],
      score: 73,
      meals: [
        _meal('m-old', DateTime(2026, 11, 1), kcal: 300),
        _meal('m-new', DateTime(2026, 12, 1), kcal: 420),
        _meal('m-failed', DateTime(2026, 12, 2), status: 'FAILED'),
      ],
    );
    expect(hints.latestReport?.reportId, 'new');
    expect(hints.latestReport?.name, 'cbc4');
    expect(hints.latestReport?.date, DateTime(2026, 9, 30));
    expect(hints.healthScore, 73);
    expect(hints.lastMeal?.mealId, 'm-new');
    expect(hints.lastMeal?.calories, 420);
    expect(hints.reportNames, {
      'old': 'lipids',
      'new': 'cbc4',
      'busy': 'pending',
    });
  });

  test('a failing source only drops its own hint', () async {
    final hints = await _hints(reports: null, score: 64, meals: null);
    expect(hints.latestReport, isNull);
    expect(hints.reportNames, isEmpty);
    expect(hints.lastMeal, isNull);
    expect(hints.healthScore, 64);
  });

  test('no data means no hints', () async {
    final hints = await _hints();
    expect(hints.latestReport, isNull);
    expect(hints.healthScore, isNull);
    expect(hints.lastMeal, isNull);
  });

  test('latestAnalysedReport ignores reports that are not completed', () {
    expect(latestAnalysedReport([_report('a', status: 'FAILED')]), isNull);
  });
}
