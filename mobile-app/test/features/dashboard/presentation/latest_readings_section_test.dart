import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/features/dashboard/data/models/latest_sensor_readings_response.dart';
import 'package:mobile/features/dashboard/presentation/widgets/latest_readings_section.dart';
import 'package:mobile/l10n/app_localizations.dart';

void main() {
  testWidgets('bodyTemperature shows backend value in Celsius', (tester) async {
    final reading = SensorReadingModel.fromJson({
      'readingId': 'r1',
      'deviceId': 'd1',
      'deviceName': 'Band',
      'readingType': 'bodyTemperature',
      'value': 36.5,
      'unit': 'celsius',
      'quality': 'VALID',
      'source': 'REPOCARE_BAND',
      'recordedAt': '2026-11-26T08:00:00Z',
      'receivedAt': '2026-11-26T08:00:01Z',
      'syncBatchId': 'batch',
    });
    await tester.pumpWidget(
      MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: Scaffold(
          body: LatestReadingsSection(
            readings: [reading],
            hasError: false,
            onRetry: () {},
          ),
        ),
      ),
    );
    expect(find.text('WRIST TEMPERATURE'), findsOneWidget);
    expect(find.text('36.5'), findsOneWidget);
    expect(find.text('°C'), findsOneWidget);
  });
}
