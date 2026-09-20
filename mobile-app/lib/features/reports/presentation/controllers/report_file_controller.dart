import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../data/models/report_file_response.dart';
import '../providers/reports_providers.dart';

enum ReportFileLoadStatus { loaded, unsupported, notFound, failure }

class ReportFileState {
  const ReportFileState({required this.status, this.file});

  final ReportFileLoadStatus status;
  final ReportFileResponse? file;
}

class ReportFileController extends AsyncNotifier<ReportFileState> {
  ReportFileController(this._reportId);

  final String _reportId;

  @override
  Future<ReportFileState> build() {
    return _load();
  }

  Future<void> retry() async {
    state = const AsyncLoading();
    state = await AsyncValue.guard(_load);
  }

  Future<ReportFileState> _load() async {
    try {
      final file = await ref
          .read(reportsRepositoryProvider)
          .getReportFile(_reportId);
      if (file.kind == ReportFileKind.unsupported) {
        return ReportFileState(
          status: ReportFileLoadStatus.unsupported,
          file: file,
        );
      }

      return ReportFileState(status: ReportFileLoadStatus.loaded, file: file);
    } on DioException catch (error) {
      if (error.response?.statusCode == 404) {
        return const ReportFileState(status: ReportFileLoadStatus.notFound);
      }

      return const ReportFileState(status: ReportFileLoadStatus.failure);
    } catch (_) {
      return const ReportFileState(status: ReportFileLoadStatus.failure);
    }
  }
}
