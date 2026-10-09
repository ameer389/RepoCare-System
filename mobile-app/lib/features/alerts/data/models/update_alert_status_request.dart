enum AlertStatusUpdate {
  read('READ'),
  dismissed('DISMISSED');

  const AlertStatusUpdate(this.apiValue);

  final String apiValue;
}

class UpdateAlertStatusRequest {
  const UpdateAlertStatusRequest({required this.status});

  final AlertStatusUpdate status;

  Map<String, dynamic> toJson() => {'status': status.apiValue};
}
