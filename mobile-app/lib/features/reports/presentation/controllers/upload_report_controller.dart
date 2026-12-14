import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import '../../../../core/cache/session_cache.dart';
import '../../../../core/network/validation_errors.dart';

import '../../data/models/upload_medical_report_request.dart';
import '../../data/models/upload_medical_report_response.dart';
import '../../../dashboard/presentation/providers/dashboard_providers.dart';
import '../providers/reports_providers.dart';

enum UploadReportSubmissionStatus { idle, submitting, success, failure }

enum UploadReportFailureKind {
  invalidRequest,
  authenticationRequired,
  unauthorized,
  fileTooLarge,
  reportNameInvalid,
  timeout,
  unknown,
}

class UploadReportSubmissionState {
  const UploadReportSubmissionState({
    this.status = UploadReportSubmissionStatus.idle,
    this.response,
    this.failureKind,
  });

  final UploadReportSubmissionStatus status;
  final UploadMedicalReportResponse? response;
  final UploadReportFailureKind? failureKind;

  bool get isSubmitting => status == UploadReportSubmissionStatus.submitting;
}

class UploadReportController extends Notifier<UploadReportSubmissionState> {
  @override
  UploadReportSubmissionState build() {
    return const UploadReportSubmissionState();
  }

  Future<UploadMedicalReportResponse?> submit(
    UploadMedicalReportRequest request,
  ) async {
    if (state.isSubmitting) {
      return null;
    }

    state = const UploadReportSubmissionState(
      status: UploadReportSubmissionStatus.submitting,
    );

    try {
      final response = await ref
          .read(reportsRepositoryProvider)
          .uploadReport(request);
      ref.refreshSessionData(reportsControllerProvider);
      ref.refreshSessionData(dashboardControllerProvider);
      state = UploadReportSubmissionState(
        status: UploadReportSubmissionStatus.success,
        response: response,
      );
      return response;
    } on Object catch (error) {
      state = UploadReportSubmissionState(
        status: UploadReportSubmissionStatus.failure,
        failureKind: _failureKind(error),
      );
      return null;
    }
  }
}

UploadReportFailureKind _failureKind(Object error) {
  if (error is DioException) {
    if (error.type == DioExceptionType.connectionTimeout ||
        error.type == DioExceptionType.receiveTimeout ||
        error.type == DioExceptionType.sendTimeout) {
      return UploadReportFailureKind.timeout;
    }

    return switch (error.response?.statusCode) {
      400 => UploadReportFailureKind.invalidRequest,
      401 => UploadReportFailureKind.authenticationRequired,
      403 => UploadReportFailureKind.unauthorized,
      413 => UploadReportFailureKind.fileTooLarge,
      422 when validationFields(error).containsKey('reportName') =>
        UploadReportFailureKind.reportNameInvalid,
      500 => UploadReportFailureKind.unknown,
      _ => UploadReportFailureKind.unknown,
    };
  }

  return UploadReportFailureKind.unknown;
}
