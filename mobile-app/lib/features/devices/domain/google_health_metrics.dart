// Google Health metrics shown in the app, in display order. Keys match the
// backend status `metrics[].metric` values (shared/api-contracts/google-health.md).

enum GoogleHealthMetricKind {
  // Latest value from GET /sensor-readings/daily?metric={key}.
  daily,
  // Latest hourly summary from GET /sensor-readings/samples (heart rate).
  hourlySamples,
  sleepSession,
  exerciseSession,
  // Raw samples with no daily summary: availability only.
  availabilityOnly,
}

enum GoogleHealthMetricGroup { activity, heart, sleep, body }

class GoogleHealthMetricDefinition {
  const GoogleHealthMetricDefinition(this.key, this.kind, this.group);

  final String key;
  final GoogleHealthMetricKind kind;
  final GoogleHealthMetricGroup group;
}

const googleHealthDisplayedMetrics = <GoogleHealthMetricDefinition>[
  GoogleHealthMetricDefinition(
    'steps',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.activity,
  ),
  GoogleHealthMetricDefinition(
    'distance',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.activity,
  ),
  GoogleHealthMetricDefinition(
    'active_zone_minutes',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.activity,
  ),
  GoogleHealthMetricDefinition(
    'active_minutes',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.activity,
  ),
  GoogleHealthMetricDefinition(
    'total_calories',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.activity,
  ),
  GoogleHealthMetricDefinition(
    'active_calories',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.activity,
  ),
  GoogleHealthMetricDefinition(
    'floors',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.activity,
  ),
  GoogleHealthMetricDefinition(
    'elevation_gain',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.activity,
  ),
  GoogleHealthMetricDefinition(
    'exercise_sessions',
    GoogleHealthMetricKind.exerciseSession,
    GoogleHealthMetricGroup.activity,
  ),
  GoogleHealthMetricDefinition(
    'heart_rate_samples',
    GoogleHealthMetricKind.hourlySamples,
    GoogleHealthMetricGroup.heart,
  ),
  GoogleHealthMetricDefinition(
    'resting_heart_rate',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.heart,
  ),
  GoogleHealthMetricDefinition(
    'hrv',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.heart,
  ),
  GoogleHealthMetricDefinition(
    'spo2',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.heart,
  ),
  GoogleHealthMetricDefinition(
    'respiratory_rate',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.heart,
  ),
  GoogleHealthMetricDefinition(
    'vo2_max',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.heart,
  ),
  GoogleHealthMetricDefinition(
    'sleep_sessions',
    GoogleHealthMetricKind.sleepSession,
    GoogleHealthMetricGroup.sleep,
  ),
  GoogleHealthMetricDefinition(
    'sleep_temperature',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.sleep,
  ),
  GoogleHealthMetricDefinition(
    'weight',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.body,
  ),
  GoogleHealthMetricDefinition(
    'body_fat',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.body,
  ),
  GoogleHealthMetricDefinition(
    'height',
    GoogleHealthMetricKind.daily,
    GoogleHealthMetricGroup.body,
  ),
  GoogleHealthMetricDefinition(
    'core_temperature_samples',
    GoogleHealthMetricKind.availabilityOnly,
    GoogleHealthMetricGroup.body,
  ),
  GoogleHealthMetricDefinition(
    'glucose_samples',
    GoogleHealthMetricKind.availabilityOnly,
    GoogleHealthMetricGroup.body,
  ),
];
