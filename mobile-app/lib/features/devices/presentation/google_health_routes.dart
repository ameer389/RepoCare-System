import 'package:go_router/go_router.dart';

import '../../../core/routing/app_router.dart';
import '../data/models/google_health_models.dart';
import 'pages/google_health_page.dart';

// Google Health routes, kept here so tests use the same definitions as the app.
List<RouteBase> googleHealthRoutes() {
  return [
    GoRoute(
      path: AppRoutes.devicesGoogleHealth,
      builder: (_, state) => GoogleHealthPage(
        authorizationResult: GoogleHealthAuthorizationResult.fromQuery(
          state.uri.queryParameters['result'],
        ),
      ),
    ),
    // App return link after Google's consent page:
    // repocare://devices/google-health?result=... arrives with host "devices"
    // and path "/google-health". It carries only a result code (no tokens).
    GoRoute(
      path: AppRoutes.googleHealthReturnLink,
      redirect: (_, state) => Uri(
        path: AppRoutes.devicesGoogleHealth,
        queryParameters: {'result': ?state.uri.queryParameters['result']},
      ).toString(),
    ),
  ];
}
