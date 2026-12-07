#include "Max30102.h"

namespace {
constexpr uint8_t REG_INT_STATUS1 = 0x00;
constexpr uint8_t REG_INT_ENABLE1 = 0x02;
constexpr uint8_t REG_INT_ENABLE2 = 0x03;
constexpr uint8_t REG_FIFO_WR_PTR = 0x04;
constexpr uint8_t REG_OVF_COUNTER = 0x05;
constexpr uint8_t REG_FIFO_RD_PTR = 0x06;
constexpr uint8_t REG_FIFO_DATA   = 0x07;
constexpr uint8_t REG_FIFO_CONFIG = 0x08;
constexpr uint8_t REG_MODE_CONFIG = 0x09;
constexpr uint8_t REG_SPO2_CONFIG = 0x0A;
constexpr uint8_t REG_LED1_PA     = 0x0C;   // red
constexpr uint8_t REG_LED2_PA     = 0x0D;   // IR
constexpr uint8_t REG_PART_ID     = 0xFF;
constexpr uint8_t MAX_PART_ID_VALUE         = 0x15;

constexpr uint8_t MAX_MODE_RESET      = 0x40;
constexpr uint8_t MAX_MODE_SPO2       = 0x03;   // red + IR
constexpr uint8_t MAX_MODE_SHDN       = 0x80;   // power-save shutdown
// SMP_AVE = 4 (0b010), FIFO rollover enabled, almost-full = 0
constexpr uint8_t MAX_FIFO_CFG        = (0b010 << 5) | (1 << 4);
// ADC range 4096 nA (0b01), 400 sps (0b011), 411 us / 18-bit (0b11)
constexpr uint8_t MAX_SPO2_CFG        = (0b01 << 5) | (0b011 << 2) | 0b11;

constexpr uint8_t BYTES_PER_SAMPLE = 6;
constexpr uint8_t SAMPLES_PER_READ = 5;     // 30-byte bursts fit any Wire buffer
}  // namespace

bool Max30102::begin(TwoWire& wire, uint8_t address, uint8_t redPa, uint8_t irPa) {
  wire_ = &wire;
  addr_ = address;
  present_ = false;

  uint8_t id = 0;
  if (!read(REG_PART_ID, &id, 1) || id != MAX_PART_ID_VALUE) return false;

  write(REG_MODE_CONFIG, MAX_MODE_RESET);
  for (uint8_t i = 0; i < 50; i++) {         // reset bit self-clears
    uint8_t mode = MAX_MODE_RESET;
    if (read(REG_MODE_CONFIG, &mode, 1) && !(mode & MAX_MODE_RESET)) break;
    delay(2);
  }
  uint8_t dummy;
  read(REG_INT_STATUS1, &dummy, 1);          // clear power-ready flag

  bool ok = write(REG_INT_ENABLE1, 0x00) && write(REG_INT_ENABLE2, 0x00) &&
            write(REG_FIFO_CONFIG, MAX_FIFO_CFG) && write(REG_SPO2_CONFIG, MAX_SPO2_CFG) &&
            write(REG_LED1_PA, redPa) && write(REG_LED2_PA, irPa) &&
            write(REG_FIFO_WR_PTR, 0) && write(REG_OVF_COUNTER, 0) &&
            write(REG_FIFO_RD_PTR, 0) && write(REG_MODE_CONFIG, MAX_MODE_SPO2);
  present_ = ok;
  return ok;
}

uint8_t Max30102::readSamples(PpgSample out[kFifoDepth], uint8_t& lost) {
  lost = 0;
  if (!present_) return 0;

  uint8_t ptr[3];   // WR_PTR, OVF_COUNTER, RD_PTR are consecutive registers
  if (!read(REG_FIFO_WR_PTR, ptr, 3)) {
    present_ = false;                        // bus error: sensor unplugged?
    return 0;
  }
  const uint8_t wr = ptr[0] & 0x1F, ovf = ptr[1] & 0x1F, rd = ptr[2] & 0x1F;
  uint8_t available = (wr - rd) & 0x1F;
  if (ovf) {
    lost = ovf;
    available = kFifoDepth;
  }

  uint8_t count = 0;
  while (count < available) {
    const uint8_t remaining = available - count;
    const uint8_t n = remaining < SAMPLES_PER_READ ? remaining : SAMPLES_PER_READ;
    uint8_t buf[SAMPLES_PER_READ * BYTES_PER_SAMPLE];
    if (!read(REG_FIFO_DATA, buf, n * BYTES_PER_SAMPLE)) {
      present_ = false;
      break;
    }
    for (uint8_t i = 0; i < n; i++) {
      const uint8_t* p = &buf[i * BYTES_PER_SAMPLE];
      out[count].red = ((uint32_t(p[0]) << 16) | (uint32_t(p[1]) << 8) | p[2]) & 0x3FFFF;
      out[count].ir  = ((uint32_t(p[3]) << 16) | (uint32_t(p[4]) << 8) | p[5]) & 0x3FFFF;
      count++;
    }
  }
  return count;
}

bool Max30102::write(uint8_t reg, uint8_t value) {
  wire_->beginTransmission(addr_);
  wire_->write(reg);
  wire_->write(value);
  return wire_->endTransmission() == 0;
}

bool Max30102::read(uint8_t reg, uint8_t* buf, uint8_t len) {
  wire_->beginTransmission(addr_);
  wire_->write(reg);
  if (wire_->endTransmission(false) != 0) return false;
  if (wire_->requestFrom(addr_, len) != len) return false;
  for (uint8_t i = 0; i < len; i++) buf[i] = wire_->read();
  return true;
}

bool Max30102::shutdown() {
  if (!present_) return false;
  const bool ok = write(REG_MODE_CONFIG, MAX_MODE_SHDN | MAX_MODE_SPO2);
  present_ = false;   // samples are not valid until begin() runs again
  return ok;
}
