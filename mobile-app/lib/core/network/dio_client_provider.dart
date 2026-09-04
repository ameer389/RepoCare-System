import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'dio_client.dart';

// Exposes the shared Dio client through Riverpod dependency injection.
final dioClientProvider = Provider<DioClient>((ref) {
  return DioClient();
});
