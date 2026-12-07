import 'dart:async';

import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_button.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_info_note.dart';
import '../../../../core/widgets/app_text_field.dart';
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
  late final TextEditingController _siteUrl = TextEditingController(
    text: widget.initialSiteUrl ?? '',
  );
  final TextEditingController _accessKey = TextEditingController();
  bool _keyVisible = false;
  // Shown after a submit with an empty field, until that field is edited.
  String? _siteUrlError;
  String? _accessKeyError;

  @override
  void dispose() {
    _siteUrl.dispose();
    _accessKey.dispose();
    super.dispose();
  }

  bool _validate() {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _siteUrlError = _siteUrl.text.trim().isEmpty
          ? l10n.nightscoutSiteUrlRequired
          : null;
      _accessKeyError = _accessKey.text.trim().isEmpty
          ? l10n.nightscoutAccessKeyRequired
          : null;
    });
    return _siteUrlError == null && _accessKeyError == null;
  }

  Future<void> _submit() async {
    if (!_validate()) {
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
    final canSubmit = widget.enabled && !widget.loading;
    final error = widget.errorMessage;

    return SizedBox(
      key: const ValueKey('nightscout-connect-form'),
      width: double.infinity,
      child: AppCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(l10n.nightscoutConnectTitle, style: AppTextStyles.itemTitle),
            const SizedBox(height: AppSpacing.md),
            AppTextField(
              key: const ValueKey('nightscout-site-url'),
              controller: _siteUrl,
              enabled: canSubmit,
              label: l10n.nightscoutSiteUrlLabel,
              hint: 'https://',
              prefixIcon: Icons.public_rounded,
              keyboardType: TextInputType.url,
              textInputAction: TextInputAction.next,
              autocorrect: false,
              enableSuggestions: false,
              // URLs are written left to right in both languages.
              textDirection: TextDirection.ltr,
              autofillHints: const [AutofillHints.url],
              errorText: _siteUrlError,
              onChanged: (_) {
                if (_siteUrlError != null) {
                  setState(() => _siteUrlError = null);
                }
              },
            ),
            const SizedBox(height: AppSpacing.md),
            AppTextField(
              key: const ValueKey('nightscout-access-key'),
              controller: _accessKey,
              enabled: canSubmit,
              label: l10n.nightscoutAccessKeyLabel,
              prefixIcon: Icons.key_rounded,
              obscureText: !_keyVisible,
              keyboardType: TextInputType.visiblePassword,
              textInputAction: TextInputAction.done,
              autocorrect: false,
              enableSuggestions: false,
              textDirection: TextDirection.ltr,
              errorText: _accessKeyError,
              onChanged: (_) {
                if (_accessKeyError != null) {
                  setState(() => _accessKeyError = null);
                }
              },
              onSubmitted: (_) {
                if (canSubmit) {
                  unawaited(_submit());
                }
              },
              suffixIcon: IconButton(
                key: const ValueKey('nightscout-access-key-toggle'),
                tooltip: _keyVisible
                    ? l10n.nightscoutHideAccessKey
                    : l10n.nightscoutShowAccessKey,
                icon: Icon(
                  _keyVisible
                      ? Icons.visibility_off_outlined
                      : Icons.visibility_outlined,
                  color: AppColors.textSecondary,
                ),
                onPressed: () => setState(() => _keyVisible = !_keyVisible),
              ),
            ),
            const SizedBox(height: AppSpacing.sm),
            Text(
              l10n.nightscoutAccessKeyNote,
              key: const ValueKey('nightscout-access-key-note'),
              style: AppTextStyles.caption,
            ),
            if (error != null) ...[
              const SizedBox(height: AppSpacing.md),
              AppInfoNote(
                key: const ValueKey('nightscout-connect-error'),
                text: error,
                tone: AppInfoNoteTone.warning,
                liveRegion: true,
              ),
            ],
            const SizedBox(height: AppSpacing.md),
            AppButton(
              key: const ValueKey('nightscout-connect'),
              label: widget.submitLabel ?? l10n.nightscoutConnect,
              icon: Icons.link_rounded,
              useGradient: true,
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
                  style: AppTextStyles.label.copyWith(
                    color: AppColors.brand,
                    decoration: TextDecoration.underline,
                    decorationColor: AppColors.brand,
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
