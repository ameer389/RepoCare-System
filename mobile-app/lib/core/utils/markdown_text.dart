/// Plain text of a Markdown string, for places that cannot render Markdown
/// (a one-line preview in a list, the clipboard).
///
/// Removes emphasis (`**bold**`, `__bold__`, `*italic*`, `_italic_`,
/// `~~strike~~`), heading marks (`#`), block quotes (`>`), horizontal rules,
/// code fences and backticks (the code itself stays), and turns links and
/// images into their text (`[NIH](https://…)` → `NIH`). Backslash escapes
/// (`\*`) become the literal character. Unbalanced `**` / `__` left by a
/// truncated preview are dropped too.
///
/// [singleLine] (default) also drops list markers and collapses all
/// whitespace, line breaks included, into single spaces. Otherwise line
/// breaks are kept (at most one empty line in a row), unordered list markers
/// become `• ` and numbered ones are kept.
String stripMarkdown(String input, {bool singleLine = true}) {
  final protected = <String>[];
  String protect(String value) {
    protected.add(value);
    return '$_open${protected.length - 1}$_close';
  }

  var text = input.replaceAll('\r\n', '\n');

  // Escapes and code spans first, so their content is never treated as
  // Markdown syntax.
  text = text.replaceAllMapped(_escape, (m) => protect(m[1]!));
  text = text.replaceAll(_fence, '');
  text = text.replaceAllMapped(_codeSpan, (m) => protect(m[2]!));

  text = text.replaceAllMapped(_image, (m) => m[1]!);
  text = text.replaceAllMapped(_link, (m) => m[1]!);
  text = text.replaceAllMapped(_autolink, (m) => m[1]!);
  text = text.replaceAll(_heading, '');
  text = text.replaceAll(_quote, '');
  text = text.replaceAll(_rule, '');
  text = text.replaceAll(_bullet, singleLine ? '' : '• ');
  if (singleLine) text = text.replaceAll(_number, '');

  text = text.replaceAllMapped(_strong, (m) => m[2]!);
  text = text.replaceAllMapped(_strike, (m) => m[1]!);
  text = text.replaceAllMapped(_emphasis, (m) => m[2]!);
  text = text.replaceAll(_leftoverStrong, '');

  text = text.replaceAllMapped(
    _placeholder,
    (m) => protected[int.parse(m[1]!)],
  );

  if (singleLine) {
    return text.replaceAll(RegExp(r'\s+'), ' ').trim();
  }
  return text
      .split('\n')
      .map((line) => line.trimRight())
      .join('\n')
      .replaceAll(RegExp(r'\n{3,}'), '\n\n')
      .trim();
}

// Private-use characters around the index of a protected fragment.
const _open = '\uE000';
const _close = '\uE001';
final _placeholder = RegExp('$_open(\\d+)$_close');

final _escape = RegExp(r'\\([\\`*_{}\[\]()#+\-.!>~|])');
final _fence = RegExp(r'^[ \t]*(?:```|~~~).*$\n?', multiLine: true);
final _codeSpan = RegExp(r'(`+)([^`]*?)\1');
final _image = RegExp(r'!\[([^\]]*)\]\([^)]*\)');
final _link = RegExp(r'\[([^\]]+)\]\([^)]*\)');
final _autolink = RegExp(r'<((?:https?|mailto):[^>\s]+)>');
final _heading = RegExp(
  r'^[ \t]{0,3}#{1,6}[ \t]+|[ \t]+#+[ \t]*$',
  multiLine: true,
);
final _quote = RegExp(r'^[ \t]{0,3}>[ \t]?', multiLine: true);
final _rule = RegExp(
  r'^[ \t]{0,3}([-*_])(?:[ \t]*\1){2,}[ \t]*$',
  multiLine: true,
);
final _bullet = RegExp(r'^[ \t]*[-*+•][ \t]+', multiLine: true);
final _number = RegExp(r'^[ \t]*\d{1,3}[.)][ \t]+', multiLine: true);
final _strong = RegExp(r'(\*\*|__)(?=\S)(.+?)(?<=\S)\1');
final _strike = RegExp(r'~~(?=\S)(.+?)(?<=\S)~~');

/// `*x*` / `_x_` not inside a word (keeps `snake_case_name` and `2*3*4`).
final _emphasis = RegExp(
  r'(?<![\p{L}\p{N}])([*_])(?=\S)(.+?)(?<=\S)\1(?![\p{L}\p{N}])',
  unicode: true,
);
final _leftoverStrong = RegExp(r'\*\*|__');
