// API response model for the currently signed-in backend user.
class CurrentUserModel {
  const CurrentUserModel({
    required this.uid,
    required this.email,
    required this.displayName,
    required this.profileCompleted,
  });

  final String uid;
  final String email;
  final String displayName;
  final bool profileCompleted;

  // Converts backend user JSON into a Dart model.
  factory CurrentUserModel.fromJson(Map<String, dynamic> json) {
    return CurrentUserModel(
      uid: json['uid'] as String? ?? '',
      email: json['email'] as String? ?? '',
      displayName: json['displayName'] as String? ?? '',
      profileCompleted: json['profileCompleted'] as bool? ?? false,
    );
  }
}
