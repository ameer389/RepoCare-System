#include "As6221.h"

namespace {
constexpr uint8_t REG_TVAL   = 0x00;       // 16-bit two's complement
constexpr uint8_t REG_CONFIG = 0x01;
constexpr float   LSB_C      = 0.0078125f; // 1/128 degC
}  // namespace

bool As6221::begin(TwoWire& wire, uint8_t address) {
  wire_ = &wire;
  addr_ = address;
  uint16_t cfg;
  present_ = readRegister(REG_CONFIG, cfg);
  return present_;
}

bool As6221::readCelsius(float& out) {
  uint16_t raw;
  if (!present_ || !readRegister(REG_TVAL, raw)) {
    present_ = false;
    return false;
  }
  out = static_cast<int16_t>(raw) * LSB_C;
  return true;
}

bool As6221::readRegister(uint8_t reg, uint16_t& value) {
  wire_->beginTransmission(addr_);
  wire_->write(reg);
  if (wire_->endTransmission(false) != 0) return false;
  if (wire_->requestFrom(addr_, static_cast<uint8_t>(2)) != 2) return false;
  const uint8_t msb = wire_->read();
  const uint8_t lsb = wire_->read();
  value = static_cast<uint16_t>((msb << 8) | lsb);
  return true;
}
