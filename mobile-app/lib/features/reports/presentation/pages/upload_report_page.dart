import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_choice_chip.dart';
import '../../../../core/widgets/app_icon_tile.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_text_field.dart';
import '../../../../core/widgets/bidi_text.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import '../../data/models/upload_medical_report_request.dart';
import '../controllers/upload_report_controller.dart';
import '../providers/reports_providers.dart';
import '../report_formatting.dart';
import '../report_presentation.dart';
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

  /// The required fields are filled in; the remaining rules are checked on
  /// submit (see [_submit]).
  bool get _canSubmit =>
      _selectedFile != null &&
      _selectedReportType != null &&
      _reportDate != null;

  @override
  Widget build(BuildContext context) {
    final uploadState = ref.watch(uploadReportControllerProvider);
    // Read above the Scaffold, which removes the keyboard inset for its body.
    final keyboardOpen = MediaQuery.viewInsetsOf(context).bottom > 0;

    return Scaffold(
      extendBody: true,
      backgroundColor: AppColors.background,
      body: Stack(
        children: [
          Positioned.fill(
            child: SafeArea(
              bottom: false,
              child: Column(
                children: [
                  Expanded(
                    child: SingleChildScrollView(
                      key: const ValueKey('upload-report-list'),
                      padding: const EdgeInsets.fromLTRB(
                        AppSpacing.screenPadding,
                        AppSpacing.md,
                        AppSpacing.screenPadding,
                        AppSpacing.lg,
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          AppPageHeader(
                            key: const ValueKey('upload-report-header'),
                            title: AppLocalizations.of(context).uploadReport,
                            fallbackRoute: AppRoutes.reports,
                          ),
                          const SizedBox(height: AppSpacing.lg),
                          _FileArea(
                            file: _selectedFile,
                            onPickFile: _pickFile,
                            onRemoveFile: () =>
                                setState(() => _selectedFile = null),
                          ),
                          const SizedBox(height: AppSpacing.sm),
                          Text(
                            AppLocalizations.of(context).reportPdfPageGuidance,
                            style: AppTextStyles.caption,
                          ),
                          const SizedBox(height: AppSpacing.lg),
                          _ReportTypeSection(
                            selectedType: _selectedReportType,
                            onSelected: (value) {
                              setState(() => _selectedReportType = value);
                            },
                          ),
                          const SizedBox(height: AppSpacing.lg),
                          _ReportDateSection(
                            reportDate: _reportDate,
                            onSelectDate: _selectDate,
                          ),
                          const SizedBox(height: AppSpacing.lg),
                          _ReportNameSection(
                            controller: _reportNameController,
                            errorText: _reportNameError,
                            onChanged: () =>
                                setState(() => _reportNameError = null),
                          ),
                          const SizedBox(height: AppSpacing.lg),
                          AppInfoNote(
                            key: const ValueKey('upload-privacy-note'),
                            icon: Icons.shield_outlined,
                            text: AppLocalizations.of(
                              context,
                            ).reportUploadPrivacyNote,
                          ),
                        ],
                      ),
                    ),
                  ),
                  _SubmitBar(
                    isSubmitting: uploadState.isSubmitting,
                    keyboardOpen: keyboardOpen,
                    onPressed: _canSubmit ? () => _submit(uploadState) : null,
                  ),
                ],
              ),
            ),
          ),
          // Hidden while typing so the field and the submit bar stay visible
          // above the keyboard.
          if (!keyboardOpen)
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

/// White bar with the submit button, pinned above the floating navigation
/// (its bottom padding clears the navigation and the safe area).
class _SubmitBar extends StatelessWidget {
  const _SubmitBar({
    required this.isSubmitting,
    required this.keyboardOpen,
    required this.onPressed,
  });

  final bool isSubmitting;
  final bool keyboardOpen;

  /// Null while the required fields are missing (button disabled).
  final VoidCallback? onPressed;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      key: const ValueKey('upload-submit-bar'),
      decoration: const BoxDecoration(
        color: AppColors.surface,
        border: Border(top: BorderSide(color: AppColors.divider)),
      ),
      child: Padding(
        padding: EdgeInsets.fromLTRB(
          AppSpacing.screenPadding,
          12,
          AppSpacing.screenPadding,
          keyboardOpen
              ? 12
              : DashboardBottomNavigation.scrollClearance(context),
        ),
        child: AppButton(
          key: const ValueKey('submit-upload-report-button'),
          label: AppLocalizations.of(context).uploadReportButton,
          icon: Icons.upload_rounded,
          isLoading: isSubmitting,
          useGradient: true,
          onPressed: onPressed,
        ),
      ),
    );
  }
}

/// Section title with a "Required" / "Optional" marker and a helper line.
class _FieldHeader extends StatelessWidget {
  const _FieldHeader({
    required this.label,
    required this.required,
    this.helper,
  });

  final String label;
  final bool required;
  final String? helper;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            Flexible(
              child: Semantics(
                header: true,
                child: Text(
                  label,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: AppTextStyles.title,
                ),
              ),
            ),
            const SizedBox(width: AppSpacing.sm),
            Text(
              required ? l10n.requiredLabel : l10n.optionalLabel,
              style: AppTextStyles.micro.copyWith(
                color: required ? AppColors.highText : AppColors.textTertiary,
                fontWeight: FontWeight.w600,
              ),
            ),
          ],
        ),
        if (helper != null) ...[
          const SizedBox(height: 2),
          Text(helper!, style: AppTextStyles.caption),
        ],
        const SizedBox(height: 10),
      ],
    );
  }
}

/// The dashed file card: choose a file, or the chosen file with change and
/// remove actions.
class _FileArea extends StatelessWidget {
  const _FileArea({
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
    final radius = BorderRadius.circular(AppRadius.xl);

    return CustomPaint(
      foregroundPainter: _DashedBorderPainter(
        color: selectedFile == null
            ? AppColors.brandLight.withValues(alpha: 0.55)
            : AppColors.neutralMark.withValues(alpha: 0.6),
        radius: AppRadius.xl,
      ),
      child: Material(
        color: AppColors.surface,
        borderRadius: radius,
        child: InkWell(
          key: const ValueKey('upload-file-area'),
          onTap: selectedFile == null ? onPickFile : null,
          borderRadius: radius,
          child: Padding(
            padding: const EdgeInsets.all(20),
            child: selectedFile == null
                ? _EmptyFileContent(onPickFile: onPickFile)
                : _SelectedFileContent(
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

class _EmptyFileContent extends StatelessWidget {
  const _EmptyFileContent({required this.onPickFile});

  final VoidCallback onPickFile;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Column(
      children: [
        const AppIconTile(
          icon: Icons.upload_rounded,
          size: 56,
          radius: AppRadius.md,
        ),
        const SizedBox(height: 14),
        Text(
          l10n.choosePdfOrImage,
          textAlign: TextAlign.center,
          style: AppTextStyles.title,
        ),
        const SizedBox(height: AppSpacing.md),
        // One picker for every supported type.
        AppButton(
          key: const ValueKey('upload-choose-file-button'),
          label: l10n.chooseFile,
          icon: Icons.folder_open_rounded,
          variant: AppButtonVariant.soft,
          expand: false,
          height: 44,
          onPressed: onPickFile,
        ),
        const SizedBox(height: AppSpacing.sm),
        // Format names: always one left-to-right run.
        Text(
          l10n.supportedReportFileTypes,
          key: const ValueKey('upload-supported-formats'),
          textAlign: TextAlign.center,
          textDirection: TextDirection.ltr,
          style: AppTextStyles.caption,
        ),
      ],
    );
  }
}

class _SelectedFileContent extends StatelessWidget {
  const _SelectedFileContent({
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
    final isImage = _isImageExtension(file.extension);
    final bytes = file.bytes;
    final size = bytes == null ? null : formatReportFileSize(bytes.length);
    final kind = isImage ? l10n.image : l10n.pdf;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            AppIconTile(
              key: ValueKey(
                isImage ? 'selected-file-icon-image' : 'selected-file-icon-pdf',
              ),
              icon: isImage
                  ? Icons.image_outlined
                  : Icons.picture_as_pdf_outlined,
              size: 48,
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  BidiNameText(
                    file.name,
                    key: const ValueKey('selected-report-file-name'),
                    maxLines: 2,
                    style: AppTextStyles.itemTitle,
                  ),
                  Text(
                    size == null
                        ? kind
                        : '$kind · ${bidiValueUnit(size.value, size.unit)}',
                    key: const ValueKey('selected-report-file-meta'),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: AppTextStyles.caption,
                  ),
                ],
              ),
            ),
          ],
        ),
        const SizedBox(height: AppSpacing.md),
        Row(
          children: [
            Expanded(
              child: AppButton(
                key: const ValueKey('change-report-file-button'),
                label: l10n.changeFile,
                icon: Icons.swap_horiz_rounded,
                variant: AppButtonVariant.secondary,
                dense: true,
                onPressed: onChangeFile,
              ),
            ),
            const SizedBox(width: AppSpacing.sm),
            AppButton(
              key: const ValueKey('remove-report-file-button'),
              label: l10n.removeFile,
              semanticLabel: l10n.removeFile,
              icon: Icons.delete_outline_rounded,
              variant: AppButtonVariant.destructiveIcon,
              dense: true,
              onPressed: onRemoveFile,
            ),
          ],
        ),
      ],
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

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _FieldHeader(
          label: l10n.reportType,
          required: true,
          helper: l10n.chooseClosestReportType,
        ),
        Wrap(
          spacing: AppSpacing.sm,
          runSpacing: AppSpacing.sm,
          children: [
            for (final option in _reportTypeOptions(l10n))
              AppChoiceChip(
                key: ValueKey('report-type-${option.value}'),
                label: option.label,
                selected: selectedType == option.value,
                showCheck: true,
                leading: AppIconTile(
                  icon: reportPanelIdentity(option.value).icon,
                  color: reportPanelIdentity(option.value).color,
                  tint: reportPanelIdentity(option.value).tint,
                  size: 30,
                ),
                onSelected: () => onSelected(option.value),
              ),
          ],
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
    final radius = BorderRadius.circular(AppRadius.md);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _FieldHeader(
          label: l10n.reportDate,
          required: true,
          helper: l10n.reportDateHelper,
        ),
        Material(
          color: AppColors.surface,
          shape: RoundedRectangleBorder(
            borderRadius: radius,
            side: const BorderSide(color: AppColors.border),
          ),
          child: InkWell(
            key: const ValueKey('report-date-field'),
            onTap: onSelectDate,
            borderRadius: radius,
            child: ConstrainedBox(
              constraints: const BoxConstraints(
                minHeight: AppButton.defaultHeight,
              ),
              child: Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: AppSpacing.md,
                  vertical: 12,
                ),
                child: Row(
                  children: [
                    const Icon(
                      Icons.calendar_month_outlined,
                      size: 20,
                      color: AppColors.brand,
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Text(
                        selectedDate == null
                            ? l10n.selectDate
                            : bidiIsolate(
                                formatReportDay(selectedDate, l10n.localeName),
                              ),
                        key: const ValueKey('report-date-value'),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: AppTextStyles.body.copyWith(
                          color: selectedDate == null
                              ? AppColors.textTertiary
                              : AppColors.ink,
                        ),
                      ),
                    ),
                    const Icon(
                      Icons.expand_more_rounded,
                      size: 20,
                      color: AppColors.textTertiary,
                    ),
                  ],
                ),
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
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _FieldHeader(label: l10n.reportName, required: false),
        AppTextField(
          key: const ValueKey('report-name-field'),
          controller: controller,
          hint: l10n.reportNameHint,
          maxLength: _reportNameMaxLength,
          errorText: errorText,
          textInputAction: TextInputAction.done,
          onChanged: (_) => onChanged(),
        ),
      ],
    );
  }
}

const _reportNameMaxLength = 100;

/// Dashed outline drawn over the file card.
class _DashedBorderPainter extends CustomPainter {
  const _DashedBorderPainter({required this.color, required this.radius});

  final Color color;
  final double radius;

  static const double _dash = 6;
  static const double _gap = 5;
  static const double _stroke = 1.4;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = _stroke;
    final inset = _stroke / 2;
    final path = Path()
      ..addRRect(
        RRect.fromRectAndRadius(
          (Offset.zero & size).deflate(inset),
          Radius.circular(radius - inset),
        ),
      );

    for (final metric in path.computeMetrics()) {
      double distance = 0;
      while (distance < metric.length) {
        canvas.drawPath(metric.extractPath(distance, distance + _dash), paint);
        distance += _dash + _gap;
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
