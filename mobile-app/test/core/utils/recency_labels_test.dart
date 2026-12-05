import 'package:flutter_test/flutter_test.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:mobile/core/utils/date_grouping.dart';
import 'package:mobile/core/utils/recency_labels.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

void main() {
  setUpAll(() async {
    await initializeDateFormatting('en');
    await initializeDateFormatting('ar');
  });

  final en = AppLocalizationsEn();
  final ar = AppLocalizationsAr();
  RecencyGroup<int> group(RecencyBucket bucket, [DateTime? month]) =>
      RecencyGroup<int>(bucket: bucket, month: month, items: const []);

  test('titles of each bucket', () {
    expect(recencyGroupTitle(group(RecencyBucket.today), en), 'Today');
    expect(recencyGroupTitle(group(RecencyBucket.yesterday), ar), 'أمس');
    expect(
      recencyGroupTitle(group(RecencyBucket.previous7Days), en),
      'Previous 7 days',
    );
    expect(
      recencyGroupTitle(group(RecencyBucket.month, DateTime(2026, 8)), en),
      bidiIsolate('August 2026'),
    );
    expect(recencyGroupTitle(group(RecencyBucket.undated), en), 'No date');
  });

  test('ids are stable for widget keys', () {
    expect(recencyGroupId(group(RecencyBucket.today)), 'today');
    expect(recencyGroupId(group(RecencyBucket.previous7Days)), 'previous7Days');
    expect(
      recencyGroupId(group(RecencyBucket.month, DateTime(2026, 8))),
      'month-2026-08',
    );
  });
}
