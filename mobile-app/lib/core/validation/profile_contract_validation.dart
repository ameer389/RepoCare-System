class ProfileContractValidation {
  static bool name(String value) =>
      value.trim().isNotEmpty && value.length <= 100;
  static bool age(int? value) => value != null && value >= 1 && value <= 120;
  static bool height(double? value) =>
      value != null && value.isFinite && value >= 50 && value <= 250;
  static bool weight(double? value) =>
      value != null && value.isFinite && value >= 2 && value <= 400;

  // The backend compares exact String values for duplicates.
  static bool list(List<String> values) =>
      values.length <= 20 &&
      values.every((value) => value.trim().isNotEmpty && value.length <= 100) &&
      values.toSet().length == values.length;
}
