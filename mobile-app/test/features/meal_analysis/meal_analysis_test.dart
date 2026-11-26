import 'dart:io';

import 'package:dio/dio.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:mobile/core/network/dio_client.dart';
import 'package:mobile/core/network/interceptors/auth_interceptor.dart';
import 'package:mobile/features/meal_analysis/data/datasources/meal_analysis_remote_datasource.dart';
import 'package:mobile/features/meal_analysis/data/models/meal_analysis.dart';
import 'package:mobile/features/meal_analysis/presentation/pages/meal_analysis_page.dart';
import 'package:mobile/features/meal_analysis/presentation/services/meal_image_validation.dart';
import 'package:mobile/l10n/app_localizations_en.dart';

final completed = <String, dynamic>{
  'mealId': 'meal-1',
  'mealName': null,
  'status': 'COMPLETED',
  'detectedFoods': [
    {'name': 'Rice', 'confidence': null},
  ],
  'estimatedCalories': 420,
  'nutritionSummary': 'Backend summary',
  'riskLevel': 'UNKNOWN',
  'createdAt': '2026-11-25T12:15:00Z',
  'updatedAt': '2026-11-25T12:16:00Z',
};
Map<String, dynamic> envelope(Object? data, {bool success = true}) => {
  'success': success,
  'message': '',
  'data': data,
  'errors': null,
};

void main() {
  test('all meal endpoints inherit the effective Accept-Language', () async {
    var locale = const Locale('ar');
    final client = DioClient(
      authInterceptor: _TestAuthInterceptor(),
      effectiveLocale: () => locale,
    );
    final languages = <String?>[];
    client.dio.interceptors.add(
      InterceptorsWrapper(
        onRequest: (options, handler) {
          languages.add(options.headers['Accept-Language'] as String?);
          final data = options.method == 'DELETE'
              ? envelope(null)
              : options.path == '/meals'
              ? envelope({
                  'meals': [completed],
                })
              : envelope(completed);
          handler.resolve(
            Response(requestOptions: options, statusCode: 200, data: data),
          );
        },
      ),
    );
    final dir = await Directory.systemTemp.createTemp('meal-language-test');
    addTearDown(() => dir.delete(recursive: true));
    final image = File('${dir.path}/meal.jpg');
    await image.writeAsBytes([0xff, 0xd8, 0xff, 0xd9]);
    final remote = MealAnalysisRemoteDatasource(client);
    await remote.analyze(image);
    await remote.list();
    locale = const Locale('en');
    await remote.get('meal-1');
    await remote.delete('meal-1');
    expect(languages, ['ar', 'ar', 'en', 'en']);
  });
  test('rate limit seconds round up and missing header stays generic', () {
    final l10n = AppLocalizationsEn();
    expect(mealRateLimitMessage(l10n, '61'), contains('2 minutes'));
    expect(mealRateLimitMessage(l10n, '60'), contains('1 minute.'));
    expect(
      mealRateLimitMessage(l10n, null),
      'Analysis limit reached. Try again later.',
    );
    expect(
      mealRateLimitMessage(l10n, 'bad'),
      'Analysis limit reached. Try again later.',
    );
  });

  test('upload HTTP errors distinguish image and rate limit responses', () {
    final l10n = AppLocalizationsEn();
    DioException failure(int status, {Object? body, String? retryAfter}) {
      final options = RequestOptions(path: '/meals/analyze');
      return DioException(
        requestOptions: options,
        response: Response(
          requestOptions: options,
          statusCode: status,
          data: body,
          headers: Headers.fromMap({
            if (retryAfter != null) 'retry-after': [retryAfter],
          }),
        ),
      );
    }

    final imageBody = {
      'errors': [
        {'field': 'image', 'message': 'any localized backend message'},
      ],
    };
    expect(
      mealUploadErrorMessage(l10n, failure(400, body: imageBody)),
      l10n.mealImageUnreadable,
    );
    expect(
      mealUploadErrorMessage(l10n, failure(413, body: imageBody)),
      l10n.mealImageTooLarge,
    );
    expect(mealUploadErrorMessage(l10n, failure(413)), l10n.mealImageTooLarge);
    expect(
      mealUploadErrorMessage(l10n, failure(429, retryAfter: '61')),
      contains('2 minutes'),
    );
    expect(mealUploadErrorMessage(l10n, failure(429)), l10n.mealRateLimited);
  });

  test('new meal fields and historical absence parse safely', () {
    final note = {
      'key': 'K',
      'kind': 'POSITIVE',
      'text': 'تقرير \u20662026-06-20\u2069',
      'biomarker': 'HBA1C',
      'reportDate': '2026-06-20',
      'source': 'Source',
    };
    final meal = MealAnalysis.fromJson({
      ...completed,
      'detectedFoods': [
        {'name': 'Rice', 'category': 'FUTURE_VALUE', 'confidence': null},
      ],
      'mealNotes': [note],
      'riskLevel': 'NO_ATTENTION',
    });
    expect(meal.mealNotes.single.text, note['text']);
    expect(meal.mealNotes.single.kind, 'POSITIVE');
    expect(meal.detectedFoods.single.category, 'FUTURE_VALUE');
    expect(MealAnalysis.fromJson(completed).mealNotes, isEmpty);
    expect(
      MealAnalysis.fromJson(completed).detectedFoods.single.category,
      isNull,
    );
  });
  test('parses completed and failed meals without inventing values', () {
    final meal = MealAnalysis.fromJson(completed);
    expect(meal.mealName, isNull);
    expect(meal.detectedFoods.single.confidence, isNull);
    expect(meal.estimatedCalories, 420);
    expect(meal.riskLevel, 'UNKNOWN');
    expect(meal.createdAt.isUtc, isTrue);
    final failed = MealAnalysis.fromJson({
      ...completed,
      'status': 'FAILED',
      'detectedFoods': [],
      'estimatedCalories': null,
    });
    expect(failed.failed, isTrue);
    expect(failed.detectedFoods, isEmpty);
    expect(failed.estimatedCalories, isNull);
    expect(
      () => MealAnalysis.fromJson({...completed, 'createdAt': 'bad'}),
      throwsFormatException,
    );
    expect(
      () => MealAnalysis.fromJson({...completed, 'detectedFoods': 'rice'}),
      throwsFormatException,
    );
  });

  test('validates bytes, extension, size, and empty images', () async {
    final dir = await Directory.systemTemp.createTemp('meal-test');
    addTearDown(() => dir.delete(recursive: true));
    final jpeg = File('${dir.path}/meal.jpg');
    await jpeg.writeAsBytes([0xff, 0xd8, 0xff, 0xd9]);
    await MealImageValidation.validate(jpeg);
    final heic = File('${dir.path}/meal.heic');
    await heic.writeAsBytes([0xff, 0xd8, 0xff]);
    await expectLater(
      MealImageValidation.validate(heic),
      throwsA(isA<MealImageException>()),
    );
    final empty = File('${dir.path}/empty.png');
    await empty.create();
    await expectLater(
      MealImageValidation.validate(empty),
      throwsA(isA<MealImageException>()),
    );
    final large = File('${dir.path}/large.jpg');
    await large.writeAsBytes(List.filled(MealImageValidation.maxBytes + 1, 0));
    await expectLater(
      MealImageValidation.validate(large),
      throwsA(isA<MealImageException>()),
    );
  });

  test('uses backend endpoints and exactly one multipart image', () async {
    final client = DioClient();
    client.dio.interceptors.clear();
    final calls = <String>[];
    client.dio.interceptors.add(
      InterceptorsWrapper(
        onRequest: (options, handler) {
          calls.add('${options.method} ${options.path}');
          if (options.path == '/meals/analyze') {
            final data = options.data as FormData;
            expect(data.files.single.key, 'image');
            expect(
              data.fields.any(
                (field) => field.key == 'mealName' && field.value == 'Lunch',
              ),
              isTrue,
            );
            expect(
              data.fields.any(
                (field) => field.key == 'notes' && field.value == 'Homemade',
              ),
              isTrue,
            );
            handler.resolve(
              Response(
                requestOptions: options,
                statusCode: 201,
                data: envelope(completed),
              ),
            );
          } else if (options.method == 'DELETE') {
            handler.resolve(
              Response(
                requestOptions: options,
                statusCode: 200,
                data: envelope(null),
              ),
            );
          } else if (options.path == '/meals') {
            handler.resolve(
              Response(
                requestOptions: options,
                data: envelope({
                  'meals': [completed],
                }),
              ),
            );
          } else {
            handler.resolve(
              Response(requestOptions: options, data: envelope(completed)),
            );
          }
        },
      ),
    );
    final remote = MealAnalysisRemoteDatasource(client);
    final dir = await Directory.systemTemp.createTemp('meal-api-test');
    addTearDown(() => dir.delete(recursive: true));
    final image = File('${dir.path}/meal.jpg');
    await image.writeAsBytes([0xff, 0xd8, 0xff, 0xd9]);
    expect(
      (await remote.analyze(
        image,
        mealName: 'Lunch',
        notes: 'Homemade',
      )).mealId,
      'meal-1',
    );
    expect((await remote.list()).single.mealId, 'meal-1');
    expect((await remote.get('meal-1')).mealId, 'meal-1');
    await remote.delete('meal-1');
    expect(calls, [
      'POST /meals/analyze',
      'GET /meals',
      'GET /meals/meal-1',
      'DELETE /meals/meal-1',
    ]);
  });

  test('422 with structured saved failure returns its meal ID', () async {
    final client = DioClient();
    client.dio.interceptors.clear();
    client.dio.interceptors.add(
      InterceptorsWrapper(
        onRequest: (options, handler) {
          handler.reject(
            DioException(
              requestOptions: options,
              response: Response(
                requestOptions: options,
                statusCode: 422,
                data: envelope({
                  ...completed,
                  'status': 'FAILED',
                  'estimatedCalories': null,
                  'detectedFoods': [],
                }, success: false),
              ),
              type: DioExceptionType.badResponse,
            ),
          );
        },
      ),
    );
    final remote = MealAnalysisRemoteDatasource(client);
    final dir = await Directory.systemTemp.createTemp('meal-422-test');
    addTearDown(() => dir.delete(recursive: true));
    final image = File('${dir.path}/meal.jpg');
    await image.writeAsBytes([0xff, 0xd8, 0xff, 0xd9]);
    final meal = await remote.analyze(image);
    expect(meal.failed, isTrue);
    expect(meal.mealId, 'meal-1');
  });

  test(
    'validation 422 and server errors are never mistaken for saved meals',
    () async {
      for (final code in [400, 401, 413, 415, 422, 500]) {
        final client = DioClient();
        client.dio.interceptors.clear();
        var posts = 0;
        client.dio.interceptors.add(
          InterceptorsWrapper(
            onRequest: (options, handler) {
              posts++;
              handler.reject(
                DioException(
                  requestOptions: options,
                  response: Response(
                    requestOptions: options,
                    statusCode: code,
                    data: envelope(
                      code == 422 ? {'errors': []} : null,
                      success: false,
                    ),
                  ),
                  type: DioExceptionType.badResponse,
                ),
              );
            },
          ),
        );
        final dir = await Directory.systemTemp.createTemp('meal-error-test');
        try {
          final image = File('${dir.path}/meal.jpg');
          await image.writeAsBytes([0xff, 0xd8, 0xff, 0xd9]);
          await expectLater(
            MealAnalysisRemoteDatasource(client).analyze(image),
            throwsA(isA<DioException>()),
          );
          expect(posts, 1);
        } finally {
          await dir.delete(recursive: true);
        }
      }
    },
  );

  test('history retains backend order', () async {
    final client = DioClient();
    client.dio.interceptors.clear();
    client.dio.interceptors.add(
      InterceptorsWrapper(
        onRequest: (options, handler) {
          handler.resolve(
            Response(
              requestOptions: options,
              data: envelope({
                'meals': [
                  {...completed, 'mealId': 'new'},
                  {...completed, 'mealId': 'old'},
                ],
              }),
            ),
          );
        },
      ),
    );
    expect(
      (await MealAnalysisRemoteDatasource(
        client,
      ).list()).map((meal) => meal.mealId),
      ['new', 'old'],
    );
  });
}

class _TestAuthInterceptor extends AuthInterceptor {
  @override
  void onRequest(RequestOptions options, RequestInterceptorHandler handler) {
    handler.next(options);
  }
}
