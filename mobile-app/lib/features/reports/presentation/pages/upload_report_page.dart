import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' as intl;

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/upload_medical_report_request.dart';
import '../controllers/upload_report_controller.dart';
import '../providers/reports_providers.dart';
import '../services/report_file_picker.dart';

class UploadReportPage extends ConsumerStatefulWidget {
  const UploadReportPage({super.key, this.initialReportDate});

  final DateTime? initialReportDate;

  @override
  ConsumerState<UploadReportPage> createState() => _UploadReportPageState();
}

class _UploadReportPageState extends ConsumerState<UploadReportPage> {
  final TextEditingController _reportNameController = TextEditingController();
  PickedReportFile? _selectedFile;
  String? _selectedReportType;
  DateTime? _reportDate;
  String? _reportNameError;

  @override
  void initState() {
    super.initState();
    _reportDate = widget.initialReportDate;
  }

  @override
  void dispose() {
    _reportNameController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final uploadState = ref.watch(uploadReportControllerProvider);

    return Scaffold(
      extendBody: true,
      backgroundColor: AppColors.background,
      body: Stack(
        children: [
          Positioned.fill(
            child: SafeArea(
              child: ListView(
                padding: const EdgeInsets.fromLTRB(
                  AppSpacing.md,
                  AppSpacing.md,
                  AppSpacing.md,
                  144,
                ),
                children: [
                  const _UploadHeader(),
                  const SizedBox(height: AppSpacing.md),
                  _FileSelectionCard(
                    file: _selectedFile,
                    onPickFile: _pickFile,
                    onRemoveFile: () => setState(() => _selectedFile = null),
                  ),
                  const SizedBox(height: AppSpacing.md),
                  _ReportTypeSection(
                    selectedType: _selectedReportType,
                    onSelected: (value) {
                      setState(() => _selectedReportType = value);
                    },
                  ),
                  const SizedBox(height: AppSpacing.md),
                  _ReportDateSection(
                    reportDate: _reportDate,
                    onSelectDate: _selectDate,
                  ),
                  const SizedBox(height: AppSpacing.md),
                  _ReportNameSection(
                    controller: _reportNameController,
                    errorText: _reportNameError,
                    onChanged: () => setState(() => _reportNameError = null),
                  ),
                  const SizedBox(height: AppSpacing.md),
                  const _PrivacyNote(),
                  const SizedBox(height: AppSpacing.md),
                  _UploadSubmitButton(
                    isSubmitting: uploadState.isSubmitting,
                    onPressed: () => _submit(uploadState),
                  ),
                ],
              ),
            ),
          ),
          PositionedDirectional(
            start: AppSpacing.navHorizontalInset,
            end: AppSpacing.navHorizontalInset,
            bottom:
                MediaQuery.paddingOf(context).bottom +
                AppSpacing.navBottomInset,
            child: const DashboardBottomNavigation(
              activeTab: DashboardBottomNavTab.reports,
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _pickFile() async {
    final l10n = AppLocalizations.of(context);
    final file = await ref.read(reportFilePickerProvider).pickReportFile();
    if (!mounted || file == null) {
      return;
    }

    if (!_isSupportedExtension(file.extension)) {
      _showMessage(l10n.pleaseSelectPdfJpgJpegPngFile);
      return;
    }
    if (!_hasSupportedSignature(file)) {
      _showMessage(l10n.pleaseSelectPdfJpgJpegPngFile);
      return;
    }

    setState(() => _selectedFile = file);
  }

  Future<void> _selectDate() async {
    final today = _dateOnly(ref.read(currentDateProvider));
    final initialDate = _reportDate == null || _reportDate!.isAfter(today)
        ? today
        : _reportDate!;
    final pickedDate = await showDatePicker(
      context: context,
      initialDate: initialDate,
      firstDate: DateTime(1900),
      lastDate: today,
    );

    if (!mounted || pickedDate == null) {
      return;
    }

    setState(() => _reportDate = _dateOnly(pickedDate));
  }

  Future<void> _submit(UploadReportSubmissionState uploadState) async {
    if (uploadState.isSubmitting) {
      return;
    }

    final l10n = AppLocalizations.of(context);
    final file = _selectedFile;
    final reportType = _selectedReportType;
    final reportDate = _reportDate;
    final today = _dateOnly(ref.read(currentDateProvider));

    if (file == null) {
      _showMessage(l10n.pleaseSelectSupportedFile);
      return;
    }
    if (!_isSupportedExtension(file.extension)) {
      _showMessage(l10n.pleaseSelectPdfJpgJpegPngFile);
      return;
    }
    if (!_hasSupportedSignature(file)) {
      _showMessage(l10n.pleaseSelectPdfJpgJpegPngFile);
      return;
    }
    if (_reportNameController.text.trim().length > 100) {
      setState(() => _reportNameError = l10n.reportNameTooLong);
      return;
    }
    if (reportType == null) {
      _showMessage(l10n.pleaseSelectReportType);
      return;
    }
    if (reportDate == null) {
      _showMessage(l10n.pleaseSelectReportDate);
      return;
    }
    if (_dateOnly(reportDate).isAfter(today)) {
      _showMessage(l10n.futureDatesNotAllowed);
      return;
    }

    final response = await ref
        .read(uploadReportControllerProvider.notifier)
        .submit(
          UploadMedicalReportRequest(
            file: MedicalReportUploadFile(
              fileName: file.name,
              path: file.path,
              bytes: file.bytes,
            ),
            reportType: reportType,
            reportDate: _formatBackendDate(reportDate),
            reportName: _reportNameController.text,
          ),
        );

    if (!mounted) {
      return;
    }

    if (response != null) {
      _showMessage(l10n.reportUploadedSuccessfullyProcessingStarted);
      context.go(AppRoutes.reports);
      return;
    }

    final failureKind = ref.read(uploadReportControllerProvider).failureKind;
    if (failureKind == UploadReportFailureKind.reportNameInvalid) {
      setState(() => _reportNameError = l10n.reportNameTooLong);
      return;
    }
    _showMessage(_failureMessage(failureKind, l10n));
  }

  void _showMessage(String message) {
    ScaffoldMessenger.of(
      context,
    ).showSnackBar(SnackBar(content: Text(message)));
  }
}

class _UploadHeader extends StatelessWidget {
  const _UploadHeader();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Container(
      height: 58,
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.xs),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          colors: [AppColors.sky, AppColors.blue],
          begin: Alignment.centerLeft,
          end: Alignment.centerRight,
        ),
        borderRadius: BorderRadius.circular(28),
        boxShadow: AppShadows.card,
      ),
      child: Row(
        children: [
          Container(
            width: 48,
            height: 48,
            decoration: BoxDecoration(
              color: Colors.white.withValues(alpha: 0.14),
              shape: BoxShape.circle,
            ),
            child: IconButton(
              tooltip: l10n.backTooltip,
              onPressed: () {
                if (context.canPop()) {
                  context.pop();
                } else {
                  context.go(AppRoutes.reports);
                }
              },
              icon: const BackButtonIcon(),
              color: Colors.white,
            ),
          ),
          const SizedBox(width: AppSpacing.xs),
          Expanded(
            child: Text(
              l10n.uploadReport,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.titleMedium?.copyWith(
                color: Colors.white,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _FileSelectionCard extends StatelessWidget {
  const _FileSelectionCard({
    required this.file,
    required this.onPickFile,
    required this.onRemoveFile,
  });

  final PickedReportFile? file;
  final VoidCallback onPickFile;
  final VoidCallback onRemoveFile;

  @override
  Widget build(BuildContext context) {
    final selectedFile = file;

    return CustomPaint(
      painter: _DashedBorderPainter(
        color: AppColors.sky.withValues(alpha: 0.42),
        radius: AppRadius.lg,
      ),
      child: Material(
        color: const Color(0xFFF8FBFF),
        borderRadius: BorderRadius.circular(AppRadius.lg),
        child: InkWell(
          key: const ValueKey('upload-file-area'),
          onTap: selectedFile == null ? onPickFile : null,
          borderRadius: BorderRadius.circular(AppRadius.lg),
          child: Container(
            constraints: BoxConstraints(
              minHeight: selectedFile == null ? 176 : 150,
            ),
            padding: const EdgeInsets.all(AppSpacing.md),
            child: selectedFile == null
                ? const _EmptyFileSelection()
                : _SelectedFileSelection(
                    file: selectedFile,
                    onChangeFile: onPickFile,
                    onRemoveFile: onRemoveFile,
                  ),
          ),
        ),
      ),
    );
  }
}

class _EmptyFileSelection extends StatelessWidget {
  const _EmptyFileSelection();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        Container(
          width: 52,
          height: 52,
          decoration: BoxDecoration(
            color: AppColors.blue,
            borderRadius: BorderRadius.circular(AppRadius.md),
            boxShadow: AppShadows.card,
          ),
          child: const Icon(Icons.upload_rounded, color: Colors.white),
        ),
        const SizedBox(height: AppSpacing.md),
        Text(
          l10n.choosePdfOrImage,
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.titleSmall?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w700,
          ),
        ),
        const SizedBox(height: AppSpacing.xs),
        Text(
          l10n.supportedReportFileTypes,
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.bodySmall?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w700,
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        Row(
          children: [
            Expanded(
              child: _FileTypeIndicator(
                icon: Icons.insert_drive_file_outlined,
                label: l10n.pdf,
              ),
            ),
            const SizedBox(width: AppSpacing.sm),
            Expanded(
              child: _FileTypeIndicator(
                icon: Icons.image_outlined,
                label: l10n.image,
              ),
            ),
          ],
        ),
      ],
    );
  }
}

class _SelectedFileSelection extends StatelessWidget {
  const _SelectedFileSelection({
    required this.file,
    required this.onChangeFile,
    required this.onRemoveFile,
  });

  final PickedReportFile file;
  final VoidCallback onChangeFile;
  final VoidCallback onRemoveFile;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      mainAxisAlignment: MainAxisAlignment.center,
      children: [
        Container(
          width: 52,
          height: 52,
          decoration: BoxDecoration(
            color: const Color(0xFFEAF4FF),
            borderRadius: BorderRadius.circular(AppRadius.md),
          ),
          child: Icon(
            _isImageExtension(file.extension)
                ? Icons.image_outlined
                : Icons.picture_as_pdf_outlined,
            color: AppColors.blue,
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        Text(
          file.name,
          key: const ValueKey('selected-report-file-name'),
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          textAlign: TextAlign.center,
          style: Theme.of(context).textTheme.titleSmall?.copyWith(
            color: AppColors.textPrimary,
            fontWeight: FontWeight.w700,
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        Wrap(
          spacing: AppSpacing.sm,
          alignment: WrapAlignment.center,
          children: [
            TextButton.icon(
              key: const ValueKey('change-report-file-button'),
              onPressed: onChangeFile,
              icon: const Icon(Icons.swap_horiz_rounded),
              label: Text(l10n.changeFile),
            ),
            TextButton.icon(
              key: const ValueKey('remove-report-file-button'),
              onPressed: onRemoveFile,
              icon: const Icon(Icons.close_rounded),
              label: Text(l10n.removeFile),
            ),
          ],
        ),
      ],
    );
  }
}

class _FileTypeIndicator extends StatelessWidget {
  const _FileTypeIndicator({required this.icon, required this.label});

  final IconData icon;
  final String label;

  @override
  Widget build(BuildContext context) {
    return Container(
      height: 44,
      alignment: Alignment.center,
      decoration: BoxDecoration(
        color: const Color(0xFFEAF4FF),
        borderRadius: BorderRadius.circular(AppRadius.md),
      ),
      child: Row(
        mainAxisAlignment: MainAxisAlignment.center,
        children: [
          Icon(icon, size: 16, color: AppColors.blue),
          const SizedBox(width: AppSpacing.xs),
          Flexible(
            child: Text(
              label,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: AppColors.blue,
                fontWeight: FontWeight.w700,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _ReportTypeSection extends StatelessWidget {
  const _ReportTypeSection({
    required this.selectedType,
    required this.onSelected,
  });

  final String? selectedType;
  final ValueChanged<String> onSelected;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final options = _reportTypeOptions(l10n);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _RequiredLabel(label: l10n.reportType),
        const SizedBox(height: 2),
        Text(
          l10n.chooseClosestReportType,
          style: Theme.of(context).textTheme.bodySmall?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w600,
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        Container(
          width: double.infinity,
          padding: const EdgeInsets.all(AppSpacing.sm),
          decoration: BoxDecoration(
            color: Colors.white,
            borderRadius: BorderRadius.circular(AppRadius.lg),
            border: Border.all(color: const Color(0xFFE8F0F8)),
            boxShadow: AppShadows.card,
          ),
          child: Wrap(
            spacing: AppSpacing.sm,
            runSpacing: AppSpacing.sm,
            children: [
              for (final option in options)
                ChoiceChip(
                  key: ValueKey('report-type-${option.value}'),
                  label: Text(option.label),
                  selected: selectedType == option.value,
                  onSelected: (_) => onSelected(option.value),
                  selectedColor: AppColors.blue.withValues(alpha: 0.16),
                  backgroundColor: AppColors.surface,
                  side: BorderSide(
                    color: selectedType == option.value
                        ? AppColors.blue
                        : const Color(0xFFD7E2EE),
                  ),
                  labelStyle: Theme.of(context).textTheme.labelMedium?.copyWith(
                    color: selectedType == option.value
                        ? AppColors.blue
                        : AppColors.textPrimary,
                    fontWeight: FontWeight.w700,
                  ),
                ),
            ],
          ),
        ),
      ],
    );
  }
}

class _ReportDateSection extends StatelessWidget {
  const _ReportDateSection({
    required this.reportDate,
    required this.onSelectDate,
  });

  final DateTime? reportDate;
  final VoidCallback onSelectDate;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final selectedDate = reportDate;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _RequiredLabel(label: l10n.reportDate),
        const SizedBox(height: 2),
        Text(
          l10n.reportDateHelper,
          style: Theme.of(context).textTheme.bodySmall?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w600,
          ),
        ),
        const SizedBox(height: AppSpacing.sm),
        Material(
          color: Colors.white,
          borderRadius: BorderRadius.circular(AppRadius.lg),
          child: InkWell(
            key: const ValueKey('report-date-field'),
            onTap: onSelectDate,
            borderRadius: BorderRadius.circular(AppRadius.lg),
            child: Container(
              height: 56,
              padding: const EdgeInsets.symmetric(horizontal: AppSpacing.md),
              decoration: BoxDecoration(
                color: Colors.white,
                borderRadius: BorderRadius.circular(AppRadius.lg),
                border: Border.all(color: const Color(0xFFE2EAF4)),
                boxShadow: AppShadows.card,
              ),
              child: Row(
                children: [
                  Expanded(
                    child: Text(
                      selectedDate == null
                          ? l10n.selectDate
                          : intl.DateFormat.yMMMd(
                              l10n.localeName,
                            ).format(selectedDate),
                      style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                        color: selectedDate == null
                            ? AppColors.textSecondary
                            : AppColors.textPrimary,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                  ),
                  const Icon(
                    Icons.calendar_today_outlined,
                    color: AppColors.textSecondary,
                    size: 18,
                  ),
                ],
              ),
            ),
          ),
        ),
      ],
    );
  }
}

class _ReportNameSection extends StatelessWidget {
  const _ReportNameSection({
    required this.controller,
    this.errorText,
    required this.onChanged,
  });

  final TextEditingController controller;
  final String? errorText;
  final VoidCallback onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _OptionalLabel(label: l10n.reportName),
        const SizedBox(height: AppSpacing.sm),
        Container(
          padding: const EdgeInsets.all(AppSpacing.sm),
          decoration: BoxDecoration(
            color: Colors.white,
            borderRadius: BorderRadius.circular(AppRadius.lg),
            border: Border.all(color: const Color(0xFFE8F0F8)),
            boxShadow: AppShadows.card,
          ),
          child: TextField(
            key: const ValueKey('report-name-field'),
            controller: controller,
            maxLength: 100,
            onChanged: (_) => onChanged(),
            textInputAction: TextInputAction.done,
            style: Theme.of(context).textTheme.bodyMedium?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w700,
            ),
            decoration: InputDecoration(
              hintText: l10n.reportNameHint,
              errorText: errorText,
              hintStyle: Theme.of(context).textTheme.bodyMedium?.copyWith(
                color: const Color(0xFF9AAEC2),
                fontWeight: FontWeight.w600,
              ),
              filled: true,
              fillColor: const Color(0xFFFBFDFF),
              contentPadding: const EdgeInsets.symmetric(
                horizontal: AppSpacing.md,
                vertical: AppSpacing.md,
              ),
              enabledBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(AppRadius.md),
                borderSide: const BorderSide(color: Color(0xFFE2EAF4)),
              ),
              focusedBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(AppRadius.md),
                borderSide: const BorderSide(color: AppColors.sky, width: 1.2),
              ),
              border: OutlineInputBorder(
                borderRadius: BorderRadius.circular(AppRadius.md),
                borderSide: const BorderSide(color: Color(0xFFE2EAF4)),
              ),
            ),
          ),
        ),
        Text(
          l10n.reportPdfPageGuidance,
          style: const TextStyle(color: AppColors.textSecondary, fontSize: 12),
        ),
      ],
    );
  }
}

class _PrivacyNote extends StatelessWidget {
  const _PrivacyNote();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Icon(
          Icons.shield_outlined,
          color: AppColors.textSecondary,
          size: 14,
        ),
        const SizedBox(width: AppSpacing.sm),
        Expanded(
          child: Text(
            l10n.reportUploadPrivacyNote,
            style: Theme.of(context).textTheme.bodySmall?.copyWith(
              color: AppColors.textSecondary,
              fontWeight: FontWeight.w600,
            ),
          ),
        ),
      ],
    );
  }
}

class _UploadSubmitButton extends StatelessWidget {
  const _UploadSubmitButton({
    required this.isSubmitting,
    required this.onPressed,
  });

  final bool isSubmitting;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return SizedBox(
      height: 56,
      width: double.infinity,
      child: FilledButton.icon(
        key: const ValueKey('submit-upload-report-button'),
        onPressed: isSubmitting ? null : onPressed,
        style: FilledButton.styleFrom(
          backgroundColor: AppColors.blue,
          foregroundColor: Colors.white,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(AppRadius.md),
          ),
        ),
        icon: isSubmitting
            ? const SizedBox(
                width: 18,
                height: 18,
                child: CircularProgressIndicator(
                  strokeWidth: 2,
                  color: Colors.white,
                ),
              )
            : const Icon(Icons.upload_rounded, size: 20),
        label: Text(
          l10n.uploadReportButton,
          style: const TextStyle(fontWeight: FontWeight.w700),
        ),
      ),
    );
  }
}

class _OptionalLabel extends StatelessWidget {
  const _OptionalLabel({required this.label});

  final String label;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      children: [
        Flexible(
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: Theme.of(context).textTheme.titleSmall?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
        const SizedBox(width: AppSpacing.xs),
        Text(
          l10n.optionalLabel,
          style: Theme.of(context).textTheme.labelSmall?.copyWith(
            color: AppColors.textSecondary,
            fontWeight: FontWeight.w700,
          ),
        ),
      ],
    );
  }
}

class _RequiredLabel extends StatelessWidget {
  const _RequiredLabel({required this.label});

  final String label;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Row(
      children: [
        Flexible(
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: Theme.of(context).textTheme.titleSmall?.copyWith(
              color: AppColors.textPrimary,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
        const SizedBox(width: AppSpacing.xs),
        Text(
          l10n.requiredLabel,
          style: Theme.of(context).textTheme.labelSmall?.copyWith(
            color: const Color(0xFFE91E63),
            fontWeight: FontWeight.w700,
          ),
        ),
      ],
    );
  }
}

class _DashedBorderPainter extends CustomPainter {
  const _DashedBorderPainter({required this.color, required this.radius});

  final Color color;
  final double radius;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1;
    final path = Path()
      ..addRRect(
        RRect.fromRectAndRadius(Offset.zero & size, Radius.circular(radius)),
      );

    for (final metric in path.computeMetrics()) {
      double distance = 0;
      while (distance < metric.length) {
        canvas.drawPath(metric.extractPath(distance, distance + 5), paint);
        distance += 10;
      }
    }
  }

  @override
  bool shouldRepaint(covariant _DashedBorderPainter oldDelegate) {
    return oldDelegate.color != color || oldDelegate.radius != radius;
  }
}

class _ReportTypeOption {
  const _ReportTypeOption({required this.value, required this.label});

  final String value;
  final String label;
}

List<_ReportTypeOption> _reportTypeOptions(AppLocalizations l10n) {
  return [
    _ReportTypeOption(value: 'CBC', label: l10n.completeBloodCount),
    _ReportTypeOption(value: 'LFT', label: l10n.liverFunction),
    _ReportTypeOption(value: 'KFT', label: l10n.kidneyFunction),
    _ReportTypeOption(value: 'LIPID_PROFILE', label: l10n.lipidProfile),
    _ReportTypeOption(value: 'BLOOD_GLUCOSE', label: l10n.bloodGlucose),
    _ReportTypeOption(value: 'MIXED', label: l10n.mixedMultipleTests),
  ];
}

bool _isSupportedExtension(String extension) {
  return const {'pdf', 'jpg', 'jpeg', 'png'}.contains(extension.toLowerCase());
}

bool _hasSupportedSignature(PickedReportFile file) {
  final bytes = file.bytes;
  if (bytes == null) return true;
  final ext = file.extension.toLowerCase();
  if (ext == 'pdf') {
    for (var i = 0; i + 4 < bytes.length && i < 1024; i++) {
      if (bytes[i] == 0x25 &&
          bytes[i + 1] == 0x50 &&
          bytes[i + 2] == 0x44 &&
          bytes[i + 3] == 0x46 &&
          bytes[i + 4] == 0x2d) {
        return true;
      }
    }
    return false;
  }
  if (ext == 'png') {
    return bytes.length >= 8 &&
        bytes[0] == 0x89 &&
        bytes[1] == 0x50 &&
        bytes[2] == 0x4e &&
        bytes[3] == 0x47;
  }
  return bytes.length >= 3 &&
      bytes[0] == 0xff &&
      bytes[1] == 0xd8 &&
      bytes[2] == 0xff;
}

bool _isImageExtension(String extension) {
  return const {'jpg', 'jpeg', 'png'}.contains(extension.toLowerCase());
}

DateTime _dateOnly(DateTime value) {
  return DateTime(value.year, value.month, value.day);
}

String _formatBackendDate(DateTime value) {
  final date = _dateOnly(value);
  final month = date.month.toString().padLeft(2, '0');
  final day = date.day.toString().padLeft(2, '0');
  return '${date.year}-$month-$day';
}

String _failureMessage(UploadReportFailureKind? kind, AppLocalizations l10n) {
  return switch (kind) {
    UploadReportFailureKind.fileTooLarge => l10n.fileTooLarge,
    UploadReportFailureKind.reportNameInvalid => l10n.reportNameTooLong,
    UploadReportFailureKind.timeout => l10n.unableToUploadReportTryAgain,
    UploadReportFailureKind.invalidRequest => l10n.unableToUploadReport,
    UploadReportFailureKind.authenticationRequired => l10n.unableToUploadReport,
    UploadReportFailureKind.unauthorized => l10n.unableToUploadReport,
    UploadReportFailureKind.unknown => l10n.unableToUploadReportTryAgain,
    null => l10n.unableToUploadReportTryAgain,
  };
}
