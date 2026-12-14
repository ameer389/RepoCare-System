import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../features/alerts/presentation/providers/alerts_providers.dart';
import '../../features/dashboard/presentation/providers/dashboard_providers.dart';
import '../../features/dashboard/presentation/providers/dashboard_report_details_provider.dart';
import '../../features/devices/presentation/providers/glucose_data_providers.dart';
import '../../features/meal_analysis/presentation/providers/meal_providers.dart';
import '../../features/profile/presentation/providers/profile_providers.dart';
import '../../features/reports/presentation/providers/reports_providers.dart';
import '../../features/trends/presentation/providers/trends_providers.dart';
import 'session_cache.dart';

/// Drops the user data kept in memory (see [SessionCacheRef]) when the
/// signed-in account changes: on sign-out, on sign-in and on a switch.
///
/// Caches no screen shows are disposed at once. A screen still open keeps
/// its data until it closes; while signed out, its cache is then dropped
/// instead of kept, so one account's data never reaches the next.
class UserDataReset {
  const UserDataReset(this._ref);

  final Ref _ref;

  void reset({required bool signedIn}) {
    _ref.read(userDataSessionProvider).signedOut = !signedIn;
    _ref
      ..invalidate(dashboardControllerProvider)
      ..invalidate(dashboardHealthSourcesProvider)
      ..invalidate(reportsControllerProvider)
      ..invalidate(alertsControllerProvider)
      ..invalidate(profileControllerProvider)
      ..invalidate(trendsControllerProvider)
      ..invalidate(reportDetailsControllerProvider)
      ..invalidate(dashboardReportBiomarkersProvider)
      ..invalidate(mealHistoryProvider)
      ..invalidate(mealDetailsProvider)
      ..invalidate(glucoseComparisonProvider);
  }
}

final userDataResetProvider = Provider<UserDataReset>(UserDataReset.new);
