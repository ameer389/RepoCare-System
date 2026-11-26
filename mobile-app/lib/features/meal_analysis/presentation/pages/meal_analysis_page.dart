import 'dart:async';
import 'dart:io';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../l10n/app_localizations.dart';
import '../../data/models/meal_analysis.dart';
import '../providers/meal_providers.dart';
import '../services/meal_image_validation.dart';
import '../widgets/meal_widgets.dart';

class MealAnalysisPage extends ConsumerStatefulWidget {
  const MealAnalysisPage({super.key});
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
      builder: (context) {
        final l10n = AppLocalizations.of(context);
        return SafeArea(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              ListTile(
                leading: const Icon(Icons.camera_alt_outlined),
                title: Text(l10n.mealTakePhoto),
                onTap: () => Navigator.pop(context, ImageSource.camera),
              ),
              ListTile(
                leading: const Icon(Icons.photo_library_outlined),
                title: Text(l10n.mealChooseLibrary),
                onTap: () => Navigator.pop(context, ImageSource.gallery),
              ),
            ],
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
      return MealShell(
        children: [
          Text(uid == null ? l10n.mealLoginRequired : l10n.mealRecent),
        ],
      );
    }
    final history = uid == null ? null : ref.watch(mealHistoryProvider(uid));
    return MealShell(
      children: [
        if (_result != null) ...[
          MealResults(meal: _result!, photo: _photo),
          Row(
            children: [
              Expanded(
                child: OutlinedButton.icon(
                  onPressed: _reset,
                  icon: const Icon(Icons.camera_alt_outlined),
                  label: Text(l10n.mealNew),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: FilledButton(
                  onPressed: () {
                    _reset();
                    context.go(AppRoutes.meals);
                  },
                  child: Text(l10n.mealDone),
                ),
              ),
            ],
          ),
        ] else if (_photo != null) ...[
          MealPhoto(file: _photo, onChange: _submitting ? null : _change),
          const SizedBox(height: 12),
          Text(
            l10n.mealPhotoReady,
            style: const TextStyle(color: AppColors.teal),
          ),
          const SizedBox(height: AppSpacing.md),
          Container(
            padding: const EdgeInsets.all(18),
            decoration: BoxDecoration(
              color: Colors.white,
              borderRadius: BorderRadius.circular(20),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(l10n.mealNameOptional),
                TextField(
                  controller: _name,
                  maxLength: 200,
                  enabled: !_submitting,
                  decoration: InputDecoration(
                    hintText: l10n.mealNameHint,
                    counterText: '',
                  ),
                ),
                const SizedBox(height: 12),
                Text(l10n.mealNotesOptional),
                TextField(
                  controller: _notes,
                  maxLength: 2000,
                  maxLines: 3,
                  enabled: !_submitting,
                  decoration: InputDecoration(
                    hintText: l10n.mealNotesHint,
                    counterText: '',
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: AppSpacing.md),
          if (_submitting) ...[
            const Center(child: CircularProgressIndicator()),
            const SizedBox(height: 8),
            Center(child: Text(l10n.mealAnalyzing)),
            const SizedBox(height: 12),
          ],
          if (_error != null) _errorView(_error!),
          if (_uncertain) ...[
            Text(
              l10n.mealRecent,
              style: const TextStyle(fontWeight: FontWeight.bold),
            ),
            const SizedBox(height: 8),
            _history(history, l10n),
            const SizedBox(height: 12),
          ],
          MealPrimaryButton(
            label: l10n.mealAnalyze,
            onPressed: _submitting ? null : _analyze,
            icon: Icons.auto_awesome,
          ),
        ] else ...[
          const MealPhoto(example: true),
          const SizedBox(height: 18),
          MealPrimaryButton(
            label: l10n.mealTakePhoto,
            onPressed: () => _pick(ImageSource.camera),
            icon: Icons.camera_alt_outlined,
          ),
          const SizedBox(height: 12),
          SizedBox(
            height: 58,
            child: OutlinedButton.icon(
              onPressed: () => _pick(ImageSource.gallery),
              icon: const Icon(Icons.photo_library_outlined),
              label: Text(l10n.mealChooseLibrary),
            ),
          ),
          if (_error != null) _errorView(_error!),
          const SizedBox(height: AppSpacing.lg),
          Text(
            l10n.mealRecent,
            style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold),
          ),
          const SizedBox(height: 12),
          _history(history, l10n),
        ],
      ],
    );
  }

  Widget _errorView(String message) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 12),
    child: Text(message, style: const TextStyle(color: AppColors.error)),
  );

  Widget _history(
    AsyncValue<List<MealAnalysis>>? history,
    AppLocalizations l10n,
  ) {
    if (history == null) return Text(l10n.mealLoginRequired);
    return history.when(
      loading: () => const Center(child: CircularProgressIndicator()),
      error: (_, _) => Column(
        children: [
          Text(l10n.mealHistoryError),
          TextButton(
            onPressed: () => ref.invalidate(mealHistoryProvider(_sessionUid!)),
            child: Text(l10n.retry),
          ),
        ],
      ),
      data: (meals) => meals.isEmpty
          ? Column(
              children: [
                Text(l10n.mealNoHistory),
                Text(l10n.mealNoHistoryHint),
              ],
            )
          : Column(
              children: [for (final meal in meals) RecentMealCard(meal: meal)],
            ),
    );
  }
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
