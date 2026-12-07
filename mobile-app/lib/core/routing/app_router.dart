import 'package:flutter/foundation.dart';
import 'package:go_router/go_router.dart';

import '../dev/design_system_preview_page.dart';
import '../lifecycle/route_lifecycle_listener.dart';
import '../../features/alerts/presentation/pages/alerts_page.dart';
import '../../features/ai_chat/presentation/pages/ai_chat_page.dart';
import '../../features/ai_chat/presentation/pages/chat_history_page.dart';
import '../../features/ai_chat/presentation/controllers/chat_controller.dart';
import '../../features/authentication/presentation/pages/consent_page.dart';
import '../../features/authentication/presentation/pages/login_page.dart';
import '../../features/authentication/presentation/pages/register_account_page.dart';
import '../../features/authentication/presentation/pages/register_health_page.dart';
import '../../features/authentication/presentation/pages/register_personal_page.dart';
import '../../features/authentication/presentation/pages/splash_page.dart';
import '../../features/dashboard/presentation/pages/dashboard_page.dart';
import '../../features/dashboard/presentation/pages/health_score_details_page.dart';
import '../../features/meal_analysis/presentation/pages/meal_analysis_page.dart';
import '../../features/meal_analysis/presentation/pages/meal_details_page.dart';
import '../../features/devices/presentation/pages/carelink_export_guide_page.dart';
import '../../features/devices/presentation/pages/carelink_import_page.dart';
import '../../features/devices/presentation/pages/devices_page.dart';
import '../../features/devices/presentation/google_health_routes.dart';
import '../../features/devices/data/models/glucose_meal_models.dart';
import '../../features/devices/presentation/pages/glucose_comparison_page.dart';
import '../../features/devices/presentation/pages/glucose_data_sources_page.dart';
import '../../features/devices/presentation/pages/glucose_insights_page.dart';
import '../../features/devices/presentation/pages/log_meal_page.dart';
import '../../features/devices/presentation/pages/meal_detail_page.dart';
import '../../features/devices/presentation/pages/my_meals_page.dart';
import '../../features/devices/presentation/pages/nightscout_setup_guide_page.dart';
import '../../features/devices/presentation/pages/repocare_band_page.dart';
import '../../features/legal/presentation/pages/privacy_policy_page.dart';
import '../../features/profile/presentation/pages/edit_profile_page.dart';
import '../../features/profile/presentation/pages/profile_page.dart';
import '../../features/reports/presentation/pages/report_details_page.dart';
import '../../features/reports/presentation/pages/report_file_viewer_page.dart';
import '../../features/reports/presentation/pages/reports_page.dart';
import '../../features/reports/presentation/pages/upload_report_page.dart';
import '../../features/trends/presentation/pages/trends_page.dart';
import '../../features/trends/presentation/pages/trend_details_page.dart';

// Defines route paths so navigation uses the same values everywhere.
abstract final class AppRoutes {
  static const splash = '/splash';
  static const login = '/login';
  static const registerAccount = '/register/account';
  static const registerPersonal = '/register/personal';
  static const registerHealth = '/register/health';
  static const consent = '/consent';

  /// Bundled privacy policy. Open before and after sign-in (the router has
  /// no auth redirect).
  static const privacyPolicy = '/privacy-policy';
  static const dashboard = '/dashboard';
  static const meals = '/meals';
  static const mealDetailsPath = '/meals/:mealId';
  static String mealDetails(String id) => '/meals/${Uri.encodeComponent(id)}';
  static const healthScoreDetails = '/health-score';
  static const alerts = '/alerts';
  static const aiChat = '/ai-chat';
  static const aiChatHistory = '/ai-chat/history';
  static const aiChatSessionPath = '/ai-chat/sessions/:sessionId';
  static String aiChatSession(String id) =>
      '/ai-chat/sessions/${Uri.encodeComponent(id)}';
  static const reports = '/reports';
  static const trends = '/trends';
  static const trendDetailsPath = '/trends/:trendId';
  static const reportsUpload = '/reports/upload';
  static const reportDetailsPath = '/reports/:reportId';
  static const reportBiomarkerDetailsPath =
      '/reports/:reportId/biomarkers/:biomarkerCode';
  static const reportFilePath = '/reports/:reportId/file';
  static const profile = '/profile';
  static const profileEdit = '/profile/edit';
  static const devices = '/devices';
  static const devicesGoogleHealth = '/devices/google-health';
  static const googleHealthReturnLink = '/google-health';
  static const devicesRepoCareBand = '/devices/repocare-band';
  static const devicesGlucoseInsights = '/devices/glucose-insights';
  static const devicesGlucoseInsightsGuide =
      '/devices/glucose-insights/setup-guide';
  static const devicesGlucoseInsightsImport =
      '/devices/glucose-insights/import-carelink';
  static const devicesGlucoseInsightsCareLinkGuide =
      '/devices/glucose-insights/carelink-guide';
  static const devicesGlucoseInsightsSources =
      '/devices/glucose-insights/sources';
  static const devicesGlucoseInsightsCompare =
      '/devices/glucose-insights/compare';
  static const devicesGlucoseMeals = '/devices/glucose-insights/meals';
  static const devicesGlucoseMealsLog = '/devices/glucose-insights/meals/log';
  static const devicesGlucoseMealDetailPath =
      '/devices/glucose-insights/meals/logs/:logId';

  /// Debug-only design-system preview. Not registered in release builds.
  static const devDesignSystem = '/dev/design-system';

  static String reportDetails(String reportId) => '/reports/$reportId';
  static String trendDetails(String trendId) =>
      '/trends/${Uri.encodeComponent(trendId)}';
  static String reportBiomarkerDetails(String reportId, String biomarkerCode) =>
      '/reports/$reportId/biomarkers/${Uri.encodeComponent(biomarkerCode)}';
  static String reportFile(String reportId) => '/reports/$reportId/file';
  static String devicesGlucoseMealDetail(String logId) =>
      '/devices/glucose-insights/meals/logs/${Uri.encodeComponent(logId)}';
}

// Connects app routes to their Flutter pages.
final GoRouter appRouter = GoRouter(
  initialLocation: AppRoutes.splash,
  observers: [appRouteObserver],
  routes: [
    GoRoute(path: AppRoutes.splash, builder: (_, _) => const SplashPage()),
    GoRoute(path: AppRoutes.login, builder: (_, _) => const LoginPage()),
    GoRoute(
      path: AppRoutes.registerAccount,
      builder: (_, _) => const RegisterAccountPage(),
    ),
    GoRoute(
      path: AppRoutes.registerPersonal,
      builder: (_, _) => const RegisterPersonalPage(),
    ),
    GoRoute(
      path: AppRoutes.registerHealth,
      builder: (_, _) => const RegisterHealthPage(),
    ),
    GoRoute(path: AppRoutes.consent, builder: (_, _) => const ConsentPage()),
    GoRoute(
      path: AppRoutes.privacyPolicy,
      builder: (_, _) => const PrivacyPolicyPage(),
    ),
    GoRoute(
      path: AppRoutes.dashboard,
      builder: (_, _) => const DashboardPage(),
    ),
    GoRoute(path: AppRoutes.meals, builder: (_, _) => const MealAnalysisPage()),
    GoRoute(
      path: AppRoutes.mealDetailsPath,
      builder: (_, state) =>
          MealDetailsPage(mealId: state.pathParameters['mealId'] ?? ''),
    ),
    GoRoute(
      path: AppRoutes.healthScoreDetails,
      builder: (_, _) => const HealthScoreDetailsPage(),
    ),
    GoRoute(
      path: AppRoutes.alerts,
      builder: (_, state) =>
          AlertsPage(highlightAlertId: state.uri.queryParameters['alertId']),
    ),
    GoRoute(path: AppRoutes.reports, builder: (_, _) => const ReportsPage()),
    GoRoute(
      path: AppRoutes.aiChat,
      builder: (_, state) => AiChatPage(
        intent: state.extra is ChatLaunchIntent
            ? state.extra as ChatLaunchIntent
            : null,
      ),
    ),
    GoRoute(
      path: AppRoutes.aiChatHistory,
      builder: (_, _) => const ChatHistoryPage(),
    ),
    GoRoute(
      path: AppRoutes.aiChatSessionPath,
      builder: (_, state) =>
          AiChatPage(sessionId: state.pathParameters['sessionId']),
    ),
    GoRoute(path: AppRoutes.trends, builder: (_, _) => const TrendsPage()),
    GoRoute(
      path: AppRoutes.trendDetailsPath,
      builder: (_, state) =>
          TrendDetailsPage(trendId: state.pathParameters['trendId'] ?? ''),
    ),
    GoRoute(
      path: AppRoutes.reportsUpload,
      builder: (_, _) => const UploadReportPage(),
    ),
    GoRoute(
      path: AppRoutes.reportFilePath,
      builder: (_, state) => ReportFileViewerPage(
        reportId: state.pathParameters['reportId'] ?? '',
      ),
    ),
    GoRoute(
      path: AppRoutes.reportBiomarkerDetailsPath,
      builder: (_, state) => BiomarkerDetailsPage(
        reportId: state.pathParameters['reportId'] ?? '',
        biomarkerCode: state.pathParameters['biomarkerCode'] ?? '',
      ),
    ),
    GoRoute(
      path: AppRoutes.reportDetailsPath,
      builder: (_, state) =>
          ReportDetailsPage(reportId: state.pathParameters['reportId'] ?? ''),
    ),
    GoRoute(path: AppRoutes.profile, builder: (_, _) => const ProfilePage()),
    GoRoute(
      path: AppRoutes.profileEdit,
      builder: (_, _) => const EditProfilePage(),
    ),
    GoRoute(path: AppRoutes.devices, builder: (_, _) => const DevicesPage()),
    ...googleHealthRoutes(),
    GoRoute(
      path: AppRoutes.devicesRepoCareBand,
      builder: (_, _) => const RepoCareBandPage(),
    ),
    GoRoute(
      path: AppRoutes.devicesGlucoseInsights,
      builder: (_, _) => const GlucoseInsightsPage(),
    ),
    GoRoute(
      path: AppRoutes.devicesGlucoseInsightsSources,
      builder: (_, _) => const GlucoseDataSourcesPage(),
    ),
    GoRoute(
      path: AppRoutes.devicesGlucoseInsightsCompare,
      builder: (_, _) => const GlucoseComparisonPage(),
    ),
    GoRoute(
      path: AppRoutes.devicesGlucoseInsightsGuide,
      builder: (_, _) => const NightscoutSetupGuidePage(),
    ),
    GoRoute(
      path: AppRoutes.devicesGlucoseInsightsImport,
      builder: (_, _) => const CareLinkImportPage(),
    ),
    GoRoute(
      path: AppRoutes.devicesGlucoseInsightsCareLinkGuide,
      builder: (_, _) => const CareLinkExportGuidePage(),
    ),
    GoRoute(
      path: AppRoutes.devicesGlucoseMeals,
      builder: (_, _) => const MyMealsPage(),
    ),
    GoRoute(
      path: AppRoutes.devicesGlucoseMealsLog,
      builder: (_, state) => LogMealPage(
        suggestion: state.extra is MealSuggestion
            ? state.extra! as MealSuggestion
            : null,
      ),
    ),
    GoRoute(
      path: AppRoutes.devicesGlucoseMealDetailPath,
      builder: (_, state) =>
          MealDetailPage(logId: state.pathParameters['logId'] ?? ''),
    ),
    // Debug builds only: kDebugMode is a compile-time constant, so this route
    // (and the preview page) is tree-shaken out of release builds.
    if (kDebugMode)
      GoRoute(
        path: AppRoutes.devDesignSystem,
        builder: (_, _) => const DesignSystemPreviewPage(),
      ),
  ],
);
