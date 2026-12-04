import 'dart:async';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_button.dart';
import 'package:mobile/core/widgets/app_choice_chip.dart';
import 'package:mobile/core/widgets/app_icon_tile.dart';
import 'package:mobile/core/widgets/app_info_note.dart';
import 'package:mobile/core/widgets/app_page_header.dart';
import 'package:mobile/core/widgets/app_text_field.dart';
import 'package:mobile/core/widgets/bidi_text.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_bottom_navigation.dart';
import 'package:mobile/features/dashboard/presentation/widgets/dashboard_quick_actions.dart';
import 'package:mobile/features/meal_analysis/presentation/providers/meal_providers.dart';
import 'package:mobile/features/profile/presentation/providers/profile_providers.dart';
import 'package:mobile/features/reports/data/models/get_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/get_medical_reports_response.dart';
import 'package:mobile/features/reports/data/models/report_file_response.dart';
import 'package:mobile/features/reports/data/models/report_insight_response.dart';
import 'package:mobile/features/reports/data/models/retry_medical_report_response.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_request.dart';
import 'package:mobile/features/reports/data/models/upload_medical_report_response.dart';
import 'package:mobile/features/reports/data/repositories/reports_repository.dart';
import 'package:mobile/features/reports/presentation/pages/reports_page.dart';
import 'package:mobile/features/reports/presentation/pages/upload_report_page.dart';
import 'package:mobile/features/reports/presentation/providers/reports_providers.dart';
import 'package:mobile/features/reports/presentation/report_formatting.dart';
import 'package:mobile/features/reports/presentation/report_presentation.dart';
import 'package:mobile/features/reports/presentation/services/report_file_picker.dart';
import 'package:mobile/l10n/app_localizations.dart';

import 'report_details_test_support.dart' show findPlainText, rawText;

const _submitKey = ValueKey('submit-upload-report-button');

void main() {
  group('header', () {
    testWidgets('back button and the small centred title', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(_uploadApp());
      await tester.pumpAndSettle();

      final header = tester.widget<AppPageHeader>(
        find.byKey(const ValueKey('upload-report-header')),
      );
      expect(header.title, 'Upload report');
      expect(header.showBack, isTrue);
      expect(find.byKey(const ValueKey('app-page-header-back')), findsOne);
      expect(
        tester
            .widget<DashboardBottomNavigation>(
              find.byType(DashboardBottomNavigation),
            )
            .activeTab,
        DashboardBottomNavTab.reports,
      );
    });

    testWidgets('Arabic title', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(_uploadApp(locale: const Locale('ar')));
      await tester.pumpAndSettle();

      expect(
        find.descendant(
          of: find.byKey(const ValueKey('upload-report-header')),
          matching: find.text('رفع تقرير'),
        ),
        findsOneWidget,
      );
    });

    testWidgets('back returns to Reports when nothing to pop', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(_uploadApp());
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('app-page-header-back')));
      await tester.pumpAndSettle();

      expect(find.text('Reports destination'), findsOneWidget);
    });
  });

  group('entry points', () {
    testWidgets('Reports upload card opens /reports/upload', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _routerApp(
          initialLocation: AppRoutes.reports,
          repository: _FakeReportsRepository(),
          picker: _SequencePicker([_file()]),
        ),
      );
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('reports-upload-button')));
      await tester.pumpAndSettle();

      expect(find.byType(UploadReportPage), findsOneWidget);
      expect(find.text('Choose PDF or image'), findsOneWidget);
    });

    testWidgets('Dashboard Upload quick action opens the same page', (
      tester,
    ) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _quickActionApp(
          repository: _FakeReportsRepository(),
          picker: _SequencePicker([_file()]),
        ),
      );
      await tester.pumpAndSettle();

      await tester.tap(find.text('Upload a report'));
      await tester.pumpAndSettle();

      expect(find.byType(UploadReportPage), findsOneWidget);
      expect(find.text('Choose PDF or image'), findsOneWidget);
    });
  });

  group('file area', () {
    for (final locale in const [Locale('ar'), Locale('en')]) {
      testWidgets('empty: title, one "choose a file" button, formats line '
          'under it (${locale.languageCode})', (tester) async {
        await _setSurface(tester);
        await tester.pumpWidget(_uploadApp(locale: locale));
        await tester.pumpAndSettle();
        final ar = locale.languageCode == 'ar';

        expect(find.byKey(const ValueKey('upload-file-area')), findsOneWidget);
        expect(
          find.text(ar ? 'اختر ملف PDF أو صورة' : 'Choose PDF or image'),
          findsOneWidget,
        );

        final choose = find.byKey(const ValueKey('upload-choose-file-button'));
        final button = tester.widget<AppButton>(choose);
        expect(button.label, ar ? 'اختر ملفًا' : 'Choose a file');
        expect(button.variant, AppButtonVariant.soft);
        expect(find.text(ar ? 'اختر ملفًا' : 'Choose a file'), findsOneWidget);
        // Exactly one picker action: no per-type buttons.
        expect(
          find.descendant(
            of: find.byKey(const ValueKey('upload-file-area')),
            matching: find.byType(AppButton),
          ),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('upload-pick-pdf-button')),
          findsNothing,
        );
        expect(
          find.byKey(const ValueKey('upload-pick-image-button')),
          findsNothing,
        );

        final formatsFinder = find.byKey(
          const ValueKey('upload-supported-formats'),
        );
        final formats = tester.widget<Text>(formatsFinder);
        expect(formats.data, 'PDF · JPG · JPEG · PNG');
        expect(formats.textDirection, TextDirection.ltr);
        expect(
          tester.getRect(formatsFinder).top,
          greaterThanOrEqualTo(tester.getRect(choose).bottom),
        );
      });
    }

    testWidgets('"Choose a file" opens the picker and shows the selected '
        'state', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(_uploadApp(picker: _SequencePicker([_file()])));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('upload-choose-file-button')));
      await tester.pumpAndSettle();

      expect(
        find.descendant(
          of: find.byKey(const ValueKey('selected-report-file-name')),
          matching: find.text('report.pdf'),
        ),
        findsOneWidget,
      );
      expect(findPlainText('PDF · 1 KB'), findsOneWidget);
      expect(
        rawText(
          tester,
          find.byKey(const ValueKey('selected-report-file-meta')),
        ),
        'PDF · ${bidiValueUnit('1', 'KB')}',
      );
      expect(find.byKey(const ValueKey('selected-file-icon-pdf')), findsOne);
      expect(find.text('Change file'), findsOneWidget);
      expect(
        tester
            .widget<AppButton>(
              find.byKey(const ValueKey('remove-report-file-button')),
            )
            .variant,
        AppButtonVariant.destructiveIcon,
      );
      expect(find.text('Choose PDF or image'), findsNothing);
    });

    testWidgets('tapping the empty area picks; image files get the image '
        'icon', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _uploadApp(picker: _SequencePicker([_file(name: 'scan.png')])),
      );
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('upload-file-area')));
      await tester.pumpAndSettle();

      expect(find.text('scan.png'), findsOneWidget);
      expect(find.byKey(const ValueKey('selected-file-icon-image')), findsOne);
      expect(findPlainText('Image · 1 KB'), findsOneWidget);
    });

    testWidgets('change picks again; remove returns to the empty state', (
      tester,
    ) async {
      final semantics = tester.ensureSemantics();
      await _setSurface(tester);
      await tester.pumpWidget(
        _uploadApp(
          picker: _SequencePicker([_file(), _file(name: 'second.jpg')]),
        ),
      );
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('upload-file-area')));
      await tester.pumpAndSettle();
      expect(find.text('report.pdf'), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('change-report-file-button')));
      await tester.pumpAndSettle();
      expect(find.text('second.jpg'), findsOneWidget);
      expect(find.text('report.pdf'), findsNothing);

      expect(find.bySemanticsLabel('Remove file'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('remove-report-file-button')));
      await tester.pumpAndSettle();
      expect(find.text('second.jpg'), findsNothing);
      expect(find.text('Choose PDF or image'), findsOneWidget);
      semantics.dispose();
    });

    testWidgets('unsupported extension is rejected', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _uploadApp(picker: _SequencePicker([_file(name: 'bad.exe')])),
      );
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('upload-file-area')));
      await tester.pumpAndSettle();

      expect(
        find.text('Please select a PDF, JPG, JPEG, or PNG file.'),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('selected-report-file-name')),
        findsNothing,
      );
    });

    testWidgets('PDF page guidance stays visible', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(_uploadApp());
      await tester.pumpAndSettle();
      expect(
        find.textContaining('PDFs are processed up to 20 pages'),
        findsOneWidget,
      );
    });
  });

  group('report type', () {
    testWidgets('options with panel icons; one selected at a time', (
      tester,
    ) async {
      await _setSurface(tester);
      await tester.pumpWidget(_uploadApp());
      await tester.pumpAndSettle();

      expect(find.text('Report type'), findsOneWidget);
      expect(find.textContaining('Choose the closest type.'), findsOneWidget);
      final required = tester.widgetList<Text>(find.text('Required'));
      expect(required, hasLength(2), reason: 'report type and report date');
      expect(required.first.style?.color, AppColors.highText);

      for (final value in [
        'CBC',
        'LFT',
        'KFT',
        'LIPID_PROFILE',
        'BLOOD_GLUCOSE',
        'MIXED',
      ]) {
        final chip = find.byKey(ValueKey('report-type-$value'));
        expect(chip, findsOneWidget);
        final tile = tester.widget<AppIconTile>(
          find.descendant(of: chip, matching: find.byType(AppIconTile)),
        );
        expect(tile.icon, reportPanelIdentity(value).icon);
        expect(tile.tint, reportPanelIdentity(value).tint);
      }
      expect(find.text('Mixed / Multiple Tests'), findsOneWidget);

      await _tapVisible(tester, const ValueKey('report-type-CBC'));
      await _tapVisible(tester, const ValueKey('report-type-LFT'));

      final cbc = _typeChip(tester, 'CBC');
      final lft = _typeChip(tester, 'LFT');
      expect(cbc.selected, isFalse);
      expect(lft.selected, isTrue);
      expect(lft.showCheck, isTrue);
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('report-type-LFT')),
          matching: find.byKey(AppChoiceChip.checkKey),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: find.byKey(const ValueKey('report-type-CBC')),
          matching: find.byKey(AppChoiceChip.checkKey),
        ),
        findsNothing,
      );
      final fill = tester
          .widget<Material>(
            find
                .descendant(
                  of: find.byKey(const ValueKey('report-type-LFT')),
                  matching: find.byType(Material),
                )
                .first,
          )
          .color;
      expect(fill, AppColors.brandTint);
    });
  });

  group('report date', () {
    testWidgets('placeholder, picker, localized isolated date (EN)', (
      tester,
    ) async {
      await _setSurface(tester);
      await tester.pumpWidget(_uploadApp());
      await tester.pumpAndSettle();

      expect(find.text('Select date'), findsOneWidget);
      expect(
        find.text('The date the test was performed or issued.'),
        findsOneWidget,
      );

      await _tapVisible(tester, const ValueKey('report-date-field'));
      expect(find.byType(DatePickerDialog), findsOneWidget);
      await tester.tap(find.text('OK'));
      await tester.pumpAndSettle();

      expect(findPlainText('Sep 16, 2026'), findsOneWidget);
      expect(
        rawText(tester, find.byKey(const ValueKey('report-date-value'))),
        bidiIsolate('Sep 16, 2026'),
      );
    });

    testWidgets('Arabic date is localized', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(
        _uploadApp(
          locale: const Locale('ar'),
          initialReportDate: DateTime(2026, 9, 16),
        ),
      );
      await tester.pumpAndSettle();

      expect(
        rawText(tester, find.byKey(const ValueKey('report-date-value'))),
        bidiIsolate(formatReportDay(DateTime(2026, 9, 16), 'ar')),
      );
      expect(
        rawText(tester, find.byKey(const ValueKey('report-date-value'))),
        contains('سبتمبر'),
      );
    });

    testWidgets('future date is rejected on submit', (tester) async {
      await _setSurface(tester);
      final repository = _FakeReportsRepository();
      await tester.pumpWidget(
        _uploadApp(
          repository: repository,
          picker: _SequencePicker([_file()]),
          initialReportDate: DateTime(2026, 9, 17),
        ),
      );
      await tester.pumpAndSettle();

      await _selectFileAndType(tester);
      await tester.tap(find.byKey(_submitKey));
      await tester.pumpAndSettle();

      expect(find.text('Future dates are not allowed.'), findsOneWidget);
      expect(repository.uploadCallCount, 0);
    });
  });

  group('report name', () {
    testWidgets('optional, counter, 100 characters', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(_uploadApp());
      await tester.pumpAndSettle();

      expect(find.text('Optional'), findsOneWidget);
      expect(find.text('e.g. Annual Lab Report'), findsOneWidget);
      final field = tester.widget<AppTextField>(
        find.byKey(const ValueKey('report-name-field')),
      );
      expect(field.maxLength, 100);
      expect(
        tester
            .widget<TextField>(
              find.descendant(
                of: find.byKey(const ValueKey('report-name-field')),
                matching: find.byType(TextField),
              ),
            )
            .maxLength,
        100,
      );
      expect(
        rawText(tester, find.byKey(AppTextField.counterKey)),
        bidiLtrIsolate('0/100'),
      );

      await tester.enterText(
        find.byKey(const ValueKey('report-name-field')),
        'My report',
      );
      await tester.pump();
      expect(findPlainText('9/100'), findsOneWidget);
    });

    testWidgets('422 reportName error shows inline and keeps the input', (
      tester,
    ) async {
      await _setSurface(tester);
      final options = RequestOptions(path: '/reports');
      final repository = _FakeReportsRepository(
        uploadError: DioException(
          requestOptions: options,
          response: Response(
            requestOptions: options,
            statusCode: 422,
            data: {
              'errors': [
                {'field': 'reportName', 'message': 'too long'},
              ],
            },
          ),
        ),
      );
      await tester.pumpWidget(
        _uploadApp(
          repository: repository,
          picker: _SequencePicker([_file()]),
          initialReportDate: DateTime(2026, 9, 16),
        ),
      );
      await tester.pumpAndSettle();
      await _selectFileAndType(tester);
      await tester.enterText(
        find.byKey(const ValueKey('report-name-field')),
        'My report',
      );
      await tester.tap(find.byKey(_submitKey));
      await tester.pumpAndSettle();

      final field = tester.widget<AppTextField>(
        find.byKey(const ValueKey('report-name-field')),
      );
      expect(field.errorText, 'Report name must be 100 characters or fewer.');
      expect(
        find.text('Report name must be 100 characters or fewer.'),
        findsOneWidget,
      );
      expect(find.text('report.pdf'), findsOneWidget);
      expect(find.text('My report'), findsOneWidget);

      // Typing clears the error.
      await tester.enterText(
        find.byKey(const ValueKey('report-name-field')),
        'Mine',
      );
      await tester.pump();
      expect(
        find.text('Report name must be 100 characters or fewer.'),
        findsNothing,
      );
    });
  });

  testWidgets('privacy note on the info tint with a shield', (tester) async {
    await _setSurface(tester);
    await tester.pumpWidget(_uploadApp());
    await tester.pumpAndSettle();

    final note = tester.widget<AppInfoNote>(
      find.byKey(const ValueKey('upload-privacy-note')),
    );
    expect(note.icon, Icons.shield_outlined);
    expect(
      note.text,
      'Your report is securely processed to extract supported health '
      'information.',
    );
  });

  group('submit', () {
    testWidgets('disabled until file, type and date are set', (tester) async {
      await _setSurface(tester);
      await tester.pumpWidget(_uploadApp(picker: _SequencePicker([_file()])));
      await tester.pumpAndSettle();

      expect(_submit(tester).onPressed, isNull);

      await tester.tap(find.byKey(const ValueKey('upload-file-area')));
      await tester.pumpAndSettle();
      expect(_submit(tester).onPressed, isNull);

      await _tapVisible(tester, const ValueKey('report-type-CBC'));
      expect(_submit(tester).onPressed, isNull, reason: 'no date yet');

      await _tapVisible(tester, const ValueKey('report-date-field'));
      await tester.tap(find.text('OK'));
      await tester.pumpAndSettle();
      expect(_submit(tester).onPressed, isNotNull);

      // Removing the file disables it again.
      await _tapVisible(tester, const ValueKey('remove-report-file-button'));
      expect(_submit(tester).onPressed, isNull);
    });

    testWidgets('valid submit uploads with an empty optional name', (
      tester,
    ) async {
      await _setSurface(tester);
      final repository = _FakeReportsRepository();
      await tester.pumpWidget(
        _uploadApp(
          repository: repository,
          picker: _SequencePicker([_file()]),
          initialReportDate: DateTime(2026, 9, 16),
        ),
      );
      await tester.pumpAndSettle();

      await _selectFileAndType(tester);
      await tester.tap(find.byKey(_submitKey));
      await tester.pumpAndSettle();

      expect(repository.uploadCallCount, 1);
      expect(repository.lastUploadRequest?.reportType, 'CBC');
      expect(repository.lastUploadRequest?.reportDate, '2026-09-16');
      expect(repository.lastUploadRequest?.reportName, '');
      expect(repository.lastUploadRequest?.file.fileName, 'report.pdf');
    });

    testWidgets('loading state blocks a second submission', (tester) async {
      await _setSurface(tester);
      final repository = _FakeReportsRepository(holdUploadOpen: true);
      await tester.pumpWidget(
        _uploadApp(
          repository: repository,
          picker: _SequencePicker([_file()]),
          initialReportDate: DateTime(2026, 9, 16),
        ),
      );
      await tester.pumpAndSettle();

      await _selectFileAndType(tester);
      await tester.tap(find.byKey(_submitKey));
      await tester.pump();

      expect(_submit(tester).isLoading, isTrue);
      expect(
        find.descendant(
          of: find.byKey(_submitKey),
          matching: find.byType(CircularProgressIndicator),
        ),
        findsOneWidget,
      );
      await tester.tap(find.byKey(_submitKey), warnIfMissed: false);
      await tester.pump();
      expect(repository.uploadCallCount, 1);

      repository.completeHeldUpload();
      await tester.pumpAndSettle();
    });

    for (final size in const [Size(400, 760), Size(430, 932)]) {
      testWidgets('sticky above the navigation, never covered '
          '(${size.width.toInt()}×${size.height.toInt()})', (tester) async {
        await _setSurface(tester, size: size);
        await tester.pumpWidget(_uploadApp());
        await tester.pumpAndSettle();

        final button = tester.getRect(find.byKey(_submitKey));
        final nav = tester.getRect(find.byType(DashboardBottomNavigation));
        final bar = tester.getRect(
          find.byKey(const ValueKey('upload-submit-bar')),
        );
        expect(button.bottom, lessThanOrEqualTo(nav.top));
        expect(button.top, greaterThan(bar.top));
        expect(bar.bottom, size.height);

        // Scrolling the form does not move the button.
        await tester.drag(
          find.byKey(const ValueKey('upload-report-list')),
          const Offset(0, -3000),
        );
        await tester.pumpAndSettle();
        expect(tester.getRect(find.byKey(_submitKey)), button);
        // The form ends above the bar: the last item is fully visible.
        expect(
          tester
              .getRect(find.byKey(const ValueKey('upload-privacy-note')))
              .bottom,
          lessThanOrEqualTo(bar.top),
        );
      });
    }

    testWidgets('with the keyboard open the nav hides and the button stays '
        'above the keyboard', (tester) async {
      await _setSurface(tester, size: const Size(400, 800));
      tester.view.viewInsets = const FakeViewPadding(bottom: 300);
      addTearDown(tester.view.resetViewInsets);
      await tester.pumpWidget(_uploadApp());
      await tester.pumpAndSettle();

      expect(find.byType(DashboardBottomNavigation), findsNothing);
      expect(
        tester.getRect(find.byKey(_submitKey)).bottom,
        lessThanOrEqualTo(500),
      );
    });
  });

  group('result', () {
    testWidgets('generic failure keeps the page with a message', (
      tester,
    ) async {
      await _setSurface(tester);
      final repository = _FakeReportsRepository(failUpload: true);
      await tester.pumpWidget(
        _uploadApp(
          repository: repository,
          picker: _SequencePicker([_file()]),
          initialReportDate: DateTime(2026, 9, 16),
        ),
      );
      await tester.pumpAndSettle();

      await _selectFileAndType(tester);
      await tester.tap(find.byKey(_submitKey));
      await tester.pumpAndSettle();

      expect(find.byType(UploadReportPage), findsOneWidget);
      expect(find.text('Unable to upload report. Try again.'), findsOneWidget);
      expect(_submit(tester).isLoading, isFalse);
    });

    for (final (status, message) in const [
      (413, 'The selected file is too large.'),
      (400, 'Unable to upload report.'),
      (403, 'Unable to upload report.'),
    ]) {
      testWidgets('HTTP $status shows "$message"', (tester) async {
        await _setSurface(tester);
        final options = RequestOptions(path: '/reports');
        await tester.pumpWidget(
          _uploadApp(
            repository: _FakeReportsRepository(
              uploadError: DioException(
                requestOptions: options,
                response: Response(requestOptions: options, statusCode: status),
              ),
            ),
            picker: _SequencePicker([_file()]),
            initialReportDate: DateTime(2026, 9, 16),
          ),
        );
        await tester.pumpAndSettle();

        await _selectFileAndType(tester);
        await tester.tap(find.byKey(_submitKey));
        await tester.pumpAndSettle();

        expect(find.text(message), findsOneWidget);
      });
    }

    testWidgets('success returns to Reports with the processing report', (
      tester,
    ) async {
      await _setSurface(tester);
      final repository = _FakeReportsRepository(
        reports: [
          _report(
            reportId: 'rep-uploaded',
            reportName: 'CBC - 2026-09-16',
            status: 'PROCESSING',
          ),
        ],
      );
      await tester.pumpWidget(
        _routerApp(
          initialLocation: AppRoutes.reportsUpload,
          repository: repository,
          picker: _SequencePicker([_file()]),
          uploadInitialDate: DateTime(2026, 9, 16),
        ),
      );
      await tester.pumpAndSettle();

      await _selectFileAndType(tester);
      await tester.tap(find.byKey(_submitKey));
      // The processing chip spins, so pump frames instead of settling.
      for (var i = 0; i < 10; i++) {
        await tester.pump(const Duration(milliseconds: 100));
      }

      expect(repository.uploadCallCount, 1);
      expect(repository.getReportsCallCount, greaterThanOrEqualTo(1));
      expect(find.byType(ReportsPage), findsOneWidget);
      expect(find.text('Processing'), findsOneWidget);
      expect(
        find.text('Report uploaded successfully. Processing has started.'),
        findsOneWidget,
      );
    });
  });
}

AppButton _submit(WidgetTester tester) =>
    tester.widget<AppButton>(find.byKey(_submitKey));

AppChoiceChip _typeChip(WidgetTester tester, String value) =>
    tester.widget<AppChoiceChip>(find.byKey(ValueKey('report-type-$value')));

Future<void> _setSurface(
  WidgetTester tester, {
  Size size = const Size(430, 1200),
}) async {
  tester.view.physicalSize = size;
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Future<void> _tapVisible(WidgetTester tester, Key key) async {
  await tester.ensureVisible(find.byKey(key));
  await tester.pumpAndSettle();
  await tester.tap(find.byKey(key));
  await tester.pumpAndSettle();
}

Future<void> _selectFileAndType(WidgetTester tester) async {
  await _tapVisible(tester, const ValueKey('upload-file-area'));
  await _tapVisible(tester, const ValueKey('report-type-CBC'));
}

Widget _uploadApp({
  ReportsRepository? repository,
  ReportFilePicker? picker,
  DateTime? initialReportDate,
  Locale locale = const Locale('en'),
}) {
  final router = GoRouter(
    initialLocation: AppRoutes.reportsUpload,
    routes: [
      GoRoute(path: AppRoutes.dashboard, builder: (_, _) => const Text('Home')),
      GoRoute(
        path: AppRoutes.reports,
        builder: (_, _) => const Text('Reports destination'),
      ),
      GoRoute(
        path: AppRoutes.reportsUpload,
        builder: (_, _) =>
            UploadReportPage(initialReportDate: initialReportDate),
      ),
    ],
  );

  return _testProviderScope(
    repository: repository ?? _FakeReportsRepository(),
    picker: picker ?? _SequencePicker(const []),
    child: MaterialApp.router(
      locale: locale,
      routerConfig: router,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

Widget _testProviderScope({
  required Widget child,
  required ReportsRepository repository,
  required ReportFilePicker picker,
  bool signedOutMeals = false,
}) {
  return ProviderScope(
    overrides: [
      if (signedOutMeals) mealUserIdProvider.overrideWith((ref) => null),
      reportsRepositoryProvider.overrideWith((ref) => repository),
      reportFilePickerProvider.overrideWith((ref) => picker),
      currentDateProvider.overrideWith((ref) => DateTime(2026, 9, 16)),
      profileOptionalDetailsBadgeProvider.overrideWith(
        (ref) => const AsyncValue.data(false),
      ),
    ],
    child: child,
  );
}

Widget _routerApp({
  required String initialLocation,
  required ReportsRepository repository,
  required ReportFilePicker picker,
  DateTime? uploadInitialDate,
}) {
  final router = GoRouter(
    initialLocation: initialLocation,
    routes: [
      GoRoute(path: AppRoutes.dashboard, builder: (_, _) => const Text('Home')),
      GoRoute(path: AppRoutes.reports, builder: (_, _) => const ReportsPage()),
      GoRoute(
        path: AppRoutes.reportsUpload,
        builder: (_, _) =>
            UploadReportPage(initialReportDate: uploadInitialDate),
      ),
    ],
  );

  return _testProviderScope(
    repository: repository,
    picker: picker,
    child: MaterialApp.router(
      routerConfig: router,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

Widget _quickActionApp({
  required ReportsRepository repository,
  required ReportFilePicker picker,
}) {
  final router = GoRouter(
    initialLocation: AppRoutes.dashboard,
    routes: [
      GoRoute(
        path: AppRoutes.dashboard,
        builder: (_, _) => const Scaffold(body: DashboardQuickActions()),
      ),
      GoRoute(
        path: AppRoutes.reportsUpload,
        builder: (_, _) => const UploadReportPage(),
      ),
    ],
  );

  return _testProviderScope(
    repository: repository,
    picker: picker,
    signedOutMeals: true,
    child: MaterialApp.router(
      routerConfig: router,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      supportedLocales: AppLocalizations.supportedLocales,
    ),
  );
}

/// A small file whose bytes match its extension's signature.
PickedReportFile _file({String name = 'report.pdf'}) {
  final extension = name.split('.').last;
  final bytes = switch (extension) {
    'png' => [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a],
    'jpg' || 'jpeg' => [0xff, 0xd8, 0xff, 0xe0],
    _ => [0x25, 0x50, 0x44, 0x46, 0x2d],
  };
  return PickedReportFile(
    name: name,
    extension: extension,
    bytes: Uint8List.fromList(bytes),
  );
}

MedicalReportSummary _report({
  required String reportId,
  required String reportName,
  required String status,
}) {
  return MedicalReportSummary(
    reportId: reportId,
    reportName: reportName,
    reportType: 'CBC',
    detectedReportTypes: const [],
    status: status,
    reportDate: '2026-09-16',
    uploadedAt: '2026-09-16T12:00:00Z',
  );
}

/// Returns the given files one per pick (then null).
class _SequencePicker implements ReportFilePicker {
  _SequencePicker(this.files);

  final List<PickedReportFile?> files;
  int _calls = 0;

  @override
  Future<PickedReportFile?> pickReportFile() async {
    final call = _calls++;
    return call < files.length ? files[call] : null;
  }
}

class _FakeReportsRepository implements ReportsRepository {
  _FakeReportsRepository({
    this.reports = const [],
    this.failUpload = false,
    this.holdUploadOpen = false,
    this.uploadError,
  });

  final List<MedicalReportSummary> reports;
  final bool failUpload;
  final bool holdUploadOpen;
  final Object? uploadError;
  final Completer<UploadMedicalReportResponse> heldUpload = Completer();
  int uploadCallCount = 0;
  int getReportsCallCount = 0;
  UploadMedicalReportRequest? lastUploadRequest;

  void completeHeldUpload() {
    if (!heldUpload.isCompleted) {
      heldUpload.complete(
        const UploadMedicalReportResponse(
          reportId: 'rep-uploaded',
          status: 'PROCESSING',
        ),
      );
    }
  }

  @override
  Future<GetMedicalReportsResponse> getReports() async {
    getReportsCallCount += 1;
    return GetMedicalReportsResponse(reports: reports);
  }

  @override
  Future<GetMedicalReportResponse> getReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<ReportInsightResponse> getReportInsight(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<RetryMedicalReportResponse> retryReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<void> deleteReport(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<ReportFileResponse> getReportFile(String reportId) {
    throw UnimplementedError();
  }

  @override
  Future<UploadMedicalReportResponse> uploadReport(
    UploadMedicalReportRequest request,
  ) async {
    uploadCallCount += 1;
    lastUploadRequest = request;

    if (failUpload) {
      throw Exception('upload failed');
    }
    if (uploadError != null) throw uploadError!;
    if (holdUploadOpen) {
      return heldUpload.future;
    }

    return const UploadMedicalReportResponse(
      reportId: 'rep-uploaded',
      status: 'PROCESSING',
    );
  }
}
