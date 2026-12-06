// Register-level AS6221 temperature sensor driver.
#pragma once

#include <Arduino.h>
#include <Wire.h>

class As6221 {
 public:
  bool begin(TwoWire& wire, uint8_t address);   // probes the device (power-on default: 4 Hz continuous)
  bool present() const { return present_; }
  bool readCelsius(float& out);                 // false on bus error (marks sensor missing)

 private:
  bool readRegister(uint8_t reg, uint16_t& value);

  TwoWire* wire_ = nullptr;
  uint8_t  addr_ = 0x48;
  bool     present_ = false;
};
