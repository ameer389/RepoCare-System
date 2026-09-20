import 'dart:typed_data';

enum ReportFileKind { pdf, jpeg, png, unsupported }

class ReportFileResponse {
  const ReportFileResponse({
    required this.bytes,
    required this.contentType,
    this.filename,
  });

  final Uint8List bytes;
  final String contentType;
  final String? filename;

  ReportFileKind get kind {
    final normalized = contentType.split(';').first.trim().toLowerCase();
    return switch (normalized) {
      'application/pdf' => ReportFileKind.pdf,
      'image/jpeg' => ReportFileKind.jpeg,
      'image/jpg' => ReportFileKind.jpeg,
      'image/png' => ReportFileKind.png,
      _ => ReportFileKind.unsupported,
    };
  }
}
