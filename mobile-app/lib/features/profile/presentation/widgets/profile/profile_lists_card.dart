import 'package:flutter/material.dart';

import 'profile_section.dart';

/// A titled white card holding two labelled lists (e.g. Conditions & goals),
/// separated by a divider.
class ProfileListsCard extends StatelessWidget {
  const ProfileListsCard({
    required this.title,
    required this.first,
    required this.second,
    super.key,
  });

  final String title;
  final Widget first;
  final Widget second;

  @override
  Widget build(BuildContext context) {
    return ProfileSection(
      title: title,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          first,
          const Padding(
            padding: EdgeInsets.symmetric(vertical: 14),
            child: Divider(height: 1),
          ),
          second,
        ],
      ),
    );
  }
}
