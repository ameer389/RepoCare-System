import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/cache/session_cache.dart';
import '../../../reports/data/models/biomarker_response.dart';
import '../../../reports/presentation/providers/reports_providers.dart';

/// Read-only lookup of one report's biomarkers by code, used by the
/// dashboard "needs attention" cards for reference ranges and panel names.
///
/// Reuses the existing reports repository (`GET /medical-reports/{id}`)
/// without the report-details controller, so it never polls or invalidates
/// other providers. It does not retry: a failure simply hides the range bar
/// (a failed background refresh keeps the bar already shown). Kept in memory
/// for a while after the dashboard closes (see cacheFor).
final dashboardReportBiomarkersProvider = FutureProvider.autoDispose
    .family<Map<String, BiomarkerResponse>, String>((ref, reportId) async {
      ref.cacheFor(screenCacheDuration);
      final report = await ref
          .watch(reportsRepositoryProvider)
          .getReport(reportId);
      return {
        for (final biomarker in report.biomarkers)
          if (biomarker.code.isNotEmpty) biomarker.code: biomarker,
      };
    }, retry: (_, _) => null);
