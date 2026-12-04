import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/utils/date_grouping.dart';

typedef _Item = ({String id, DateTime? date});

_Item _item(String id, DateTime? date) => (id: id, date: date);

List<String> _ids(Iterable<_Item> items) => [for (final i in items) i.id];

void main() {
  group('groupByMonth', () {
    test('newest month first; same date keeps input order', () {
      final groups = groupByMonth([
        _item('sep', DateTime(2026, 9, 20)),
        _item('nov-a', DateTime(2026, 11, 2)),
        _item('oct', DateTime(2026, 10, 14)),
        _item('nov-b', DateTime(2026, 11, 20)),
        _item('nov-c', DateTime(2026, 11, 2)),
      ], (i) => i.date);

      expect(groups.map((g) => g.month), [
        DateTime(2026, 11),
        DateTime(2026, 10),
        DateTime(2026, 9),
      ]);
      expect(_ids(groups.first.items), ['nov-b', 'nov-a', 'nov-c']);
    });

    test('undated items come last in input order', () {
      final groups = groupByMonth([
        _item('u1', null),
        _item('aug', DateTime(2026, 8, 5)),
        _item('u2', null),
      ], (i) => i.date);
      expect(groups.map((g) => g.month), [DateTime(2026, 8), null]);
      expect(_ids(groups.last.items), ['u1', 'u2']);
    });

    test('empty input gives no groups', () {
      expect(groupByMonth(<_Item>[], (i) => i.date), isEmpty);
    });
  });

  group('calendarDaysAgo', () {
    final now = DateTime(2026, 12, 4, 0, 30);

    test('counts calendar days, not 24-hour periods', () {
      expect(calendarDaysAgo(DateTime(2026, 12, 4, 0, 1), now), 0);
      expect(calendarDaysAgo(DateTime(2026, 12, 3, 23, 59), now), 1);
      expect(calendarDaysAgo(DateTime(2026, 11, 27, 12), now), 7);
      expect(calendarDaysAgo(DateTime(2026, 12, 5), now), -1);
    });

    test('UTC timestamps are compared in local time', () {
      final utc = DateTime.utc(2026, 12, 4, 12);
      expect(calendarDaysAgo(utc, utc.toLocal()), 0);
    });
  });

  group('groupByRecency', () {
    final now = DateTime(2026, 12, 4, 15);

    test('Today · Yesterday · Previous 7 days · months · undated', () {
      final groups = groupByRecency(
        [
          _item('oct', DateTime(2026, 10, 3)),
          _item('today-early', DateTime(2026, 12, 4, 8)),
          _item('undated', null),
          _item('yesterday', DateTime(2026, 12, 3, 22)),
          _item('six-days', DateTime(2026, 11, 28)),
          _item('seven-days', DateTime(2026, 11, 27, 9)),
          _item('eight-days', DateTime(2026, 11, 26)),
          _item('today-late', DateTime(2026, 12, 4, 14)),
          _item('nov-start', DateTime(2026, 11, 1)),
        ],
        (i) => i.date,
        now: now,
      );

      expect(groups.map((g) => g.bucket), [
        RecencyBucket.today,
        RecencyBucket.yesterday,
        RecencyBucket.previous7Days,
        RecencyBucket.month,
        RecencyBucket.month,
        RecencyBucket.undated,
      ]);
      expect(_ids(groups[0].items), ['today-late', 'today-early']);
      expect(_ids(groups[1].items), ['yesterday']);
      expect(_ids(groups[2].items), ['six-days', 'seven-days']);
      expect(groups[3].month, DateTime(2026, 11));
      expect(_ids(groups[3].items), ['eight-days', 'nov-start']);
      expect(groups[4].month, DateTime(2026, 10));
      expect(groups[5].month, isNull);
      expect(_ids(groups[5].items), ['undated']);
      // Only month sections carry a month.
      expect(groups.take(3).map((g) => g.month), everyElement(isNull));
    });

    test('a future date (clock skew) counts as today', () {
      final groups = groupByRecency(
        [_item('future', DateTime(2026, 12, 6))],
        (i) => i.date,
        now: now,
      );
      expect(groups.single.bucket, RecencyBucket.today);
    });

    test('empty sections are omitted', () {
      final groups = groupByRecency(
        [_item('old', DateTime(2025, 1, 1))],
        (i) => i.date,
        now: now,
      );
      expect(groups, hasLength(1));
      expect(groups.single.bucket, RecencyBucket.month);
      expect(groups.single.month, DateTime(2025, 1));
    });
  });
}
