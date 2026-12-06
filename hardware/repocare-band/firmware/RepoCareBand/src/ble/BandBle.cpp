#include "BandBle.h"

#include <ArduinoBLE.h>
#include "../BandConfig.h"
#include "BandPacket.h"

namespace {
BLEService        gService(cfg::kServiceUuid);
BLECharacteristic gMeasurement(cfg::kMeasurementUuid, BLERead | BLENotify,
                               bandpacket::kMeasurementSize, true);
BLECharacteristic gDiagnostics(cfg::kDiagnosticsUuid, BLERead | BLENotify,
                               bandpacket::kDiagnosticsSize, true);
BLECharacteristic gIbis(cfg::kIbiUuid, BLERead | BLENotify, bandpacket::kIbiMaxSize, false);
// Added in V1 (battery + standby). Existing characteristics above are unchanged.
constexpr int kControlMaxSize = 8;
BLECharacteristic gControl(cfg::kControlUuid, BLEWrite | BLEWriteWithoutResponse, kControlMaxSize, false);
BLECharacteristic gStatus(cfg::kDeviceStatusUuid, BLERead | BLENotify,
                          bandpacket::kDeviceStatusSize, true);
BLEService        gBatteryService(cfg::kBatteryServiceUuid);
BLECharacteristic gBatteryLevel(cfg::kBatteryLevelUuid, BLERead | BLENotify, 1, true);

void setLed(bool connected) {
#ifdef LEDB
  digitalWrite(LEDB, connected ? LOW : HIGH);   // XIAO RGB LED is active-low
#endif
}
void onConnect(BLEDevice) { setLed(true); }
void onDisconnect(BLEDevice) {
  setLed(false);
  BLE.advertise();
}
}  // namespace

bool BandBle::begin() {
#ifdef LEDB
  pinMode(LEDB, OUTPUT);
  setLed(false);
#endif
  if (!BLE.begin()) return false;
  BLE.setLocalName(cfg::kDeviceName);
  BLE.setDeviceName(cfg::kDeviceName);
  BLE.setAdvertisedService(gService);
  gService.addCharacteristic(gMeasurement);
  gService.addCharacteristic(gDiagnostics);
  gService.addCharacteristic(gIbis);
  gService.addCharacteristic(gControl);
  gService.addCharacteristic(gStatus);
  BLE.addService(gService);
  gBatteryService.addCharacteristic(gBatteryLevel);
  BLE.addService(gBatteryService);

  // All-invalid until the first measurement.
  uint8_t m[bandpacket::kMeasurementSize], d[bandpacket::kDiagnosticsSize], i[bandpacket::kIbiMaxSize];
  bandpacket::encodeMeasurement(BandReadings{}, m);
  bandpacket::encodeDiagnostics(BandDiagnostics{}, d);
  const size_t iLen = bandpacket::encodeIbis(0, nullptr, 0, i);
  gMeasurement.writeValue(m, sizeof(m));
  gDiagnostics.writeValue(d, sizeof(d));
  gIbis.writeValue(i, iLen);
  uint8_t s[bandpacket::kDeviceStatusSize];
  bandpacket::encodeDeviceStatus(DeviceStatus{}, s);   // the app publishes the real status next
  gStatus.writeValue(s, sizeof(s));
  const uint8_t level = 0;
  gBatteryLevel.writeValue(&level, 1);

  BLE.setEventHandler(BLEConnected, onConnect);
  BLE.setEventHandler(BLEDisconnected, onDisconnect);
  ready_ = BLE.advertise() != 0;
  return ready_;
}

void BandBle::poll() {
  if (ready_) BLE.poll();
}

bool BandBle::connected() const { return ready_ && BLE.connected(); }

void BandBle::publish(const BandReadings& r, const BandDiagnostics& d) {
  if (!ready_) return;
  uint8_t m[bandpacket::kMeasurementSize], g[bandpacket::kDiagnosticsSize];
  bandpacket::encodeMeasurement(r, m);
  bandpacket::encodeDiagnostics(d, g);
  gMeasurement.writeValue(m, sizeof(m));   // notifies subscribers
  gDiagnostics.writeValue(g, sizeof(g));
}

void BandBle::publishIbis(const Ibi* ibis, uint8_t count) {
  if (!ready_ || count == 0) return;
  uint8_t buf[bandpacket::kIbiMaxSize];
  const size_t len = bandpacket::encodeIbis(ibiSeq_++, ibis, count, buf);
  gIbis.writeValue(buf, len);
}

void BandBle::publishStatus(const DeviceStatus& status) {
  if (!ready_) return;
  uint8_t s[bandpacket::kDeviceStatusSize];
  bandpacket::encodeDeviceStatus(status, s);
  gStatus.writeValue(s, sizeof(s));   // notifies subscribers
  // Standard Battery Level has no "unknown" value: only update it with real estimates.
  if (status.batteryAvailable && (!batteryLevelSet_ || status.batteryPct != batteryLevel_)) {
    batteryLevel_ = status.batteryPct > 100 ? 100 : status.batteryPct;
    batteryLevelSet_ = true;
    gBatteryLevel.writeValue(&batteryLevel_, 1);
  }
}

int BandBle::takeControlWrite(uint8_t* buf, int maxLen) {
  if (!ready_ || !gControl.written()) return -1;
  int len = gControl.valueLength();
  if (len > maxLen) len = maxLen;
  if (len < 0) len = 0;
  memcpy(buf, gControl.value(), len);
  return len;
}
