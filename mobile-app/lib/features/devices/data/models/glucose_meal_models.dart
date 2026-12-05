import 'package:dio/dio.dart';

import 'google_health_models.dart' show asJsonMap;

// Personalized meal intelligence (/glucose/meals/**). Parsing is strict:
// malformed items are dropped, unknown values stay null and are never shown
// as zero. Glucose is mg/dL; every time is a UTC instant shown in local time.

enum MealErrorKind {
  // 404 on the feature routes: meal intelligence is not enabled.
  notAvailable,
  sessionExpired,
  network,
  nameExists,
  eventAlreadyDecided,
  suggestionExpired,
  notFound,
  invalidInput,
  conflict,
  unexpected,
}

class MealException implements Exception {
  const MealException(this.kind, {this.code, this.existingId});

  factory MealException.fromDio(DioException error) {
    final response = error.response;
    if (response == null) {
      return const MealException(MealErrorKind.network);
    }
    final status = response.statusCode;
    if (status == 401) {
      return const MealException(MealErrorKind.sessionExpired);
    }
    final body = asJsonMap(response.data);
    String? code;
    String? existingId;
    final errors = body['errors'];
    for (final entry in errors is List ? errors : const <Object>[]) {
      final map = asJsonMap(entry);
      final message = map['message'];
      if (message is! String) {
        continue;
      }
      if (map['field'] == 'meals') {
        code ??= message;
      } else if (map['field'] == 'existingId') {
        existingId = message;
      }
    }
    if (status == 404 && code == null) {
      return const MealException(MealErrorKind.notAvailable);
    }
    final kind = switch (code) {
      'MEAL_NAME_EXISTS' => MealErrorKind.nameExists,
      'EVENT_ALREADY_DECIDED' => MealErrorKind.eventAlreadyDecided,
      'SUGGESTION_EXPIRED' => MealErrorKind.suggestionExpired,
      'LOG_NOT_FOUND' ||
      'MEAL_NOT_FOUND' ||
      'EVENT_NOT_FOUND' => MealErrorKind.notFound,
      'LOG_ALREADY_LINKED' ||
      'QUESTION_ALREADY_CLOSED' ||
      'REQUEST_ID_CONFLICT' ||
      'MEAL_LIMIT_REACHED' => MealErrorKind.conflict,
      final String _ when status == 400 => MealErrorKind.invalidInput,
      _ => MealErrorKind.unexpected,
    };
    return MealException(kind, code: code, existingId: existingId);
  }

  final MealErrorKind kind;
  final String? code;
  // The existing meal of a taken name (an id, never personal data).
  final String? existingId;
}

class MealItem {
  const MealItem({
    required this.mealId,
    required this.name,
    required this.archived,
  });

  static MealItem? fromJson(Object? json) {
    final map = asJsonMap(json);
    final id = map['mealId'];
    final name = map['name'];
    if (id is! String || name is! String) {
      return null;
    }
    return MealItem(mealId: id, name: name, archived: map['archived'] == true);
  }

  final String mealId;
  final String name;
  final bool archived;
}

class MealContextInfo {
  const MealContextInfo({
    required this.answer,
    this.foodAt,
    this.description,
    this.factors = const [],
    this.note,
  });

  static MealContextInfo? fromJson(Object? json) {
    final map = asJsonMap(json);
    final answer = map['answer'];
    if (answer is! String) {
      return null;
    }
    return MealContextInfo(
      answer: answer,
      foodAt: instant(map['foodAt']),
      description: _string(map['description']),
      factors: List.unmodifiable(
        (map['factors'] is List ? map['factors'] as List : const [])
            .whereType<String>(),
      ),
      note: _string(map['note']),
    );
  }

  // ADDITIONAL_FOOD, NO_ADDITIONAL_FOOD, OTHER_FACTOR or NOT_SURE.
  final String answer;
  final DateTime? foodAt;
  final String? description;
  final List<String> factors;
  final String? note;
}

class MealLogItem {
  const MealLogItem({
    required this.logId,
    required this.mealId,
    required this.mealName,
    required this.eatenAt,
    this.carbsGrams,
    this.carbsRecorded = false,
    this.note,
    this.fromSuggestion = false,
    this.sourceProvider,
    this.sourceEventAt,
    this.recordedCarbsGrams,
    this.context,
  });

  static MealLogItem? fromJson(Object? json) {
    final map = asJsonMap(json);
    final id = map['logId'];
    final mealId = map['mealId'];
    final eatenAt = instant(map['eatenAt']);
    if (id is! String || mealId is! String || eatenAt == null) {
      return null;
    }
    return MealLogItem(
      logId: id,
      mealId: mealId,
      mealName: _string(map['mealName']),
      eatenAt: eatenAt,
      carbsGrams: _double(map['carbsGrams']),
      carbsRecorded: map['carbsOrigin'] == 'RECORDED',
      note: _string(map['note']),
      fromSuggestion: map['origin'] == 'SUGGESTION',
      sourceProvider: _string(map['sourceProvider']),
      sourceEventAt: instant(map['sourceEventAt']),
      recordedCarbsGrams: _double(map['recordedCarbsGrams']),
      context: MealContextInfo.fromJson(map['context']),
    );
  }

  final String logId;
  final String mealId;
  final String? mealName;
  // The user-confirmed eating time.
  final DateTime eatenAt;
  // null: not recorded (never zero).
  final double? carbsGrams;
  // true: copied from a recorded carbohydrate event; false: typed by the user.
  final bool carbsRecorded;
  final String? note;
  final bool fromSuggestion;
  final String? sourceProvider;
  // The recorded event's own time, kept apart from eatenAt.
  final DateTime? sourceEventAt;
  final double? recordedCarbsGrams;
  final MealContextInfo? context;
}

class MealSuggestion {
  const MealSuggestion({
    required this.token,
    required this.eventAt,
    required this.carbsGrams,
    this.linkCandidate,
  });

  static MealSuggestion? fromJson(Object? json) {
    final map = asJsonMap(json);
    final token = map['token'];
    final at = instant(map['eventAt']);
    final carbs = _double(map['carbsGrams']);
    if (token is! String || at == null || carbs == null) {
      return null;
    }
    return MealSuggestion(
      token: token,
      eventAt: at,
      carbsGrams: carbs,
      linkCandidate: MealLogItem.fromJson(map['linkCandidate']),
    );
  }

  final String token;
  final DateTime eventAt;
  // Recorded carbohydrate, not verified nutrition.
  final double carbsGrams;
  final MealLogItem? linkCandidate;
}

class MealQuestion {
  const MealQuestion({
    required this.logId,
    required this.mealName,
    required this.high,
    required this.from,
    required this.to,
  });

  static MealQuestion? fromJson(Object? json) {
    final map = asJsonMap(json);
    final id = map['logId'];
    final kind = map['kind'];
    final from = instant(map['from']);
    final to = instant(map['to']);
    if (id is! String ||
        (kind != 'HIGH' && kind != 'LOW') ||
        from == null ||
        to == null) {
      return null;
    }
    return MealQuestion(
      logId: id,
      mealName: _string(map['mealName']),
      high: kind == 'HIGH',
      from: from,
      to: to,
    );
  }

  final String logId;
  final String? mealName;
  final bool high;
  final DateTime from;
  final DateTime to;
}

class MealPrompts {
  const MealPrompts({
    required this.enabled,
    required this.suggestions,
    this.question,
  });

  factory MealPrompts.fromJson(Map<String, dynamic> json) => MealPrompts(
    enabled: json['promptsEnabled'] != false,
    suggestions: List.unmodifiable(
      _list(
        json['suggestions'],
      ).map(MealSuggestion.fromJson).whereType<MealSuggestion>(),
    ),
    question: MealQuestion.fromJson(json['question']),
  );

  final bool enabled;
  final List<MealSuggestion> suggestions;
  final MealQuestion? question;
}

class MealPoint {
  const MealPoint(this.at, this.mgDl, this.offsetMinutes);

  static MealPoint? fromJson(Object? json) {
    final map = asJsonMap(json);
    final at = instant(map['at']);
    final value = _double(map['mgDl']);
    final offset = _double(map['offsetMinutes']);
    if (at == null || value == null || offset == null) {
      return null;
    }
    return MealPoint(at, value, offset);
  }

  final DateTime at;
  final double mgDl;
  final double offsetMinutes;
}

class MealMilestone {
  const MealMilestone({
    required this.hour,
    required this.status,
    this.sample,
    this.deltaMgDl,
    this.exclusion,
  });

  static MealMilestone? fromJson(Object? json) {
    final map = asJsonMap(json);
    final hour = map['hour'];
    final status = map['status'];
    if (hour is! int || status is! String) {
      return null;
    }
    return MealMilestone(
      hour: hour,
      status: status,
      sample: MealPoint.fromJson(map['sample']),
      deltaMgDl: _double(map['deltaMgDl']),
      exclusion: _string(map['exclusion']),
    );
  }

  final int hour;
  // PENDING, AVAILABLE or MISSING.
  final String status;
  final MealPoint? sample;
  final double? deltaMgDl;
  // null when comparable.
  final String? exclusion;
}

class MealSegment {
  const MealSegment({
    required this.minutes,
    required this.coveragePercent,
    this.peak,
    this.peakDeltaMgDl,
    this.low,
    required this.sustainedHigh,
    required this.sustainedLow,
  });

  static MealSegment? fromJson(Object? json) {
    final map = asJsonMap(json);
    final minutes = _double(map['minutes']);
    final coverage = _double(map['coveragePercent']);
    if (minutes == null || coverage == null) {
      return null;
    }
    return MealSegment(
      minutes: minutes,
      coveragePercent: coverage,
      peak: MealPoint.fromJson(map['peak']),
      peakDeltaMgDl: _double(map['peakDeltaMgDl']),
      low: MealPoint.fromJson(map['low']),
      sustainedHigh: map['sustainedHigh'] == true,
      sustainedLow: map['sustainedLow'] == true,
    );
  }

  final double minutes;
  final double coveragePercent;
  final MealPoint? peak;
  final double? peakDeltaMgDl;
  final MealPoint? low;
  final bool sustainedHigh;
  final bool sustainedLow;
}

class MealInsulin {
  const MealInsulin({
    required this.provider,
    required this.mealLinkedBoluses,
    required this.mealLinkedUnits,
    required this.otherBoluses,
    required this.otherUnits,
  });

  static MealInsulin? fromJson(Object? json) {
    final map = asJsonMap(json);
    final provider = map['provider'];
    final linked = map['mealLinkedBoluses'];
    final linkedUnits = _double(map['mealLinkedUnits']);
    final other = map['otherBoluses'];
    final otherUnits = _double(map['otherUnits']);
    if (provider is! String ||
        linked is! int ||
        linkedUnits == null ||
        other is! int ||
        otherUnits == null) {
      return null;
    }
    return MealInsulin(
      provider: provider,
      mealLinkedBoluses: linked,
      mealLinkedUnits: linkedUnits,
      otherBoluses: other,
      otherUnits: otherUnits,
    );
  }

  final String provider;
  final int mealLinkedBoluses;
  final double mealLinkedUnits;
  final int otherBoluses;
  final double otherUnits;
}

class MealResponse {
  const MealResponse({
    required this.log,
    required this.provider,
    required this.measurement,
    required this.context,
    required this.milestones,
    required this.curve,
    required this.insulin,
    required this.windowEnd,
    this.baseline,
    this.full,
    this.usable,
    this.nextIntakeAt,
    this.nextIntakeKind,
    this.priorIntake = false,
    this.unknownTimeIntake = false,
    this.userReportedNoAdditionalFood = false,
    this.userReportedFactors = false,
    this.sourceEvidence = 'NONE',
    this.excludedSources = 0,
    this.question,
  });

  static MealResponse? fromJson(Map<String, dynamic> json) {
    final log = MealLogItem.fromJson(json['log']);
    final measurement = json['measurement'];
    final context = json['context'];
    final windowEnd = instant(json['windowEnd']);
    if (log == null ||
        measurement is! String ||
        context is! String ||
        windowEnd == null) {
      return null;
    }
    return MealResponse(
      log: log,
      provider: _string(json['provider']),
      measurement: measurement,
      context: context,
      windowEnd: windowEnd,
      baseline: MealPoint.fromJson(json['baseline']),
      milestones: List.unmodifiable(
        _list(
          json['milestones'],
        ).map(MealMilestone.fromJson).whereType<MealMilestone>(),
      ),
      full: MealSegment.fromJson(json['full']),
      usable: MealSegment.fromJson(json['usable']),
      nextIntakeAt: instant(json['nextIntakeAt']),
      nextIntakeKind: _string(json['nextIntakeKind']),
      priorIntake: json['priorIntake'] == true,
      unknownTimeIntake: json['unknownTimeIntake'] == true,
      userReportedNoAdditionalFood:
          json['userReportedNoAdditionalFood'] == true,
      userReportedFactors: json['userReportedFactors'] == true,
      sourceEvidence: _string(json['sourceEvidence']) ?? 'NONE',
      excludedSources: _list(json['excludedSources']).length,
      insulin: List.unmodifiable(
        _list(
          json['insulin'],
        ).map(MealInsulin.fromJson).whereType<MealInsulin>(),
      ),
      curve: List.unmodifiable(
        _list(json['curve']).map(MealPoint.fromJson).whereType<MealPoint>(),
      ),
      question: MealQuestion.fromJson(json['question']),
    );
  }

  final MealLogItem log;
  // NIGHTSCOUT or CARELINK_CSV; null without data.
  final String? provider;
  // AWAITING_DATA, PARTIAL, AVAILABLE or INSUFFICIENT.
  final String measurement;
  // NO_KNOWN_OVERLAP, KNOWN_OVERLAP, UNKNOWN_CONTEXT or USER_REPORTED_FACTORS.
  final String context;
  final DateTime windowEnd;
  final MealPoint? baseline;
  final List<MealMilestone> milestones;
  final MealSegment? full;
  final MealSegment? usable;
  final DateTime? nextIntakeAt;
  final String? nextIntakeKind;
  final bool priorIntake;
  final bool unknownTimeIntake;
  final bool userReportedNoAdditionalFood;
  final bool userReportedFactors;
  // NONE, VALID, INVALIDATED or NOT_FOUND.
  final String sourceEvidence;
  final int excludedSources;
  final List<MealInsulin> insulin;
  final List<MealPoint> curve;
  final MealQuestion? question;
}

class MealHourStats {
  const MealHourStats({
    required this.hour,
    required this.n,
    required this.noAdditionalFoodReported,
    this.meanMgDl,
    this.meanDeltaMgDl,
    required this.excluded,
  });

  static MealHourStats? fromJson(Object? json) {
    final map = asJsonMap(json);
    final hour = map['hour'];
    final n = map['n'];
    final noFood = map['noAdditionalFoodReported'];
    if (hour is! int || n is! int || noFood is! int) {
      return null;
    }
    var excluded = 0;
    asJsonMap(map['excluded']).forEach((_, value) {
      if (value is int) {
        excluded += value;
      }
    });
    return MealHourStats(
      hour: hour,
      n: n,
      noAdditionalFoodReported: noFood,
      meanMgDl: _double(map['meanMgDl']),
      meanDeltaMgDl: _double(map['meanDeltaMgDl']),
      excluded: excluded,
    );
  }

  final int hour;
  final int n;
  final int noAdditionalFoodReported;
  final double? meanMgDl;
  final double? meanDeltaMgDl;
  final int excluded;
}

class MealRecurrence {
  const MealRecurrence({
    required this.high,
    required this.status,
    required this.affected,
    required this.eligible,
    required this.noAdditionalFoodReported,
    required this.horizonHours,
    required this.notEligible,
  });

  static MealRecurrence? fromJson(Object? json) {
    final map = asJsonMap(json);
    final kind = map['kind'];
    final status = map['status'];
    final affected = map['affected'];
    final eligible = map['eligible'];
    final horizon = map['horizonHours'];
    if ((kind != 'HIGH' && kind != 'LOW') ||
        status is! String ||
        affected is! int ||
        eligible is! int ||
        horizon is! int) {
      return null;
    }
    var notEligible = 0;
    asJsonMap(map['notEligible']).forEach((_, value) {
      if (value is int) {
        notEligible += value;
      }
    });
    return MealRecurrence(
      high: kind == 'HIGH',
      status: status,
      affected: affected,
      eligible: eligible,
      noAdditionalFoodReported: map['noAdditionalFoodReported'] is int
          ? map['noAdditionalFoodReported'] as int
          : 0,
      horizonHours: horizon,
      notEligible: notEligible,
    );
  }

  final bool high;
  // RECURRING, NOT_RECURRING or INSUFFICIENT_EVIDENCE.
  final String status;
  // Numerator and denominator.
  final int affected;
  final int eligible;
  final int noAdditionalFoodReported;
  // Every eligible occasion was observed over this many hours.
  final int horizonHours;
  // Analysed occasions left out of the denominator (all reasons).
  final int notEligible;
}

class MealComparison {
  const MealComparison({
    required this.status,
    required this.similarCarbs,
    required this.groupSize,
    required this.analyzed,
    required this.hours,
    required this.recurrence,
    this.carbsFrom,
    this.carbsTo,
    this.historyFrom,
  });

  static MealComparison? fromJson(Map<String, dynamic> json) {
    final status = json['status'];
    final group = json['groupSize'];
    final analyzed = json['analyzed'];
    if (status is! String || group is! int || analyzed is! int) {
      return null;
    }
    return MealComparison(
      status: status,
      similarCarbs: json['carbGroup'] == 'SIMILAR_CARBS',
      carbsFrom: _double(json['carbsFrom']),
      carbsTo: _double(json['carbsTo']),
      historyFrom: instant(json['historyFrom']),
      groupSize: group,
      analyzed: analyzed,
      hours: List.unmodifiable(
        _list(
          json['hours'],
        ).map(MealHourStats.fromJson).whereType<MealHourStats>(),
      ),
      recurrence: List.unmodifiable(
        _list(
          json['recurrence'],
        ).map(MealRecurrence.fromJson).whereType<MealRecurrence>(),
      ),
    );
  }

  // COMPARED, INSUFFICIENT or REFERENCE_OUTSIDE_HORIZON (the occasion is older
  // than the comparison history: nothing is compared).
  final String status;
  final bool similarCarbs;
  final double? carbsFrom;
  final double? carbsTo;
  final DateTime? historyFrom;
  final int groupSize;
  final int analyzed;
  final List<MealHourStats> hours;
  final List<MealRecurrence> recurrence;

  bool get outsideHorizon => status == 'REFERENCE_OUTSIDE_HORIZON';
}

List<Object?> _list(Object? value) => value is List ? value : const [];

String? _string(Object? value) =>
    value is String && value.isNotEmpty ? value : null;

double? _double(Object? value) =>
    value is num && value.isFinite ? value.toDouble() : null;

DateTime? instant(Object? value) =>
    value is String ? DateTime.tryParse(value)?.toUtc() : null;
