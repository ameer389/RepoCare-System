import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../widgets/consent_option_card.dart';

class ConsentPage extends StatefulWidget {
  const ConsentPage({super.key});

  @override
  State<ConsentPage> createState() => _ConsentPageState();
}

class _ConsentPageState extends State<ConsentPage> {
  bool _processHealthData = true;
  bool _shareWithCareTeam = false;
  bool _showProcessHealthDataError = false;

  void _continueToDashboard() {
    if (!_processHealthData) {
      setState(() => _showProcessHealthDataError = true);
      return;
    }

    context.go('/dashboard');
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(AppSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              IconButton(
                tooltip: 'Back',
                onPressed: () => context.go('/register/health'),
                icon: const Icon(Icons.arrow_back_rounded),
              ),
              const SizedBox(height: AppSpacing.md),
              Text(
                'Your data, your control',
                style: AppTextStyles.pageTitle.copyWith(
                  fontSize: 28,
                  height: 1.16,
                ),
              ),
              const SizedBox(height: AppSpacing.md),
              Text(
                'RepoCare securely processes your reports, sensor readings, and AI conversations. Your control and privacy come first.',
                style: AppTextStyles.body.copyWith(height: 1.45),
              ),
              const SizedBox(height: AppSpacing.xl),
              ConsentOptionCard(
                title: 'Process health data',
                label: 'Required',
                description:
                    'Required to analyze reports, summarize readings, and generate insights.',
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
                  'Please enable Process health data to continue.',
                  style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                    color: AppColors.error,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ],
              const SizedBox(height: AppSpacing.md),
              ConsentOptionCard(
                title: 'Share with care team',
                label: 'Optional',
                description:
                    'Allow future sharing with care providers you choose.',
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
                child: const Text('Read full Privacy Policy'),
              ),
              const SizedBox(height: AppSpacing.lg),
              AppButton(
                label: 'I agree, continue',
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
