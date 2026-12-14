import 'dart:async';
import 'dart:io';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';

import '../../../../core/lifecycle/route_lifecycle_listener.dart';
import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import '../providers/meal_providers.dart';
import '../services/meal_image_validation.dart';
import '../widgets/meal_analyzing_card.dart';
import '../widgets/meal_capture_card.dart';
import '../widgets/meal_optional_fields_card.dart';
import '../widgets/meal_photo.dart';
import '../widgets/meal_results.dart';
import '../widgets/meal_shell.dart';
import '../widgets/recent_meals_section.dart';

class MealAnalysisPage extends ConsumerStatefulWidget {
  const MealAnalysisPage({this.now, super.key});

  /// Clock for the recent-meals sections (tests); defaults to the current
  /// time.
  final DateTime? now;

  @override
  ConsumerState<MealAnalysisPage> createState() => _MealAnalysisPageState();
}

class _MealAnalysisPageState extends ConsumerState<MealAnalysisPage> {
  final _name = TextEditingController();
  final _notes = TextEditingController();
  File? _photo;
  MealAnalysis? _result;
  bool _submitting = false;
  bool _uncertain = false;
  String? _error;
  String? _sessionUid;
  String? _lastLocale;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final language = Localizations.localeOf(context).languageCode;
    if (_lastLocale != null && _lastLocale != language) {
      final uid = ref.read(mealUserIdProvider);
      if (uid != null) ref.invalidate(mealHistoryProvider(uid));
    }
    _lastLocale = language;
  }

  @override
  void dispose() {
    _name.dispose();
    _notes.dispose();
    super.dispose();
  }

  void _reset() {
    _name.clear();
    _notes.clear();
    setState(() {
      _photo = null;
      _result = null;
      _error = null;
      _uncertain = false;
    });
  }

  String _imageError(AppLocalizations l10n, MealImageProblem problem) =>
      switch (problem) {
        MealImageProblem.missing => l10n.mealImageMissing,
        MealImageProblem.empty => l10n.mealImageEmpty,
        MealImageProblem.tooLarge => l10n.mealImageTooLarge,
        MealImageProblem.unsupported => l10n.mealImageUnsupported,
        MealImageProblem.unreadable => l10n.mealImageUnreadable,
      };

  Future<void> _pick(ImageSource source) async {
    if (_submitting) return;
    final startingUid = ref.read(mealUserIdProvider);
    try {
      final picked = await ref
          .read(mealPickerProvider)
          .pickImage(source: source, imageQuality: 85, maxWidth: 1568);
      if (picked == null ||
          !mounted ||
          ref.read(mealUserIdProvider) != startingUid) {
        return;
      }
      final file = File(picked.path);
      await MealImageValidation.validate(file);
      if (!mounted || ref.read(mealUserIdProvider) != startingUid) return;
      setState(() {
        _photo = file;
        _result = null;
        _error = null;
        _uncertain = false;
      });
    } on MealImageException catch (error) {
      if (mounted) {
        setState(
          () =>
              _error = _imageError(AppLocalizations.of(context), error.problem),
        );
      }
    } catch (_) {
      if (mounted) {
        setState(() => _error = AppLocalizations.of(context).mealPickerError);
      }
    }
  }

  Future<void> _change() async {
    final source = await showModalBottomSheet<ImageSource>(
      context: context,
      backgroundColor: AppColors.surface,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(AppRadius.xl)),
      ),
      builder: (context) {
        final l10n = AppLocalizations.of(context);
        return SafeArea(
          child: Padding(
            padding: const EdgeInsets.symmetric(vertical: 12),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                ListTile(
                  key: const ValueKey('meal-change-camera'),
                  leading: const Icon(
                    Icons.photo_camera_outlined,
                    color: AppColors.brand,
                  ),
                  title: Text(l10n.mealTakePhoto, style: AppTextStyles.body),
                  onTap: () => Navigator.pop(context, ImageSource.camera),
                ),
                ListTile(
                  key: const ValueKey('meal-change-gallery'),
                  leading: const Icon(
                    Icons.photo_library_outlined,
                    color: AppColors.brand,
                  ),
                  title: Text(
                    l10n.mealChooseLibrary,
                    style: AppTextStyles.body,
                  ),
                  onTap: () => Navigator.pop(context, ImageSource.gallery),
                ),
              ],
            ),
          ),
        );
      },
    );
    if (source != null && mounted) await _pick(source);
  }

  Future<void> _analyze() async {
    if (_submitting || _photo == null) return;
    final l10n = AppLocalizations.of(context);
    try {
      await MealImageValidation.validate(_photo!);
    } on MealImageException catch (error) {
      setState(() => _error = _imageError(l10n, error.problem));
      return;
    }
    final uid = ref.read(mealUserIdProvider);
    if (uid == null) {
      setState(() => _error = l10n.mealLoginRequired);
      return;
    }
    setState(() {
      _submitting = true;
      _error = null;
      _uncertain = false;
    });
    try {
      final meal = await ref
          .read(mealRepositoryProvider)
          .analyze(_photo!, mealName: _name.text, notes: _notes.text);
      if (!mounted || ref.read(mealUserIdProvider) != uid) return;
      ref.invalidate(mealHistoryProvider(uid));
      setState(() => _result = meal);
    } on DioException catch (error) {
      if (!mounted || ref.read(mealUserIdProvider) != uid) return;
      final uncertain =
          error.type == DioExceptionType.connectionError ||
          error.type == DioExceptionType.receiveTimeout ||
          error.type == DioExceptionType.sendTimeout;
      if (uncertain) ref.invalidate(mealHistoryProvider(uid));
      setState(() {
        _uncertain = uncertain;
        _error = mealUploadErrorMessage(l10n, error, uncertain: uncertain);
      });
    } catch (_) {
      if (mounted && ref.read(mealUserIdProvider) == uid) {
        setState(() => _error = l10n.mealUploadError);
      }
    } finally {
      if (mounted) setState(() => _submitting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final uid = ref.watch(mealUserIdProvider);
    if (_sessionUid != uid) {
      _sessionUid = uid;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _reset();
      });
      return MealShell(title: l10n.mealAnalysis, children: const []);
    }
    final history = uid == null ? null : ref.watch(mealHistoryProvider(uid));
    final now = widget.now ?? DateTime.now();
    const gap = SizedBox(height: AppSpacing.sectionGap);
    final photo = _photo;

    final List<Widget> children;
    if (_result != null) {
      children = [
        MealResults(meal: _result!, photo: photo, onRetry: _reset),
        gap,
        Row(
          children: [
            Expanded(
              child: AppButton(
                key: const ValueKey('meal-new-button'),
                label: l10n.mealNew,
                icon: Icons.photo_camera_outlined,
                variant: AppButtonVariant.secondary,
                onPressed: _reset,
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: AppButton(
                key: const ValueKey('meal-done-button'),
                label: l10n.mealDone,
                onPressed: () {
                  _reset();
                  context.go(AppRoutes.meals);
                },
              ),
            ),
          ],
        ),
      ];
    } else if (photo != null && _submitting) {
      children = [MealAnalyzingCard(file: photo)];
    } else if (photo != null) {
      children = [
        MealPhoto(file: photo, onChange: _change),
        const SizedBox(height: 10),
        Align(
          alignment: AlignmentDirectional.centerStart,
          child: AppStatusChip(
            key: const ValueKey('meal-photo-ready'),
            tone: AppStatusTone.normal,
            label: l10n.mealPhotoReady,
            icon: Icons.check_circle_outline_rounded,
          ),
        ),
        gap,
        MealOptionalFieldsCard(name: _name, notes: _notes),
        if (_error != null) _errorView(_error!),
        if (_uncertain) ...[
          gap,
          RecentMealsSection(
            history: history,
            now: now,
            onRetry: _retryHistory,
          ),
        ],
        gap,
        AppButton(
          key: const ValueKey('meal-analyze-button'),
          label: l10n.mealAnalyze,
          icon: Icons.auto_awesome,
          useGradient: true,
          onPressed: _analyze,
        ),
      ];
    } else {
      children = [
        MealCaptureCard(
          onCamera: () => _pick(ImageSource.camera),
          onGallery: () => _pick(ImageSource.gallery),
        ),
        if (_error != null) _errorView(_error!),
        const SizedBox(height: AppSpacing.lg),
        RecentMealsSection(history: history, now: now, onRetry: _retryHistory),
        gap,
        Text(
          l10n.mealDisclaimer,
          key: const ValueKey('meal-disclaimer'),
          textAlign: TextAlign.center,
          style: AppTextStyles.caption.copyWith(color: AppColors.textTertiary),
        ),
      ];
    }

    return RouteLifecycleListener(
      // Reopened with cached meals: show them and refresh in the background.
      onInitialVisible: history?.hasValue == true ? _retryHistory : null,
      onVisibleAgain: _retryHistory,
      onResumed: _retryHistory,
      child: MealShell(title: l10n.mealAnalysis, children: children),
    );
  }

  // Reloads the recent meals; ones already shown stay while it loads.
  void _retryHistory() {
    final uid = _sessionUid;
    if (uid != null) ref.invalidate(mealHistoryProvider(uid));
  }

  Widget _errorView(String message) => Padding(
    padding: const EdgeInsets.only(top: 12),
    child: Text(
      message,
      key: const ValueKey('meal-error'),
      style: AppTextStyles.bodySmall.copyWith(color: AppColors.highText),
    ),
  );
}

bool _hasImageFieldError(Object? body) {
  if (body is! Map<String, dynamic> || body['errors'] is! List) return false;
  return (body['errors'] as List).any(
    (entry) => entry is Map && entry['field'] == 'image',
  );
}

String mealUploadErrorMessage(
  AppLocalizations l10n,
  DioException error, {
  bool uncertain = false,
}) {
  final status = error.response?.statusCode;
  if (status == 401) return l10n.mealLoginRequired;
  if (status == 429) {
    return mealRateLimitMessage(
      l10n,
      error.response?.headers.value('retry-after'),
    );
  }
  if (status == 400 && _hasImageFieldError(error.response?.data)) {
    return l10n.mealImageUnreadable;
  }
  if (status == 413) return l10n.mealImageTooLarge;
  if (status == 415) return l10n.mealImageUnsupported;
  if (uncertain) return l10n.mealUploadUncertain;
  return l10n.mealUploadError;
}

String mealRateLimitMessage(AppLocalizations l10n, String? retryAfter) {
  final seconds = int.tryParse(retryAfter?.trim() ?? '');
  if (seconds == null || seconds <= 0) return l10n.mealRateLimited;
  final minutes = (seconds + 59) ~/ 60;
  return minutes == 1 ? l10n.mealRetryMinute : l10n.mealRetryMinutes(minutes);
}
