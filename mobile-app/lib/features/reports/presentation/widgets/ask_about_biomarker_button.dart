import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/biomarker_response.dart';
import '../controllers/report_details_controller.dart';
import '../report_presentation.dart';

/// Soft "ask about this" button that opens the chat for one biomarker with
/// [biomarkerChatIntent]. Ignores repeated taps while the chat is opening.
class AskAboutBiomarkerButton extends StatefulWidget {
  const AskAboutBiomarkerButton({
    required this.reportId,
    required this.biomarker,
    required this.insightStatus,
    required this.label,
    this.expand = false,
    super.key,
  });

  final String reportId;
  final BiomarkerResponse biomarker;

  /// Decides the chat context: the report insight once it is available.
  final ReportInsightStatus insightStatus;
  final String label;
  final bool expand;

  @override
  State<AskAboutBiomarkerButton> createState() =>
      _AskAboutBiomarkerButtonState();
}

class _AskAboutBiomarkerButtonState extends State<AskAboutBiomarkerButton> {
  bool _opening = false;

  Future<void> _open() async {
    setState(() => _opening = true);
    final intent = biomarkerChatIntent(
      AppLocalizations.of(context),
      reportId: widget.reportId,
      code: widget.biomarker.code,
      displayName: widget.biomarker.displayName,
      flag: widget.biomarker.flag,
      insightAvailable: widget.insightStatus == ReportInsightStatus.available,
    );
    try {
      await context.push(AppRoutes.aiChat, extra: intent);
    } finally {
      if (mounted) setState(() => _opening = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return AppButton(
      label: widget.label,
      icon: Icons.auto_awesome,
      variant: AppButtonVariant.soft,
      dense: true,
      expand: widget.expand,
      onPressed: _opening ? null : _open,
    );
  }
}
