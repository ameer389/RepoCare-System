#include "Lsm6ds3trc.h"

namespace {
constexpr uint8_t REG_WHO_AM_I    = 0x0F;
constexpr uint8_t REG_CTRL1_XL    = 0x10;
constexpr uint8_t REG_CTRL2_G     = 0x11;
constexpr uint8_t REG_CTRL10_C    = 0x19;
constexpr uint8_t REG_OUTX_L_XL   = 0x28;
constexpr uint8_t REG_STEP_CNT_L  = 0x4B;
constexpr uint8_t REG_TAP_CFG     = 0x58;

constexpr uint8_t WHO_LSM6DS3     = 0x69;
constexpr uint8_t WHO_LSM6DS3TR_C = 0x6A;

constexpr uint8_t XL_26HZ_2G      = 0x20;   // ODR 26 Hz (pedometer rate), FS +-2 g
constexpr float   G_PER_LSB_2G    = 0.000061f;

// LSM6DS3TR-C CTRL10_C: PEDO_EN (bit4) | FUNC_EN (bit2); PEDO_RST_STEP = bit1
constexpr uint8_t TRC_PEDO_ON     = 0x14;
constexpr uint8_t TRC_PEDO_RESET  = 0x16;
// Original LSM6DS3: FUNC_EN + reset in CTRL10_C, PEDO_EN in TAP_CFG bit6
constexpr uint8_t DS3_CTRL10      = 0x04;
constexpr uint8_t DS3_CTRL10_RST  = 0x06;
constexpr uint8_t DS3_TAP_PEDO_EN = 0x40;
}  // namespace

bool Lsm6ds3trc::begin() {
#ifdef PIN_LSM6DS3TR_C_POWER
  pinMode(PIN_LSM6DS3TR_C_POWER, OUTPUT);
  digitalWrite(PIN_LSM6DS3TR_C_POWER, HIGH);
  delay(10);
#endif
  imu_.settings.gyroEnabled     = 0;
  imu_.settings.accelEnabled    = 1;
  imu_.settings.accelRange      = 2;
  imu_.settings.accelSampleRate = 26;
  present_ = false;
  if (imu_.begin() != 0) return false;

  uint8_t who = 0;
  if (imu_.readRegister(&who, REG_WHO_AM_I) != 0) return false;

  isTrc_ = who == WHO_LSM6DS3TR_C;
  bool ok = imu_.writeRegister(REG_CTRL2_G, 0x00) == 0 &&      // gyro power-down
            imu_.writeRegister(REG_CTRL1_XL, XL_26HZ_2G) == 0;
  if (who == WHO_LSM6DS3TR_C) {
    ok = ok && imu_.writeRegister(REG_CTRL10_C, TRC_PEDO_RESET) == 0 &&
         imu_.writeRegister(REG_CTRL10_C, TRC_PEDO_ON) == 0;
  } else if (who == WHO_LSM6DS3) {
    ok = ok && imu_.writeRegister(REG_CTRL10_C, DS3_CTRL10_RST) == 0 &&
         imu_.writeRegister(REG_CTRL10_C, DS3_CTRL10) == 0 &&
         imu_.writeRegister(REG_TAP_CFG, DS3_TAP_PEDO_EN) == 0;
  } else {
    ok = false;
  }
  present_ = ok;
  return ok;
}

bool Lsm6ds3trc::readAccelG(float& x, float& y, float& z) {
  if (!present_) return false;
  uint8_t b[6];
  if (imu_.readRegisterRegion(b, REG_OUTX_L_XL, 6) != 0) return false;
  x = static_cast<int16_t>(b[0] | (b[1] << 8)) * G_PER_LSB_2G;
  y = static_cast<int16_t>(b[2] | (b[3] << 8)) * G_PER_LSB_2G;
  z = static_cast<int16_t>(b[4] | (b[5] << 8)) * G_PER_LSB_2G;
  return true;
}

bool Lsm6ds3trc::pedometerConfigured() {
  if (!present_) return false;
  uint8_t ctrl10 = 0, xl = 0;
  if (imu_.readRegister(&ctrl10, REG_CTRL10_C) != 0 || imu_.readRegister(&xl, REG_CTRL1_XL) != 0) {
    return true;   // bus error: don't trigger a re-init storm; reads will fail visibly
  }
  if (xl != XL_26HZ_2G) return false;
  if (isTrc_) return (ctrl10 & TRC_PEDO_ON) == TRC_PEDO_ON;
  uint8_t tap = 0;
  if (imu_.readRegister(&tap, REG_TAP_CFG) != 0) return true;
  return (ctrl10 & DS3_CTRL10) && (tap & DS3_TAP_PEDO_EN);
}

bool Lsm6ds3trc::readStepCounter(uint16_t& steps) {
  if (!present_) return false;
  uint8_t b[2];
  if (imu_.readRegisterRegion(b, REG_STEP_CNT_L, 2) != 0) return false;
  steps = static_cast<uint16_t>(b[0] | (b[1] << 8));
  return true;
}

void Lsm6ds3trc::powerDown() {
  if (!present_) return;
  imu_.writeRegister(REG_CTRL2_G, 0x00);    // gyro power-down (already off)
  imu_.writeRegister(REG_CTRL1_XL, 0x00);   // accel ODR = power-down (pedometer stops too)
  present_ = false;                         // no samples until begin() re-initialises it
}
