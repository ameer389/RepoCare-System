import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/routing/app_router.dart';
import 'package:mobile/core/theme/app_colors.dart';
import 'package:mobile/core/widgets/app_status_chip.dart';
import 'package:mobile/features/alerts/data/models/alert_response.dart';
import 'package:mobile/features/alerts/presentation/alert_presentation.dart';
import 'package:mobile/l10n/app_localizations_ar.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

final en = AppLocalizationsEn();
final ar = AppLocalizationsAr();

void main() {
  group('alertSeverityTone / alertSeverityLabel', () {
    test('HIGH is high, MEDIUM is amber (low), LOW and unknown neutral', () {
      expect(alertSeverityTone(AlertSeverity.high), AppStatusTone.high);
      expect(alertSeverityTone(AlertSeverity.medium), AppStatusTone.low);
      expect(alertSeverityTone(AlertSeverity.low), AppStatusTone.neutral);
      expect(alertSeverityTone(AlertSeverity.unknown), AppStatusTone.neutral);
    });

    test('labels are plain words; unknown has none', () {
      expect(alertSeverityLabel(AlertSeverity.high, en), 'Important');
      expect(alertSeverityLabel(AlertSeverity.medium, en), 'Medium');
      expect(alertSeverityLabel(AlertSeverity.low, en), 'Info');
      expect(alertSeverityLabel(AlertSeverity.high, ar), 'مهم');
      expect(alertSeverityLabel(AlertSeverity.medium, ar), 'متوسط');
      expect(alertSeverityLabel(AlertSeverity.low, ar), 'للعلم');
      expect(alertSeverityLabel(AlertSeverity.unknown, en), isNull);
    });
  });

  group('alertPresentation fallback copy', () {
    final cases = <String, (String, String?, String, String?)>{
      'ABNORMAL_BIOMARKER': (
        'نتائج تحتاج انتباهك',
        'بعض نتائج تقريرك خارج النطاق المرجعي.',
        'Results need your attention',
        'Some results in your report are outside the reference range.',
      ),
      'REPORT_PROCESSING_FAILED': (
        'تعذّرت معالجة التقرير',
        'حاول رفع التقرير مرة أخرى بصورة أوضح.',
        "Report couldn't be processed",
        'Try uploading the report again with a clearer file.',
      ),
      'REPORT_UNSUPPORTED': (
        'نوع تقرير غير مدعوم',
        'لم نتعرف على تحاليل مدعومة في هذا التقرير.',
        'Unsupported report type',
        "We couldn't find supported tests in this report.",
      ),
      'PROFILE_INCOMPLETE': (
        'أكمل ملفك الصحي',
        'بعض البيانات تساعدنا على حساب نتيجتك بدقة.',
        'Complete your health profile',
        'Some details help us calculate your score accurately.',
      ),
      'DEVICE_LOW_BATTERY': (
        'بطارية الجهاز منخفضة',
        'اشحن جهازك لتستمر القراءات.',
        'Device battery is low',
        'Charge your device to keep readings coming.',
      ),
      'DEVICE_DISCONNECTED': (
        'لم تصل قراءات جديدة',
        'تأكد من اتصال جهازك.',
        'No new readings',
        'Check that your device is connected.',
      ),
      'SENSOR_SYNC_STALE': (
        'لم تصل قراءات جديدة',
        'تأكد من اتصال جهازك.',
        'No new readings',
        'Check that your device is connected.',
      ),
      'MEAL_HIGH_RISK': (
        'ملاحظة على وجبتك',
        'وجبتك مرتبطة بنتائج في تقاريرك.',
        'A note about your meal',
        'Your meal relates to results in your reports.',
      ),
      'SOMETHING_NEW': ('تنبيه جديد', null, 'New alert', null),
    };

    for (final MapEntry(key: reason, value: copy) in cases.entries) {
      test('$reason: English backend text is replaced in Arabic', () {
        final p = alertPresentation(_alert(reasonCode: reason), ar);
        expect(p.title, copy.$1);
        expect(p.message, copy.$2);
      });

      test('$reason: Arabic backend text is replaced in English', () {
        final p = alertPresentation(
          _alert(
            reasonCode: reason,
            title: 'عنوان من الخادم',
            message: 'رسالة من الخادم',
          ),
          en,
        );
        expect(p.title, copy.$3);
        expect(p.message, copy.$4);
      });
    }

    test('backend text in the UI language is shown as is', () {
      final english = alertPresentation(_alert(), en);
      expect(english.title, 'Backend title');
      expect(english.message, 'Backend message.');

      final arabic = alertPresentation(
        _alert(title: 'عنوان عربي', message: 'رسالة عربية.'),
        ar,
      );
      expect(arabic.title, 'عنوان عربي');
      expect(arabic.message, 'رسالة عربية.');
    });

    test('blank backend text falls back', () {
      final p = alertPresentation(_alert(title: '  ', message: ''), en);
      expect(p.title, 'Results need your attention');
      expect(p.message, startsWith('Some results'));
    });

    test('reason codes are matched case-insensitively', () {
      final p = alertPresentation(
        _alert(reasonCode: ' profile_incomplete '),
        ar,
      );
      expect(p.title, 'أكمل ملفك الصحي');
    });
  });

  group('alertPresentation icon and tint', () {
    test('abnormal biomarker follows the severity tone', () {
      final high = alertPresentation(_alert(severity: AlertSeverity.high), en);
      expect(high.icon, Icons.warning_amber_rounded);
      expect(high.tint, AppColors.highTint);
      final medium = alertPresentation(
        _alert(severity: AlertSeverity.medium),
        en,
      );
      expect(medium.tint, AppColors.lowTint);
      final low = alertPresentation(_alert(severity: AlertSeverity.low), en);
      expect(low.tint, AppColors.neutralTint);
    });

    test('other reasons use their fixed tint', () {
      AlertPresentation of(String reason) =>
          alertPresentation(_alert(reasonCode: reason), en);
      expect(of('REPORT_PROCESSING_FAILED').tint, AppColors.highTint);
      expect(of('REPORT_UNSUPPORTED').tint, AppColors.neutralTint);
      expect(of('PROFILE_INCOMPLETE').tint, AppColors.brandTint);
      expect(of('PROFILE_INCOMPLETE').icon, Icons.person_outline_rounded);
      expect(of('DEVICE_LOW_BATTERY').tint, AppColors.lowTint);
      expect(of('DEVICE_LOW_BATTERY').icon, Icons.battery_alert_rounded);
      expect(of('DEVICE_DISCONNECTED').icon, Icons.link_off_rounded);
      expect(of('SENSOR_SYNC_STALE').tint, AppColors.neutralTint);
      expect(of('MEAL_HIGH_RISK').icon, Icons.restaurant_rounded);
      expect(of('MEAL_HIGH_RISK').tint, AppColors.lowTint);
      expect(of('UNKNOWN_REASON').icon, Icons.notifications_none_rounded);
    });
  });

  group('alertRoute and action label', () {
    test('report reasons open the source report', () {
      for (final reason in [
        'ABNORMAL_BIOMARKER',
        'REPORT_PROCESSING_FAILED',
        'REPORT_UNSUPPORTED',
        'FUTURE_REASON',
      ]) {
        final alert = _alert(reasonCode: reason, sourceId: 'rep-7');
        expect(alertRoute(alert), AppRoutes.reportDetails('rep-7'));
        expect(alertPresentation(alert, en).actionLabel, 'View report');
      }
    });

    test('profile opens edit profile, devices open devices', () {
      final profile = _alert(
        reasonCode: 'PROFILE_INCOMPLETE',
        sourceType: AlertSourceType.profile,
        sourceId: null,
      );
      expect(alertRoute(profile), AppRoutes.profileEdit);
      expect(alertPresentation(profile, ar).actionLabel, 'إكمال الملف');

      for (final reason in [
        'DEVICE_LOW_BATTERY',
        'DEVICE_DISCONNECTED',
        'SENSOR_SYNC_STALE',
      ]) {
        final device = _alert(
          reasonCode: reason,
          sourceType: AlertSourceType.device,
          sourceId: 'dev-1',
        );
        expect(alertRoute(device), AppRoutes.devices);
        expect(alertPresentation(device, ar).actionLabel, 'الأجهزة');
      }
    });

    test('meal alert opens the source meal', () {
      final meal = _alert(
        reasonCode: 'MEAL_HIGH_RISK',
        sourceType: AlertSourceType.mealAnalysis,
        sourceId: 'meal-3',
      );
      expect(alertRoute(meal), AppRoutes.mealDetails('meal-3'));
      expect(alertPresentation(meal, en).actionLabel, 'View meal');
      expect(alertPresentation(meal, ar).actionLabel, 'عرض الوجبة');
    });

    test('no source means no route and no action', () {
      final cases = [
        _alert(sourceId: null),
        _alert(sourceId: '  '),
        _alert(sourceType: AlertSourceType.device, sourceId: 'dev-1'),
        _alert(reasonCode: 'MEAL_HIGH_RISK', sourceId: 'rep-1'),
        _alert(
          reasonCode: 'MEAL_HIGH_RISK',
          sourceType: AlertSourceType.mealAnalysis,
          sourceId: null,
        ),
        _alert(reasonCode: 'UNKNOWN', sourceType: AlertSourceType.system),
      ];
      for (final alert in cases) {
        expect(alertRoute(alert), isNull);
        expect(alertPresentation(alert, en).actionLabel, isNull);
      }
    });
  });

  test('alertIsUnsupportedReport needs the report source', () {
    expect(
      alertIsUnsupportedReport(_alert(reasonCode: 'REPORT_UNSUPPORTED')),
      isTrue,
    );
    expect(
      alertIsUnsupportedReport(
        _alert(
          reasonCode: 'REPORT_UNSUPPORTED',
          sourceType: AlertSourceType.system,
        ),
      ),
      isFalse,
    );
    expect(alertIsUnsupportedReport(_alert()), isFalse);
  });
}

AlertResponse _alert({
  String reasonCode = 'ABNORMAL_BIOMARKER',
  String title = 'Backend title',
  String message = 'Backend message.',
  AlertSeverity severity = AlertSeverity.medium,
  AlertSourceType sourceType = AlertSourceType.medicalReport,
  String? sourceId = 'report-1',
}) {
  final at = DateTime.utc(2026, 10, 1, 12);
  return AlertResponse(
    alertId: 'a-1',
    reasonCode: reasonCode,
    title: title,
    message: message,
    severity: severity,
    sourceType: sourceType,
    sourceId: sourceId,
    status: AlertStatus.unread,
    createdAt: at,
    readAt: null,
    dismissedAt: null,
    updatedAt: at,
  );
}
