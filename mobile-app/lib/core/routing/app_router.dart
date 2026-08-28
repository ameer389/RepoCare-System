import 'package:go_router/go_router.dart';

import '../../features/authentication/presentation/pages/login_page.dart';
import '../../features/dashboard/presentation/pages/dashboard_page.dart';
import '../../features/profile/presentation/pages/profile_page.dart';
import '../../features/reports/presentation/pages/reports_page.dart';
import '../../features/authentication/presentation/pages/splash_page.dart';

abstract final class AppRoutes {
  static const splash = '/splash';
  static const login = '/login';
  static const dashboard = '/dashboard';
  static const reports = '/reports';
  static const profile = '/profile';
}

final GoRouter appRouter = GoRouter(
  initialLocation: AppRoutes.splash,
  routes: [
    GoRoute(path: AppRoutes.splash, builder: (_, _) => const SplashPage()),
    GoRoute(path: AppRoutes.login, builder: (_, _) => const LoginPage()),
    GoRoute(
      path: AppRoutes.dashboard,
      builder: (_, _) => const DashboardPage(),
    ),
    GoRoute(path: AppRoutes.reports, builder: (_, _) => const ReportsPage()),
    GoRoute(path: AppRoutes.profile, builder: (_, _) => const ProfilePage()),
  ],
);
