import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_card.dart';
import '../widgets/auth_header.dart';
import '../widgets/auth_step_indicator.dart';
import '../widgets/selectable_chip_group.dart';

class RegisterHealthPage extends StatefulWidget {
  const RegisterHealthPage({super.key});

  @override
  State<RegisterHealthPage> createState() => _RegisterHealthPageState();
}

class _RegisterHealthPageState extends State<RegisterHealthPage> {
  Set<String> _selectedConditions = {};
  Set<String> _selectedGoals = {};

  static const _conditions = [
    'Diabetes',
    'Hypertension',
    'Heart Disease',
    'Kidney Disease',
    'Thyroid Disorder',
    'Other',
  ];

  static const _goals = [
    'Control Blood Sugar',
    'Improve Heart Health',
    'Monitor Vital Signs',
    'Understand Medical Reports',
  ];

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
              AuthHeader(
                title: 'Health info',
                subtitle: 'This helps us personalize your future insights.',
                onBack: () => context.go('/register/personal'),
                trailing: const SizedBox(
                  width: 150,
                  child: AuthStepIndicator(currentStep: 3, totalSteps: 3),
                ),
              ),
              const SizedBox(height: AppSpacing.xl),
              AppCard(
                padding: const EdgeInsets.all(AppSpacing.lg),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Health info',
                      style: Theme.of(context).textTheme.titleLarge?.copyWith(
                        color: AppColors.textPrimary,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const SizedBox(height: AppSpacing.xs),
                    Text(
                      'This helps us personalize your future insights.',
                      style: Theme.of(context).textTheme.bodyMedium?.copyWith(
                        color: AppColors.textSecondary,
                      ),
                    ),
                    const SizedBox(height: AppSpacing.lg),
                    _SectionLabel(label: 'Chronic conditions'),
                    const SizedBox(height: AppSpacing.sm),
                    SelectableChipGroup(
                      options: _conditions,
                      selectedOptions: _selectedConditions,
                      onChanged: (values) {
                        setState(() => _selectedConditions = values);
                      },
                    ),
                    const SizedBox(height: AppSpacing.lg),
                    _SectionLabel(label: 'Health goals'),
                    const SizedBox(height: AppSpacing.sm),
                    SelectableChipGroup(
                      options: _goals,
                      selectedOptions: _selectedGoals,
                      onChanged: (values) {
                        setState(() => _selectedGoals = values);
                      },
                    ),
                  ],
                ),
              ),
              const SizedBox(height: AppSpacing.xl),
              AppButton(
                label: 'Continue',
                icon: Icons.arrow_forward_rounded,
                onPressed: () => context.go('/consent'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _SectionLabel extends StatelessWidget {
  const _SectionLabel({required this.label});

  final String label;

  @override
  Widget build(BuildContext context) {
    return Text(
      label,
      style: Theme.of(context).textTheme.labelLarge?.copyWith(
        color: AppColors.textPrimary,
        fontWeight: FontWeight.w700,
      ),
    );
  }
}
