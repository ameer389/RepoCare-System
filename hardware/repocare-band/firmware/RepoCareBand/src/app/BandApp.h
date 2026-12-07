// Wires drivers -> metrics -> BLE and runs the cooperative scheduler.
#pragma once

#include <Arduino.h>
#include "../BandTypes.h"
#include "../drivers/Max30102.h"
#include "../drivers/Lsm6ds3trc.h"
#include "../metrics/PpgProcessor.h"
#include "../metrics/PrvSession.h"
#include "../metrics/SkinTemperature.h"
#include "../metrics/ActivityMonitor.h"
#include "../ble/BandBle.h"
#include "../ble/BandPacket.h"
#include "../power/BatteryMonitor.h"
#include "../power/PowerManager.h"

class BandApp {
 public:
  BandApp();
  void begin();
  void loop();

 private:
  void servicePpg(uint32_t now);
  void collectIbis();
  BandReadings snapshot(uint32_t now);
  BandDiagnostics diagnostics(uint32_t now) const;
  void log(const BandReadings& r, const BandDiagnostics& d) const;

  // Battery + standby (Sleep / Wake)
  void serviceControl(uint32_t now);
  void enterSleep(uint32_t now);
  void exitSleep(uint32_t now);
  void sleepTick(uint32_t now);
  DeviceStatus deviceStatus() const;

  Max30102        max_;
  Lsm6ds3trc      imu_;
  PpgProcessor    ppg_;
  PrvSession      prv_;
  SkinTemperature temp_;
  ActivityMonitor activity_;
  BandBle         ble_;
  BatteryMonitor  battery_;
  PowerManager    power_;

  uint16_t bootId_ = 0;
  uint16_t sequence_ = 0;
  Ibi      ibiOut_[bandpacket::kMaxIbisPerPacket];
  uint8_t  ibiOutCount_ = 0;
  uint32_t lastImuMs_ = 0, lastImuCheckMs_ = 0, lastTempMs_ = 0,
           lastNotifyMs_ = 0, lastPpgProbeMs_ = 0, lastSleepLogMs_ = 0;
};
