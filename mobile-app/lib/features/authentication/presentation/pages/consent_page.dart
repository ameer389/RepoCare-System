import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import '../../../../core/network/validation_errors.dart';

import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../providers/auth_providers.dart';
import '../widgets/auth_header.dart';
import '../widgets/auth_inline_error.dart';
import '../widgets/auth_scaffold.dart';
import '../widgets/auth_title_block.dart';
import '../widgets/consent_option_card.dart';
import '../widgets/registration_notice.dart';

// Consent screen where users review required and optional permissions.
class ConsentPage extends ConsumerStatefulWidget {
  const ConsentPage({super.key});

  @override
  ConsumerState<ConsentPage> createState() => _ConsentPageState();
}

class _ConsentPageState extends ConsumerState<ConsentPage> {
  // Holds local consent choices before the user continues.
  bool _processHealthData = true;
  bool _shareWithCareTeam = false;
  bool _showProcessHealthDataError = false;
  bool _isSubmitting = false;
  String? _submissionError;

  // Validates consent and submits onboarding data to the backend.
  Future<void> _continueToDashboard() async {
    final l10n = AppLocalizations.of(context);

    if (!_processHealthData) {
      setState(() {
        _showProcessHealthDataError = true;
        _submissionError = null;
      });
      return;
    }

    final request = ref
        .read(authOnboardingDraftProvider)
        ?.toCompleteRegistrationRequest();

    if (request == null) {
      // Safety net (e.g. Consent opened directly): send the user to the step
      // that collects the missing details instead of a dead end. Consent is
      // still required afterwards.
      showIncompleteRegistrationNotice(context);
      context.go('/register/personal');
      return;
    }

    setState(() {
      _isSubmitting = true;
      _submissionError = null;
    });

    try {
      final response = await ref
          .read(authRepositoryProvider)
          .completeRegistration(request);

      if (!mounted) {
        return;
      }

      if (response.profileCompleted) {
        ref.read(authOnboardingDraftProvider.notifier).clear();
        context.go('/dashboard');
        return;
      }

      setState(() => _submissionError = l10n.registrationNotCompleted);
    } on Object catch (error) {
      if (!mounted) {
        return;
      }
      final fields = validationFields(error);
      if (fields.isNotEmpty) {
        ref.read(authOnboardingErrorsProvider.notifier).setFields(fields);
        final personal = fields.keys.any(
          (field) => const {
            'fullName',
            'age',
            'heightCm',
            'weightKg',
            'gender',
          }.contains(field),
        );
        context.go(personal ? '/register/personal' : '/register/health');
      } else {
        setState(() => _submissionError = l10n.completeRegistrationFailed);
      }
    } finally {
      if (mounted) {
        setState(() => _isSubmitting = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return AuthScaffold(
      // Back navigation returns to the health registration step.
      header: AuthHeader(onBack: () => context.go('/register/health')),
      bottom: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          if (_submissionError != null) ...[
            AuthInlineError(
              _submissionError!,
              key: const ValueKey('consent-submission-error'),
            ),
            const SizedBox(height: 12),
          ],
          AppButton(
            key: const ValueKey('consent-continue-button'),
            label: l10n.agreeContinue,
            icon: Icons.check_rounded,
            useGradient: true,
            isLoading: _isSubmitting,
            onPressed: _continueToDashboard,
          ),
        ],
      ),
      children: [
        AuthTitleBlock(
          title: l10n.consentTitle,
          subtitle: l10n.consentDescription,
        ),
        const SizedBox(height: AppSpacing.lg),
        // Required consent must stay enabled for the user to continue.
        ConsentOptionCard(
          switchKey: const ValueKey('consent-process-toggle'),
          icon: Icons.health_and_safety_outlined,
          isRequired: true,
          title: l10n.processHealthData,
          label: l10n.requiredLabel,
          description: l10n.processHealthDataDescription,
          value: _processHealthData,
          enabled: !_isSubmitting,
          onChanged: (value) {
            setState(() {
              _processHealthData = value;
              if (value) {
                _showProcessHealthDataError = false;
              }
              _submissionError = null;
            });
          },
        ),
        if (_showProcessHealthDataError) ...[
          const SizedBox(height: AppSpacing.sm),
          AuthInlineError(
            l10n.processHealthDataError,
            key: const ValueKey('consent-process-error'),
          ),
        ],
        const SizedBox(height: 12),
        // Optional consent can be changed without blocking navigation.
        ConsentOptionCard(
          switchKey: const ValueKey('consent-share-toggle'),
          icon: Icons.groups_outlined,
          title: l10n.shareWithCareTeam,
          label: l10n.optionalLabel,
          description: l10n.shareWithCareTeamDescription,
          value: _shareWithCareTeam,
          enabled: !_isSubmitting,
          onChanged: (value) {
            setState(() {
              _shareWithCareTeam = value;
              _submissionError = null;
            });
          },
        ),
        const SizedBox(height: AppSpacing.sm),
        Align(
          alignment: AlignmentDirectional.centerStart,
          child: TextButton.icon(
            key: const ValueKey('consent-privacy-link'),
            onPressed: _isSubmitting
                ? null
                : () {
                    // TODO: Open full privacy policy when policy routing exists.
                  },
            icon: const Icon(Icons.privacy_tip_outlined, size: 18),
            label: Text(l10n.readPrivacyPolicy),
          ),
        ),
      ],
    );
  }
}
