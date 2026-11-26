import 'dart:io';

enum MealImageProblem { missing, empty, tooLarge, unsupported, unreadable }

class MealImageException implements Exception {
  const MealImageException(this.problem);
  final MealImageProblem problem;
}

class MealImageValidation {
  static const maxBytes = 5 * 1024 * 1024;

  static Future<void> validate(File file) async {
    try {
      if (!await file.exists()) {
        throw const MealImageException(MealImageProblem.missing);
      }
      final length = await file.length();
      if (length == 0) throw const MealImageException(MealImageProblem.empty);
      if (length > maxBytes) {
        throw const MealImageException(MealImageProblem.tooLarge);
      }
      final stream = file.openRead(0, length < 16 ? length : 16);
      final signature = await stream.expand((part) => part).toList();
      final jpeg =
          signature.length >= 3 &&
          signature[0] == 0xff &&
          signature[1] == 0xd8 &&
          signature[2] == 0xff;
      final png =
          signature.length >= 8 &&
          signature[0] == 0x89 &&
          signature[1] == 0x50 &&
          signature[2] == 0x4e &&
          signature[3] == 0x47;
      final webp =
          signature.length >= 12 &&
          String.fromCharCodes(signature.take(4)) == 'RIFF' &&
          String.fromCharCodes(signature.skip(8).take(4)) == 'WEBP';
      final extension = file.path.split('.').last.toLowerCase();
      if (!((jpeg && (extension == 'jpg' || extension == 'jpeg')) ||
          (png && extension == 'png') ||
          (webp && extension == 'webp'))) {
        throw const MealImageException(MealImageProblem.unsupported);
      }
    } on MealImageException {
      rethrow;
    } on FileSystemException {
      throw const MealImageException(MealImageProblem.unreadable);
    }
  }
}
