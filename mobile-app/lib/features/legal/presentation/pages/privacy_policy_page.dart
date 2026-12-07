import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_markdown_plus/flutter_markdown_plus.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../../../core/routing/app_router.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_error_state.dart';
import '../../../../core/widgets/app_page_header.dart';
import '../../../../core/widgets/app_status_chip.dart';
import '../../../../l10n/app_localizations.dart';
import '../../../ai_chat/presentation/widgets/chat_markdown.dart';
import '../privacy_policy_document.dart';

/// Opens a link of the policy: `mailto:` in the mail app, http(s) in the
/// browser. Returns false when nothing could open it. Overridable in tests.
final privacyPolicyLinkLauncherProvider = Provider<Future<bool> Function(Uri)>(
  (ref) =>
      (uri) => launchUrl(uri, mode: LaunchMode.externalApplication),
);

/// The bundled privacy policy in the app language (Arabic file for Arabic,
/// English otherwise), read as a long document: the header shows the title,
/// a muted chip shows "Last updated", and the email address opens the mail
/// app (or is copied when there is none). Reachable signed in or out.
class PrivacyPolicyPage extends ConsumerStatefulWidget {
  const PrivacyPolicyPage({super.key});

  static const headerKey = ValueKey('privacy-policy-header');
  static const lastUpdatedKey = ValueKey('privacy-policy-last-updated');
  static const bodyKey = ValueKey('privacy-policy-body');
  static const errorKey = ValueKey('privacy-policy-error');

  @override
  ConsumerState<PrivacyPolicyPage> createState() => _PrivacyPolicyPageState();
}

class _PrivacyPolicyPageState extends ConsumerState<PrivacyPolicyPage> {
  String? _assetPath;
  Future<PrivacyPolicyDocument>? _document;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final path = PrivacyPolicyAssets.forLanguage(
      Localizations.localeOf(context).languageCode,
    );
    if (path != _assetPath) {
      _assetPath = path;
      _load();
    }
  }

  void _load() {
    final bundle = DefaultAssetBundle.of(context);
    _document = bundle
        .loadString(_assetPath!, cache: false)
        .then(PrivacyPolicyDocument.parse);
  }

  Future<void> _openLink(String? href) async {
    final uri = Uri.tryParse(href ?? '');
    if (uri == null) return;
    if (uri.scheme == 'mailto') {
      var opened = false;
      try {
        opened = await ref.read(privacyPolicyLinkLauncherProvider)(uri);
      } on Object {
        opened = false;
      }
      if (opened || !mounted) return;
      await Clipboard.setData(ClipboardData(text: uri.path));
      if (!mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(
          SnackBar(
            content: Text(AppLocalizations.of(context).emailAddressCopied),
          ),
        );
      return;
    }
    if (uri.scheme == 'https' || uri.scheme == 'http') {
      try {
        await ref.read(privacyPolicyLinkLauncherProvider)(uri);
      } on Object {
        // Nothing to open it with; the link stays visible.
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final documentDirection = _assetPath == PrivacyPolicyAssets.arabic
        ? TextDirection.rtl
        : TextDirection.ltr;

    return Scaffold(
      backgroundColor: AppColors.background,
      body: SafeArea(
        bottom: false,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(
                AppSpacing.screenPadding,
                AppSpacing.md,
                AppSpacing.screenPadding,
                AppSpacing.sm,
              ),
              child: AppPageHeader(
                key: PrivacyPolicyPage.headerKey,
                title: l10n.privacyPolicy,
                fallbackRoute: AppRoutes.splash,
              ),
            ),
            Expanded(
              child: FutureBuilder<PrivacyPolicyDocument>(
                future: _document,
                builder: (context, snapshot) {
                  if (snapshot.hasError) {
                    return AppErrorState(
                      key: PrivacyPolicyPage.errorKey,
                      title: l10n.privacyPolicyUnavailable,
                      onRetry: () => setState(_load),
                    );
                  }
                  final document = snapshot.data;
                  if (document == null) {
                    return const Center(child: CircularProgressIndicator());
                  }
                  return Directionality(
                    textDirection: documentDirection,
                    child: _PolicyBody(
                      document: document,
                      onTapLink: _openLink,
                    ),
                  );
                },
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _PolicyBody extends StatelessWidget {
  const _PolicyBody({required this.document, required this.onTapLink});

  final PrivacyPolicyDocument document;
  final ValueChanged<String?> onTapLink;

  @override
  Widget build(BuildContext context) {
    final lastUpdated = document.lastUpdated;
    return ListView(
      padding: EdgeInsets.fromLTRB(
        20,
        AppSpacing.sm,
        20,
        AppSpacing.xl + MediaQuery.paddingOf(context).bottom,
      ),
      children: [
        if (lastUpdated != null) ...[
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: AppStatusChip.neutral(
              key: PrivacyPolicyPage.lastUpdatedKey,
              label: lastUpdated,
              icon: Icons.update_rounded,
              dense: true,
            ),
          ),
          const SizedBox(height: AppSpacing.md),
        ],
        MarkdownBody(
          key: PrivacyPolicyPage.bodyKey,
          data: document.body,
          styleSheet: privacyPolicyStyleSheet(Theme.of(context)),
          bulletBuilder: chatMarkdownBullet,
          listItemCrossAxisAlignment: MarkdownListItemCrossAxisAlignment.start,
          onTapLink: (_, href, _) => onTapLink(href),
        ),
      ],
    );
  }
}

/// Body text of the policy (14, line height 1.8).
final TextStyle privacyPolicyBodyStyle = AppTextStyles.body.copyWith(
  height: 1.8,
  color: AppColors.textBody,
);

/// The chat answer's Markdown style adapted for long reading: body 14/1.8,
/// Alexandria headings with room above them, ink bold labels and more
/// space between blocks and list items.
MarkdownStyleSheet privacyPolicyStyleSheet(ThemeData theme) {
  final base = chatMarkdownStyleSheet(theme);
  return base.copyWith(
    p: privacyPolicyBodyStyle,
    a: base.a?.copyWith(height: 1.8),
    strong: const TextStyle(fontWeight: FontWeight.w600, color: AppColors.ink),
    h1: AppTextStyles.titleLarge.copyWith(height: 1.5),
    h2: AppTextStyles.title.copyWith(height: 1.5),
    h3: AppTextStyles.subheading.copyWith(height: 1.5),
    h2Padding: const EdgeInsets.only(top: AppSpacing.md),
    h3Padding: const EdgeInsets.only(top: AppSpacing.sm),
    blockSpacing: 14,
    listBullet: privacyPolicyBodyStyle.copyWith(
      color: AppColors.brand,
      fontWeight: FontWeight.w600,
    ),
    tableBody: privacyPolicyBodyStyle,
  );
}
