import 'dart:typed_data';

import 'package:file_picker/file_picker.dart';

class PickedReportFile {
  const PickedReportFile({
    required this.name,
    required this.extension,
    this.path,
    this.bytes,
  });

  final String name;
  final String extension;
  final String? path;
  final Uint8List? bytes;
}

abstract interface class ReportFilePicker {
  Future<PickedReportFile?> pickReportFile();
}

class FilePickerReportFilePicker implements ReportFilePicker {
  const FilePickerReportFilePicker();

  @override
  Future<PickedReportFile?> pickReportFile() async {
    final file = await FilePicker.pickFile(
      type: FileType.custom,
      allowedExtensions: const ['pdf', 'jpg', 'jpeg', 'png'],
    );

    if (file == null) {
      return null;
    }

    return PickedReportFile(
      name: file.name,
      extension: file.extension ?? _extensionFromName(file.name),
      path: file.path,
      bytes: await file.readAsBytes(),
    );
  }
}

String _extensionFromName(String fileName) {
  final index = fileName.lastIndexOf('.');
  if (index == -1 || index == fileName.length - 1) {
    return '';
  }

  return fileName.substring(index + 1);
}
