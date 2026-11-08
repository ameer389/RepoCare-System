import '../../../../core/network/dio_client.dart';
import '../../../../core/network/models/api_response.dart';
import '../models/trends_response.dart';

class TrendsRemoteDatasource {
  const TrendsRemoteDatasource(this._client);
  final DioClient _client;

  Future<GetTrendsResponse> getTrends({
    String? category,
    DateTime? from,
    DateTime? to,
    int? limit,
  }) async {
    if (limit != null && limit <= 0) throw ArgumentError.value(limit, 'limit');
    String date(DateTime value) =>
        '${value.year.toString().padLeft(4, '0')}-${value.month.toString().padLeft(2, '0')}-${value.day.toString().padLeft(2, '0')}';
    final query = <String, dynamic>{};
    if (category != null) query['category'] = category;
    if (from != null) query['from'] = date(from);
    if (to != null) query['to'] = date(to);
    if (limit != null) query['limit'] = limit;
    final response = await _client.dio.get<Map<String, dynamic>>(
      '/trends',
      queryParameters: query.isEmpty ? null : query,
    );
    final body = response.data ?? const <String, dynamic>{};
    if (body['success'] != true || body['data'] == null) {
      throw StateError('Trends response did not include trend data.');
    }
    final envelope = ApiResponse<GetTrendsResponse>.fromJson(
      body,
      (raw) => GetTrendsResponse.fromJson(
        raw is Map<String, dynamic>
            ? raw
            : throw const FormatException('Missing trends data'),
      ),
    );
    if (!envelope.success || envelope.data == null) {
      throw StateError('Trends response did not include trend data.');
    }
    return envelope.data!;
  }
}
