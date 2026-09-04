import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';
import '../widgets/consent_option_card.dart';

// Consent screen where users review required and optional permissions.
class ConsentPage extends StatefulWidget {
  const ConsentPage({super.key});

  @override
  State<ConsentPage> createState() => _ConsentPageState();
}

class _ConsentPageState extends State<ConsentPage> {
  // Holds local consent choices before the user continues.
  bool _processHealthData = true;
  bool _shareWithCareTeam = false;
  bool _showProcessHealthDataError = false;

  // Validates that required consent is enabled before moving to the dashboard.
  void _continueToDashboard() {
    if (!_processHealthData) {
      setState(() => _showProcessHealthDataError = true);
      return;
    }

    context.go('/dashboard');
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(AppSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              // Back navigation returns to the health registration step.
              IconButton(
                tooltip: l10n.backTooltip,
                onPressed: () => context.go('/register/health'),
                icon: Icon(
                  Directionality.of(context) == TextDirection.rtl
                      ? Icons.arrow_forward_rounded
                      : Icons.arrow_back_rounded,
                ),
              ),
              const SizedBox(height: AppSpacing.md),
              Text(
                l10n.consentTitle,
                style: AppTextStyles.pageTitle.copyWith(
                  fontSize: 28,
                  height: 1.16,
                ),
              ),
              const SizedBox(height: AppSpacing.md),
              Text(
                l10n.consentDescription,
                style: AppTextStyles.body.copyWith(height: 1.45),
              ),
              const SizedBox(height: AppSpacing.xl),
              // Required consent must stay enabled for the user to continue.
              ConsentOptionCard(
                title: l10n.processHealthData,
                label: l10n.requiredLabel,
                description: l10n.processHealthDataDescription,
                value: _processHealthData,
                onChanged: (value) {
                  setState(() {
                    _processHealthData = value;
                    if (value) {
                      _showProcessHealthDataError = false;
                    }
                  });
                },
              ),
              if (_showProcessHealthDataError) ...[
                const SizedBox(height: AppSpacing.sm),
                Text(
                  l10n.processHealthDataError,
                  style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                    color: AppColors.error,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ],
              const SizedBox(height: AppSpacing.md),
              // Optional consent can be changed without blocking navigation.
              ConsentOptionCard(
                title: l10n.shareWithCareTeam,
                label: l10n.optionalLabel,
                description: l10n.shareWithCareTeamDescription,
                value: _shareWithCareTeam,
                onChanged: (value) {
                  setState(() => _shareWithCareTeam = value);
                },
              ),
              const SizedBox(height: AppSpacing.md),
              TextButton(
                onPressed: () {
                  // TODO: Open full privacy policy when policy routing exists.
                },
                child: Text(l10n.readPrivacyPolicy),
              ),
              const SizedBox(height: AppSpacing.lg),
              AppButton(
                label: l10n.agreeContinue,
                icon: Icons.check_rounded,
                onPressed: _continueToDashboard,
              ),
            ],
          ),
        ),
      ),
    );
  }
}
