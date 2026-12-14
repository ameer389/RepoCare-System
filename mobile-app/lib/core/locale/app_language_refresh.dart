import 'dart:async';

import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../features/alerts/presentation/providers/alerts_providers.dart';
import '../../features/dashboard/presentation/providers/dashboard_providers.dart';
import '../../features/dashboard/presentation/providers/dashboard_report_details_provider.dart';
import '../../features/devices/presentation/providers/glucose_data_providers.dart';
import '../../features/meal_analysis/presentation/providers/meal_providers.dart';
import '../../features/reports/presentation/providers/reports_providers.dart';
import '../../features/trends/presentation/providers/trends_providers.dart';

/// Reloads the data whose text the server writes in the request language
/// (dashboard summary, reports and report details with their insight,
/// trends, meals, alerts, glucose comparisons), through the same paths the screens use when the
/// app resumes. No new requests: kept-alive controllers refresh in place
/// (only if they were already loaded), and the per-screen providers are
/// invalidated so the visible ones reload and the cached ones (kept for a
/// while after their screen closes) are dropped and load fresh later.
class LanguageDataRefresher {
  const LanguageDataRefresher(this._ref);

  final Ref _ref;

  void refresh() {
    if (_ref.exists(dashboardControllerProvider)) {
      unawaited(_ref.read(dashboardControllerProvider.notifier).refresh());
    }
    if (_ref.exists(reportsControllerProvider)) {
      unawaited(_ref.read(reportsControllerProvider.notifier).refresh());
    }
    if (_ref.exists(alertsControllerProvider)) {
      unawaited(_ref.read(alertsControllerProvider.notifier).refresh());
    }
    _ref
      ..invalidate(dashboardReportBiomarkersProvider)
      ..invalidate(reportDetailsControllerProvider)
      ..invalidate(trendsControllerProvider)
      ..invalidate(mealHistoryProvider)
      ..invalidate(mealDetailsProvider)
      ..invalidate(glucoseComparisonProvider);
  }
}

final languageDataRefresherProvider = Provider<LanguageDataRefresher>(
  LanguageDataRefresher.new,
);

/// Sits under MaterialApp's localizations and refreshes the server texts
/// (see [LanguageDataRefresher]) once the effective app language changes:
/// after the user picks another language, or the device language changes
/// while the app follows it. The refresh runs after the frame that applied
/// the new locale, so requests already carry the new `Accept-Language`.
class AppLanguageChangeListener extends ConsumerStatefulWidget {
  const AppLanguageChangeListener({required this.child, super.key});

  final Widget child;

  @override
  ConsumerState<AppLanguageChangeListener> createState() =>
      _AppLanguageChangeListenerState();
}

class _AppLanguageChangeListenerState
    extends ConsumerState<AppLanguageChangeListener> {
  String? _languageCode;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final languageCode = Localizations.localeOf(context).languageCode;
    final previous = _languageCode;
    _languageCode = languageCode;
    if (previous == null || previous == languageCode) return;

    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) ref.read(languageDataRefresherProvider).refresh();
    });
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
