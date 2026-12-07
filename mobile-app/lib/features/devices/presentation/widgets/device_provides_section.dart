import 'package:flutter/material.dart';

import '../../../../core/theme/app_colors.dart';
import '../../../../core/theme/app_spacing.dart';
import '../../../../core/theme/app_text_styles.dart';
import '../../../../core/widgets/app_card.dart';
import '../../../../core/widgets/app_choice_chip.dart';
import '../../../../l10n/app_localizations.dart';
import '../../domain/device_source.dart';

/// The data types a source provides, as read-only pills with their vital
/// icon and colour (keys `device-data-<type>`), and an optional note.
class DeviceDataPills extends StatelessWidget {
  const DeviceDataPills({required this.source, this.note, super.key});

  final DeviceSource source;
  final String? note;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Wrap(
          spacing: AppSpacing.sm,
          runSpacing: AppSpacing.sm,
          children: [
            for (final type in source.dataTypes)
              AppChoiceChip.readOnly(
                key: ValueKey('device-data-${type.name}'),
                label: deviceDataTypeLabel(type, l10n),
                leading: Icon(
                  deviceDataTypeIcon(type),
                  size: 18,
                  color: deviceDataTypeColor(type),
                ),
              ),
          ],
        ),
        if (note != null) ...[
          const SizedBox(height: 10),
          Text(note!, style: AppTextStyles.caption),
        ],
      ],
    );
  }
}

/// How connecting works: numbered brand circles joined by a thin line, one
/// step per row (keys `device-step-<index>`).
class DeviceStepsTimeline extends StatelessWidget {
  const DeviceStepsTimeline({required this.steps, super.key});

  final List<String> steps;

  static const double _circle = 28;

  @override
  Widget build(BuildContext context) {
    return AppCard(
      key: const ValueKey('device-steps'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          for (var i = 0; i < steps.length; i++)
            IntrinsicHeight(
              key: ValueKey('device-step-$i'),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  SizedBox(
                    width: _circle,
                    child: Column(
                      children: [
                        Container(
                          width: _circle,
                          height: _circle,
                          alignment: Alignment.center,
                          decoration: const BoxDecoration(
                            color: AppColors.brand,
                            shape: BoxShape.circle,
                          ),
                          child: Text(
                            '${i + 1}',
                            style: AppTextStyles.label.copyWith(
                              color: AppColors.onDark,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ),
                        if (i < steps.length - 1)
                          const Expanded(
                            child: Padding(
                              padding: EdgeInsets.symmetric(vertical: 4),
                              child: VerticalDivider(
                                width: 2,
                                thickness: 2,
                                color: AppColors.brandOutline,
                              ),
                            ),
                          ),
                      ],
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Padding(
                      padding: EdgeInsets.only(
                        top: 3,
                        bottom: i < steps.length - 1 ? 18 : 0,
                      ),
                      child: Text(steps[i], style: AppTextStyles.body),
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

String deviceDataTypeLabel(DeviceDataType type, AppLocalizations l10n) {
  return switch (type) {
    DeviceDataType.steps => l10n.deviceDataSteps,
    DeviceDataType.sleep => l10n.deviceDataSleep,
    DeviceDataType.heartRate => l10n.heartRateDashboard,
    DeviceDataType.heartRateVariability => l10n.deviceDataHeartRateVariability,
    DeviceDataType.spo2 => l10n.spo2,
    DeviceDataType.wristTemperature => l10n.deviceDataWristTemperature,
    DeviceDataType.stress => l10n.deviceDataStress,
    DeviceDataType.glucose => l10n.glucose,
  };
}

IconData deviceDataTypeIcon(DeviceDataType type) {
  return switch (type) {
    DeviceDataType.steps => Icons.directions_walk_rounded,
    DeviceDataType.sleep => Icons.bedtime_outlined,
    DeviceDataType.heartRate => Icons.favorite_border_rounded,
    DeviceDataType.heartRateVariability => Icons.monitor_heart_outlined,
    DeviceDataType.spo2 => Icons.air_rounded,
    DeviceDataType.wristTemperature => Icons.thermostat_rounded,
    DeviceDataType.stress => Icons.self_improvement_rounded,
    DeviceDataType.glucose => Icons.water_drop_outlined,
  };
}

/// Vital colours: heart in red, oxygen in violet, temperature in amber,
/// activity and stress in green, sleep in brand blue, glucose in the
/// Glucose Insights violet.
Color deviceDataTypeColor(DeviceDataType type) {
  return switch (type) {
    DeviceDataType.heartRate ||
    DeviceDataType.heartRateVariability => AppColors.heartRate,
    DeviceDataType.spo2 => AppColors.spo2,
    DeviceDataType.wristTemperature => AppColors.temperature,
    DeviceDataType.steps || DeviceDataType.stress => AppColors.normal,
    DeviceDataType.sleep => AppColors.brand,
    DeviceDataType.glucose => AppColors.fluctuating,
  };
}
