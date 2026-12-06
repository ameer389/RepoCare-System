import 'package:flutter/foundation.dart';

/// The bundled privacy policy files, one per app language.
abstract final class PrivacyPolicyAssets {
  static const arabic = 'assets/legal/privacy_policy_ar.md';
  static const english = 'assets/legal/privacy_policy_en.md';

  /// Arabic for an Arabic app language, English otherwise.
  static String forLanguage(String languageCode) =>
      languageCode.toLowerCase() == 'ar' ? arabic : english;
}

/// A privacy policy Markdown file split for display: its `# title` (shown
/// by the page header, so left out of [body]), the "Last updated" line
/// (shown as a chip) and the rest of the document. Bare email addresses in
/// [body] become `mailto:` links. The file's wording is never changed.
@immutable
class PrivacyPolicyDocument {
  const PrivacyPolicyDocument({
    required this.title,
    required this.lastUpdated,
    required this.body,
  });

  factory PrivacyPolicyDocument.parse(String markdown) {
    final lines = markdown.replaceAll('\r\n', '\n').split('\n');
    String? title;
    String? lastUpdated;
    final body = <String>[];

    for (final line in lines) {
      final trimmed = line.trim();
      if (title == null &&
          body.every((kept) => kept.trim().isEmpty) &&
          _titleLine.hasMatch(trimmed)) {
        title = _titleLine.firstMatch(trimmed)!.group(1)!.trim();
        continue;
      }
      if (lastUpdated == null && _lastUpdatedLine.hasMatch(trimmed)) {
        lastUpdated = trimmed;
        continue;
      }
      body.add(line);
    }

    return PrivacyPolicyDocument(
      title: title,
      lastUpdated: lastUpdated,
      body: linkEmails(body.join('\n').trim()),
    );
  }

  /// The document's first `# ` heading, without the marker.
  final String? title;

  /// The "Last updated: …" / "آخر تحديث: …" line as written.
  final String? lastUpdated;

  /// The Markdown shown in the page.
  final String body;

  static final _titleLine = RegExp(r'^#\s+(.+)$');
  static final _lastUpdatedLine = RegExp(
    r'^(Last updated|آخر تحديث)\s*[:：]',
    caseSensitive: false,
  );
  static final _email = RegExp(
    r'(?<![\w.+\-\[(:/])([\w.+\-]+@[\w\-]+(?:\.[\w\-]+)+)',
  );

  /// Turns bare email addresses in [markdown] into `[address](mailto:…)`.
  static String linkEmails(String markdown) {
    return markdown.replaceAllMapped(
      _email,
      (match) => '[${match[1]}](mailto:${match[1]})',
    );
  }
}
