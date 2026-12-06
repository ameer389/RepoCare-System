import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/l10n/app_localizations.dart';

/// Any spelling of the brand ("repoCare", "Repocare", "REPO CARE"…).
final _brand = RegExp(r'repo\s*care', caseSensitive: false);

void main() {
  for (final file in ['lib/l10n/app_en.arb', 'lib/l10n/app_ar.arb']) {
    test('every brand name in $file is written "RepoCare"', () {
      final messages =
          jsonDecode(File(file).readAsStringSync()) as Map<String, dynamic>;
      final wrong = <String>[];
      messages.forEach((key, value) {
        if (key.startsWith('@') || value is! String) return;
        for (final match in _brand.allMatches(value)) {
          if (match.group(0) != 'RepoCare') wrong.add('$key: ${match[0]}');
        }
      });
      expect(wrong, isEmpty);
    });
  }

  test('the brand keys read "RepoCare" in both languages', () {
    for (final locale in AppLocalizations.supportedLocales) {
      final l10n = lookupAppLocalizations(locale);
      expect(l10n.repoCareBrand, 'RepoCare', reason: '$locale');
      expect(l10n.chatTyping, contains('RepoCare'), reason: '$locale');
      expect(l10n.splashDisclaimer, contains('RepoCare'), reason: '$locale');
    }
  });

  test('no hardcoded brand string in lib/ uses another casing', () {
    final literal = RegExp(r'''(['"])(?:(?!\1).)*\1''');
    final wrong = <String>[];
    for (final entity in Directory('lib').listSync(recursive: true)) {
      if (entity is! File || !entity.path.endsWith('.dart')) continue;
      if (entity.path.contains(
        '${Platform.pathSeparator}l10n${Platform.pathSeparator}',
      )) {
        continue;
      }
      final lines = entity.readAsLinesSync();
      for (var i = 0; i < lines.length; i++) {
        final line = lines[i].trimLeft();
        if (line.startsWith('//') || line.startsWith('import ')) continue;
        for (final quoted in literal.allMatches(line)) {
          final text = quoted.group(0)!;
          // Identifiers, keys, routes, asset paths and URLs keep their own
          // spelling; only words shown to people are checked.
          if (RegExp(
            r'[_/:.\-]repo|repo\w*[_/\-.]|repoCare[A-Z]',
            caseSensitive: false,
          ).hasMatch(text)) {
            continue;
          }
          for (final match in _brand.allMatches(text)) {
            if (match.group(0) != 'RepoCare') {
              wrong.add('${entity.path}:${i + 1} $text');
            }
          }
        }
      }
    }
    expect(wrong, isEmpty);
  });
}
