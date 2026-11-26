import 'dart:io';

import '../datasources/meal_analysis_remote_datasource.dart';
import '../models/meal_analysis.dart';

class MealAnalysisRepository {
  const MealAnalysisRepository(this.remote);
  final MealAnalysisRemoteDatasource remote;

  Future<MealAnalysis> analyze(File image, {String? mealName, String? notes}) =>
      remote.analyze(image, mealName: mealName, notes: notes);
  Future<List<MealAnalysis>> list() => remote.list();
  Future<MealAnalysis> get(String id) => remote.get(id);
  Future<void> delete(String id) => remote.delete(id);
}
