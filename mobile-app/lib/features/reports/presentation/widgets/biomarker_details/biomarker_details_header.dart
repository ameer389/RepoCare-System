import 'package:flutter/material.dart';

import '../../../../../core/routing/app_router.dart';
import '../../../../../core/widgets/app_page_header.dart';
import '../../../../../core/widgets/bidi_text.dart';

/// Back button and the biomarker name as the small centred title: one line,
/// in the name's own direction so a long English name is cut at its end.
class BiomarkerDetailsHeader extends StatelessWidget {
  const BiomarkerDetailsHeader({
    required this.title,
    required this.reportId,
    super.key,
  });

  final String title;
  final String reportId;

  @override
  Widget build(BuildContext context) {
    return AppPageHeader(
      title: title,
      titleKey: const ValueKey('biomarker-details-title'),
      titleTextDirection: bidiNameDirection(title),
      fallbackRoute: AppRoutes.reportDetails(reportId),
    );
  }
}
