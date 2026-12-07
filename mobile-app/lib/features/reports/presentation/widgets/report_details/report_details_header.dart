import 'package:flutter/material.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/widgets/app_page_header.dart';
import '../../../../../l10n/app_localizations.dart';

/// Back button and the small centred "Report results" title.
class ReportDetailsHeader extends StatelessWidget {
  const ReportDetailsHeader({super.key});

  @override
  Widget build(BuildContext context) {
    return AppPageHeader(
      key: const ValueKey('report-details-header'),
      title: AppLocalizations.of(context).reportResults,
      fallbackRoute: AppRoutes.reports,
    );
  }
}
