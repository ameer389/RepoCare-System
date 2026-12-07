// Register-level MAX30102 driver (ProtoCentral Pulse 3+). No DSP here.
#pragma once

#include <Arduino.h>
#include <Wire.h>
#include "../BandTypes.h"

class Max30102 {
 public:
  static constexpr uint8_t kFifoDepth = 32;

  bool begin(TwoWire& wire, uint8_t address, uint8_t redPa, uint8_t irPa);
  bool present() const { return present_; }

  // Reads every sample waiting in the FIFO (up to 32). `lost` reports samples
  // the chip discarded because the FIFO overflowed since the previous read.
  uint8_t readSamples(PpgSample out[kFifoDepth], uint8_t& lost);

  // Standby: sets MODE_CONFIG.SHDN (LEDs off, ~0.7 uA; registers retained).
  // Wake with begin(), which resets and fully reconfigures the chip.
  bool shutdown();

 private:
  bool write(uint8_t reg, uint8_t value);
  bool read(uint8_t reg, uint8_t* buf, uint8_t len);

  TwoWire* wire_ = nullptr;
  uint8_t  addr_ = 0x57;
  bool     present_ = false;
};
