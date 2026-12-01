import 'dart:async';

import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_shadows.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../l10n/app_localizations.dart';

// Nightscout site URL and access key. The key is obscured by default, is only
// held by the text field, and is cleared once the backend accepted it.
class NightscoutConnectForm extends StatefulWidget {
  const NightscoutConnectForm({
    required this.onSubmit,
    required this.onOpenGuide,
    this.loading = false,
    this.enabled = true,
    this.errorMessage,
    this.initialSiteUrl,
    this.submitLabel,
    super.key,
  });

  // Returns true when the connection was accepted.
  final Future<bool> Function(String siteUrl, String accessKey) onSubmit;
  final VoidCallback onOpenGuide;
  final bool loading;
  final bool enabled;
  final String? errorMessage;
  final String? initialSiteUrl;
  final String? submitLabel;

  @override
  State<NightscoutConnectForm> createState() => _NightscoutConnectFormState();
}

class _NightscoutConnectFormState extends State<NightscoutConnectForm> {
  final _formKey = GlobalKey<FormState>();
  late final TextEditingController _siteUrl = TextEditingController(
    text: widget.initialSiteUrl ?? '',
  );
  final TextEditingController _accessKey = TextEditingController();
  bool _keyVisible = false;

  @override
  void dispose() {
    _siteUrl.dispose();
    _accessKey.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (!(_formKey.currentState?.validate() ?? false)) {
      return;
    }
    FocusScope.of(context).unfocus();
    final accepted = await widget.onSubmit(
      _siteUrl.text.trim(),
      _accessKey.text.trim(),
    );
    if (accepted && mounted) {
      _accessKey.clear();
      setState(() => _keyVisible = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final textTheme = Theme.of(context).textTheme;
    final canSubmit = widget.enabled && !widget.loading;
    final error = widget.errorMessage;

    return Container(
      key: const ValueKey('nightscout-connect-form'),
      width: double.infinity,
      padding: const EdgeInsets.all(AppSpacing.md),
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(AppRadius.lg),
        boxShadow: AppShadows.card,
      ),
      child: Form(
        key: _formKey,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              l10n.nightscoutConnectTitle,
              style: textTheme.titleSmall?.copyWith(
                color: AppColors.textPrimary,
                fontWeight: FontWeight.w800,
              ),
            ),
            const SizedBox(height: AppSpacing.md),
            TextFormField(
              key: const ValueKey('nightscout-site-url'),
              controller: _siteUrl,
              enabled: canSubmit,
              keyboardType: TextInputType.url,
              textInputAction: TextInputAction.next,
              autocorrect: false,
              enableSuggestions: false,
              // URLs are written left to right in both languages.
              textDirection: TextDirection.ltr,
              autofillHints: const [AutofillHints.url],
              decoration: InputDecoration(
                labelText: l10n.nightscoutSiteUrlLabel,
                hintText: 'https://',
                hintTextDirection: TextDirection.ltr,
                prefixIcon: const Icon(Icons.public_rounded),
              ),
              validator: (value) => (value ?? '').trim().isEmpty
                  ? l10n.nightscoutSiteUrlRequired
                  : null,
            ),
            const SizedBox(height: AppSpacing.md),
            TextFormField(
              key: const ValueKey('nightscout-access-key'),
              controller: _accessKey,
              enabled: canSubmit,
              obscureText: !_keyVisible,
              keyboardType: TextInputType.visiblePassword,
              textInputAction: TextInputAction.done,
              autocorrect: false,
              enableSuggestions: false,
              textDirection: TextDirection.ltr,
              onFieldSubmitted: (_) {
                if (canSubmit) {
                  unawaited(_submit());
                }
              },
              decoration: InputDecoration(
                labelText: l10n.nightscoutAccessKeyLabel,
                prefixIcon: const Icon(Icons.key_rounded),
                suffixIcon: IconButton(
                  key: const ValueKey('nightscout-access-key-toggle'),
                  tooltip: _keyVisible
                      ? l10n.nightscoutHideAccessKey
                      : l10n.nightscoutShowAccessKey,
                  icon: Icon(
                    _keyVisible
                        ? Icons.visibility_off_outlined
                        : Icons.visibility_outlined,
                  ),
                  onPressed: () => setState(() => _keyVisible = !_keyVisible),
                ),
              ),
              validator: (value) => (value ?? '').trim().isEmpty
                  ? l10n.nightscoutAccessKeyRequired
                  : null,
            ),
            const SizedBox(height: AppSpacing.sm),
            Text(
              l10n.nightscoutAccessKeyNote,
              key: const ValueKey('nightscout-access-key-note'),
              style: textTheme.bodySmall?.copyWith(
                color: AppColors.textSecondary,
                fontWeight: FontWeight.w600,
                height: 1.3,
              ),
            ),
            if (error != null) ...[
              const SizedBox(height: AppSpacing.md),
              Container(
                key: const ValueKey('nightscout-connect-error'),
                padding: const EdgeInsets.all(AppSpacing.sm),
                decoration: BoxDecoration(
                  color: const Color(0xFFFFF0C2),
                  borderRadius: BorderRadius.circular(AppRadius.md),
                ),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Icon(
                      Icons.info_outline_rounded,
                      color: Color(0xFFB46A00),
                      size: 20,
                    ),
                    const SizedBox(width: AppSpacing.sm),
                    Expanded(
                      child: Text(
                        error,
                        style: textTheme.bodyMedium?.copyWith(
                          color: AppColors.textPrimary,
                          fontWeight: FontWeight.w600,
                          height: 1.3,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ],
            const SizedBox(height: AppSpacing.md),
            AppButton(
              key: const ValueKey('nightscout-connect'),
              label: widget.submitLabel ?? l10n.nightscoutConnect,
              icon: Icons.link_rounded,
              isLoading: widget.loading,
              onPressed: canSubmit ? () => unawaited(_submit()) : null,
            ),
            const SizedBox(height: AppSpacing.xs),
            Align(
              child: TextButton(
                key: const ValueKey('nightscout-setup-guide-link'),
                onPressed: widget.onOpenGuide,
                child: Text(
                  l10n.nightscoutSetupGuideLink,
                  textAlign: TextAlign.center,
                  style: textTheme.bodySmall?.copyWith(
                    color: AppColors.primary,
                    fontWeight: FontWeight.w700,
                    decoration: TextDecoration.underline,
                    decorationColor: AppColors.primary,
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
