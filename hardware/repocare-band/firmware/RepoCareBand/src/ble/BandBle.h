// BLE transport: advertises the RepoCare Band service and notifies payloads.
// Knows nothing about sensors - it only receives readings structs.
#pragma once

#include <Arduino.h>
#include "../BandTypes.h"

class BandBle {
 public:
  bool begin();
  void poll();
  bool connected() const;
  void publish(const BandReadings& readings, const BandDiagnostics& diagnostics);
  void publishIbis(const Ibi* ibis, uint8_t count);   // accepted, clean IBIs only

  // Power + battery (c006 and the standard Battery Level 0x2A19).
  void publishStatus(const DeviceStatus& status);
  // Raw bytes of the latest write to the control characteristic (c005), once.
  // Returns the length, or -1 when nothing new was written.
  int  takeControlWrite(uint8_t* buf, int maxLen);

 private:
  bool    ready_ = false;
  uint8_t ibiSeq_ = 0;
  bool    batteryLevelSet_ = false;
  uint8_t batteryLevel_ = 0;
};
