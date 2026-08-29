import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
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
  bool _shareWithCareTeam = false;
  bool _contributeToResearch = false;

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
              const _PrivacyVisualCard(),
              const SizedBox(height: AppSpacing.xl),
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
                value: true,
                enabled: false,
                onChanged: null,
              ),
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
              ConsentOptionCard(
                title: 'Contribute to research',
                label: 'Optional and de-identified',
                description:
                    'Help improve healthcare research using de-identified data.',
                value: _contributeToResearch,
                onChanged: (value) {
                  setState(() => _contributeToResearch = value);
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
                onPressed: () => context.go('/dashboard'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _PrivacyVisualCard extends StatelessWidget {
  const _PrivacyVisualCard();

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.xl),
      decoration: BoxDecoration(
        gradient: const LinearGradient(
          colors: [Color(0xFF2E7D6E), Color(0xFF3478C6)],
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
        ),
        borderRadius: BorderRadius.circular(AppRadius.lg),
      ),
      child: Column(
        children: [
          Container(
            width: 78,
            height: 78,
            decoration: BoxDecoration(
              color: Colors.white.withValues(alpha: 0.18),
              shape: BoxShape.circle,
              border: Border.all(color: Colors.white.withValues(alpha: 0.28)),
            ),
            child: const Icon(
              Icons.lock_rounded,
              color: Colors.white,
              size: 38,
            ),
          ),
          const SizedBox(height: AppSpacing.md),
          const Text(
            'Encrypted health workspace',
            textAlign: TextAlign.center,
            style: TextStyle(
              color: Colors.white,
              fontSize: 18,
              fontWeight: FontWeight.w700,
            ),
          ),
        ],
      ),
    );
  }
}
