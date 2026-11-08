import '../datasources/trends_remote_datasource.dart';
import '../models/trends_response.dart';

class TrendsRepository {
  const TrendsRepository(this._remote);
  final TrendsRemoteDatasource _remote;
  Future<GetTrendsResponse> getTrends() => _remote.getTrends();
}
