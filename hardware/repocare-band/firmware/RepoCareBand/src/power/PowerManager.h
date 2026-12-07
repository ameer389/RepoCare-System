// Software standby (Sleep / Wake) state machine. Pure logic, no hardware:
// BandApp performs the actual sensor/scheduler actions for each transition.
//
//   AWAKE --SLEEP--> SLEEPING --WAKE--> AWAKE
//   SLEEP while SLEEPING and WAKE while AWAKE are accepted no-ops (idempotent).
//
// This is NOT power-off: BLE stays up so the dashboard can send WAKE. A reset
// or power cycle always boots AWAKE.
#pragma once

#include <stddef.h>
#include <stdint.h>

#include "../BandTypes.h"

enum class PowerState : uint8_t {
  Awake    = 0,
  Sleeping = 1,
};

enum class PowerCommand : uint8_t {
  None  = 0,   // unknown / malformed
  Sleep = 1,
  Wake  = 2,
};

enum class PowerTransition : uint8_t {
  None,         // nothing to do (repeat command or unknown command)
  EnterSleep,   // stop sensors and processing
  ExitSleep,    // restore sensors, start a fresh session
};

class PowerManager {
 public:
  // Accepts the compact byte commands 0x01 (SLEEP) / 0x02 (WAKE), or the ASCII
  // words "SLEEP" / "WAKE" (case-insensitive, trailing CR/LF/space/NUL ignored)
  // for manual testing from a generic BLE app.
  static PowerCommand parse(const uint8_t* data, size_t len) {
    if (!data || len == 0) return PowerCommand::None;
    if (len == 1) {
      if (data[0] == static_cast<uint8_t>(PowerCommand::Sleep)) return PowerCommand::Sleep;
      if (data[0] == static_cast<uint8_t>(PowerCommand::Wake)) return PowerCommand::Wake;
      return PowerCommand::None;
    }
    while (len > 0 && (data[len - 1] == '\r' || data[len - 1] == '\n' ||
                       data[len - 1] == ' ' || data[len - 1] == 0)) {
      len--;
    }
    if (equalsIgnoreCase(data, len, "SLEEP")) return PowerCommand::Sleep;
    if (equalsIgnoreCase(data, len, "WAKE")) return PowerCommand::Wake;
    return PowerCommand::None;
  }

  PowerTransition apply(PowerCommand cmd) {
    commandCount_++;
    lastRejected_ = cmd == PowerCommand::None;
    if (cmd == PowerCommand::Sleep && state_ == PowerState::Awake) {
      state_ = PowerState::Sleeping;
      return PowerTransition::EnterSleep;
    }
    if (cmd == PowerCommand::Wake && state_ == PowerState::Sleeping) {
      state_ = PowerState::Awake;
      return PowerTransition::ExitSleep;
    }
    return PowerTransition::None;
  }

  PowerState state() const { return state_; }
  bool       sleeping() const { return state_ == PowerState::Sleeping; }
  uint8_t    commandCount() const { return commandCount_; }   // wraps; lets the app see each ack
  bool       lastRejected() const { return lastRejected_; }   // last write was not a known command

 private:
  static bool equalsIgnoreCase(const uint8_t* data, size_t len, const char* word) {
    size_t i = 0;
    for (; word[i]; i++) {
      if (i >= len) return false;
      uint8_t c = data[i];
      if (c >= 'a' && c <= 'z') c = static_cast<uint8_t>(c - 'a' + 'A');
      if (c != static_cast<uint8_t>(word[i])) return false;
    }
    return i == len;
  }

  PowerState state_ = PowerState::Awake;
  uint8_t    commandCount_ = 0;
  bool       lastRejected_ = false;
};


// The single measurement snapshot published when entering standby: every value
// invalid (encoded as 0 with its flag cleared), presence flags kept, no session.
// It replaces the last live packet so a read after a page reload cannot show
// pre-sleep values as current.
inline BandReadings standbyReadings(bool ppgPresent, bool tempPresent, bool imuPresent,
                                    uint16_t sequence) {
  BandReadings r;   // defaults: all values invalid
  r.ppgPresent  = ppgPresent;
  r.ppgState    = ppgPresent ? PpgState::NoContact : PpgState::SensorMissing;
  r.ppgReason   = ppgPresent ? PpgReason::NoContact : PpgReason::SensorMissing;
  r.tempPresent = tempPresent;
  r.imuPresent  = imuPresent;
  r.sequence    = sequence;
  return r;
}
