import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/ai_chat/presentation/chat_presentation.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

final _en = AppLocalizationsEn();
final _ar = AppLocalizationsAr();

void main() {
  group('report names never repeat the word "report"', () {
    test('chatReportLabel adds the word only when the name lacks it', () {
      expect(chatReportLabel('cbc4', _ar), 'تقرير ${bidiIsolate('cbc4')}');
      expect(chatReportLabel('cbc4', _en), 'Report ${bidiIsolate('cbc4')}');
      for (final name in [
        'تقرير الدم الكامل',
        '  تقرير الدم الكامل',
        'التقرير الشهري',
        'Report – lipids',
        'REPORT 2026',
        'report',
      ]) {
        expect(chatReportLabel(name, _ar), bidiIsolate(name.trim()));
        expect(chatReportLabel(name, _en), bidiIsolate(name.trim()));
      }
      // Only the whole word counts.
      expect(
        chatReportLabel('Reporting sheet', _en),
        'Report ${bidiIsolate('Reporting sheet')}',
      );
      expect(
        chatReportLabel('تقريرين', _ar),
        'تقرير ${bidiIsolate('تقريرين')}',
      );
    });

    test('chatBasedOnReport follows the same rule', () {
      expect(
        chatBasedOnReport('تقرير الدم الكامل', _ar),
        'يستند إلى ${bidiIsolate('تقرير الدم الكامل')}',
      );
      expect(
        chatBasedOnReport('cbc4', _ar),
        'يستند إلى تقرير ${bidiIsolate('cbc4')}',
      );
      expect(
        chatBasedOnReport('Lipid panel', _en),
        'Based on report ${bidiIsolate('Lipid panel')}',
      );
      expect(
        chatBasedOnReport('Report – lipids', _en),
        'Based on ${bidiIsolate('Report – lipids')}',
      );
    });
  });

  test('isDefaultChatTitle: empty or "New chat" in either language', () {
    for (final title in [
      '',
      '   ',
      'New chat',
      'new chat',
      '  NEW CHAT ',
      'New  chat',
      'محادثة جديدة',
      ' محادثة جديدة ',
    ]) {
      expect(isDefaultChatTitle(title), isTrue, reason: '"$title"');
    }
    for (final title in ['LDL questions', 'New chat about LDL', 'محادثة']) {
      expect(isDefaultChatTitle(title), isFalse, reason: title);
    }
  });
}
