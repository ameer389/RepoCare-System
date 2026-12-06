import 'package:flutter/material.dart';
import 'package:flutter_markdown_plus/flutter_markdown_plus.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_radius.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/bidi_text.dart';

/// Body text of an assistant answer (14, line height 1.7).
final TextStyle chatBodyStyle = AppTextStyles.body.copyWith(
  height: 1.7,
  color: AppColors.textBody,
);

/// Space between paragraphs, headings and lists of an answer.
const double chatBlockSpacing = 10;

/// Markdown style of an assistant answer, built from [AppTextStyles]:
/// body 14/1.7, Alexandria 600 headings (16 · 15 · 14), ink 600 bold,
/// subtle inline code and brand links. Lists get [chatMarkdownBullet].
/// Starts from the theme's sheet so every field the renderer needs is set.
MarkdownStyleSheet chatMarkdownStyleSheet(ThemeData theme) {
  final heading = AppTextStyles.subheading.copyWith(height: 1.5);
  return MarkdownStyleSheet.fromTheme(theme).copyWith(
    p: chatBodyStyle,
    a: chatBodyStyle.copyWith(
      color: AppColors.brand,
      fontWeight: FontWeight.w500,
      decoration: TextDecoration.underline,
      decorationColor: AppColors.brand.withValues(alpha: 0.4),
    ),
    strong: const TextStyle(fontWeight: FontWeight.w600, color: AppColors.ink),
    em: const TextStyle(fontStyle: FontStyle.italic),
    del: const TextStyle(decoration: TextDecoration.lineThrough),
    h1: AppTextStyles.title.copyWith(height: 1.5),
    h2: AppTextStyles.cardTitle.copyWith(
      fontWeight: FontWeight.w600,
      height: 1.5,
    ),
    h3: heading,
    h4: heading,
    h5: heading,
    h6: heading,
    h1Padding: EdgeInsets.zero,
    h2Padding: EdgeInsets.zero,
    h3Padding: EdgeInsets.zero,
    h4Padding: EdgeInsets.zero,
    h5Padding: EdgeInsets.zero,
    h6Padding: EdgeInsets.zero,
    pPadding: EdgeInsets.zero,
    blockSpacing: chatBlockSpacing,
    listIndent: _bulletColumn,
    listBullet: chatBodyStyle.copyWith(
      color: AppColors.brand,
      fontWeight: FontWeight.w600,
    ),
    // The bullet sits in its own column; spacing comes from listIndent.
    listBulletPadding: EdgeInsets.zero,
    code: AppTextStyles.bodySmall.copyWith(
      color: AppColors.textBody,
      backgroundColor: AppColors.neutralTint,
    ),
    codeblockPadding: const EdgeInsets.all(12),
    codeblockDecoration: BoxDecoration(
      color: AppColors.neutralTint,
      borderRadius: BorderRadius.circular(AppRadius.sm),
    ),
    blockquote: chatBodyStyle.copyWith(color: AppColors.textSecondary),
    blockquotePadding: const EdgeInsets.symmetric(horizontal: 12),
    blockquoteDecoration: const BoxDecoration(
      border: BorderDirectional(
        start: BorderSide(color: AppColors.brandTintBorder, width: 3),
      ),
    ),
    horizontalRuleDecoration: const BoxDecoration(
      border: Border(top: BorderSide(color: AppColors.divider)),
    ),
    tableHead: chatBodyStyle.copyWith(
      fontWeight: FontWeight.w600,
      color: AppColors.ink,
    ),
    tableBody: chatBodyStyle,
    tableBorder: TableBorder.all(color: AppColors.border),
    tableCellsPadding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
  );
}

/// Width of the bullet column: dot (6) + gap (8) + a little lead (4).
const double _bulletColumn = 18;

/// Unordered items: a small brand dot centred on the first line. Ordered
/// items: the number in brand colour.
Widget chatMarkdownBullet(MarkdownBulletParameters parameters) {
  if (parameters.style == BulletStyle.orderedList) {
    return Text(
      '${parameters.index + 1}.',
      style: chatBodyStyle.copyWith(
        color: AppColors.brand,
        fontWeight: FontWeight.w600,
      ),
    );
  }
  final lineHeight = chatBodyStyle.fontSize! * chatBodyStyle.height!;
  const dot = 6.0;
  return Padding(
    padding: EdgeInsetsDirectional.only(start: 4, top: (lineHeight - dot) / 2),
    child: Align(
      alignment: AlignmentDirectional.topStart,
      child: Container(
        key: const ValueKey('chat-markdown-bullet'),
        width: dot,
        height: dot,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          color: parameters.nestLevel == 0
              ? AppColors.brand
              : AppColors.brandTintBorder,
        ),
      ),
    ),
  );
}

/// An assistant answer rendered as Markdown with [chatMarkdownStyleSheet].
/// Only http(s) links open (in the external browser).
///
/// Ranges and values with units are kept in reading order and on one line
/// with [bidiIsolateMeasurements], for display only: [data] itself (stored
/// and copied text) is never changed.
class ChatMarkdown extends StatelessWidget {
  const ChatMarkdown(this.data, {super.key});

  final String data;

  @override
  Widget build(BuildContext context) {
    return MarkdownBody(
      data: bidiIsolateMeasurements(data),
      selectable: true,
      styleSheet: chatMarkdownStyleSheet(Theme.of(context)),
      bulletBuilder: chatMarkdownBullet,
      listItemCrossAxisAlignment: MarkdownListItemCrossAxisAlignment.start,
      onTapLink: (_, href, _) async {
        final uri = Uri.tryParse(href ?? '');
        if (uri != null && (uri.scheme == 'https' || uri.scheme == 'http')) {
          await launchUrl(uri, mode: LaunchMode.externalApplication);
        }
      },
    );
  }
}
