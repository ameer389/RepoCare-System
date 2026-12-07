// Test-only fakes: a minimal DOM and a Web Bluetooth "RepoCare Band" that behaves like
// the firmware (control writes -> state change -> device-status notification).
import { encodePacket, encodeDiagnostics, encodeDeviceStatus, MemoryStorage } from './helpers.mjs';
import { BAND, POWER_COMMAND } from '../js/packet.js';

export function installFakeDom() {
  const els = new Map();
  const makeClassList = () => {
    const set = new Set();
    return {
      add: (c) => set.add(c),
      remove: (c) => set.delete(c),
      toggle: (c, on) => ((on ?? !set.has(c)) ? set.add(c) : set.delete(c)),
      contains: (c) => set.has(c),
    };
  };
  const el = (id) => {
    if (!els.has(id)) {
      const listeners = {};
      els.set(id, {
        id, textContent: '', hidden: false, disabled: false, title: '', dataset: {}, style: {},
        classList: makeClassList(),
        addEventListener(t, f) { listeners[t] = f; },
        fire(t) { return listeners[t]?.(); },
      });
    }
    return els.get(id);
  };
  const body = { classList: makeClassList() };
  globalThis.document = { getElementById: el, querySelectorAll: () => [], body };
  globalThis.localStorage = new MemoryStorage();
  globalThis.confirm = () => true;
  globalThis.setInterval = () => 0;
  return { el, body };
}

const notFound = () => Object.assign(new Error('No Characteristics matching UUID found'), { name: 'NotFoundError' });

export class FakeBand {
  constructor(opts = {}) {
    this.hasPower = opts.hasPower ?? true;          // c005 + c006 (new firmware)
    this.hasBatteryService = opts.hasBatteryService ?? this.hasPower;
    this.sleeping = opts.sleeping ?? false;
    this.battery = { available: true, percent: 84, mv: 4040, charging: false, ...opts.battery };
    this.measurementValue = opts.measurementValue ?? encodePacket({ ppgState: 'NO_CONTACT', ppgReason: 'NO_CONTACT', seq: 0 });
    this.failWrites = false;
    this.ackWrites = true;
    this.writes = [];
    this.commandCount = 0;
    this.seq = 1;
    this.notify = {};
    this.disconnectListeners = [];
    const band = this;
    this.device = {
      name: BAND.name,
      addEventListener(t, f) { if (t === 'gattserverdisconnected') band.disconnectListeners.push(f); },
      gatt: {
        connected: false,
        disconnect() { band.dropLink(); },
        async connect() {
          this.connected = true;
          band.notify = {};
          return {
            async getPrimaryService(uuid) {
              if (uuid === BAND.serviceUuid) return { getCharacteristic: async (u) => band.characteristic(u) };
              if (uuid === BAND.batteryServiceUuid && band.hasBatteryService) {
                return { getCharacteristic: async (u) => band.characteristic(u) };
              }
              throw notFound();
            },
          };
        },
      },
    };
    Object.defineProperty(globalThis, 'navigator', {
      value: { bluetooth: { requestDevice: async () => this.device } }, configurable: true,
    });
  }

  statusValue() {
    return encodeDeviceStatus({
      sleeping: this.sleeping, batteryAvailable: this.battery.available, percent: this.battery.percent,
      mv: this.battery.mv, charging: this.battery.charging, commandCount: this.commandCount,
    });
  }

  characteristic(uuid) {
    const band = this;
    const known = [BAND.measurementUuid, BAND.diagnosticsUuid, BAND.ibiUuid];
    if (this.hasPower) known.push(BAND.controlUuid, BAND.statusUuid);
    if (this.hasBatteryService) known.push(BAND.batteryLevelUuid);
    if (!known.includes(uuid)) throw notFound();
    return {
      addEventListener(_t, f) { band.notify[uuid] = f; },
      async startNotifications() {},
      async readValue() {
        if (uuid === BAND.diagnosticsUuid) return encodeDiagnostics({ tempState: 'STABILIZING' });
        if (uuid === BAND.statusUuid) return band.statusValue();
        if (uuid === BAND.batteryLevelUuid) return new DataView(Uint8Array.of(band.battery.percent).buffer);
        return band.measurementValue;
      },
      async writeValueWithResponse(data) {
        if (uuid !== BAND.controlUuid) throw new Error('not writable');
        if (band.failWrites || !band.device.gatt.connected) throw new Error('GATT operation failed');
        band.writes.push(Array.from(data));
        if (band.ackWrites) setTimeout(() => band.handleControl(data[0]), 0);
      },
    };
  }

  // Firmware behaviour (PowerManager + BandApp::serviceControl).
  handleControl(cmd) {
    this.commandCount++;
    if (cmd === POWER_COMMAND.SLEEP && !this.sleeping) {
      this.sleeping = true;
      // standby packet: all values invalid
      this.measurementValue = encodePacket({ ppgState: 'NO_CONTACT', ppgReason: 'NO_CONTACT', seq: this.seq++ });
      this.emit(BAND.measurementUuid, this.measurementValue);
    } else if (cmd === POWER_COMMAND.WAKE && this.sleeping) {
      this.sleeping = false;
    }
    this.emit(BAND.statusUuid, this.statusValue());
  }

  emit(uuid, value) {
    this.notify[uuid]?.({ target: { value } });
  }

  sendMeasurement(r) {
    this.measurementValue = encodePacket({ seq: this.seq++, ...r });
    this.emit(BAND.measurementUuid, this.measurementValue);
  }

  sendBattery(b) {
    Object.assign(this.battery, b);
    this.emit(BAND.statusUuid, this.statusValue());
  }

  dropLink() {
    if (!this.device.gatt.connected) return;
    this.device.gatt.connected = false;
    this.disconnectListeners.forEach((f) => f());
  }
}

export const flush = (ms = 10) => new Promise((r) => setTimeout(r, ms));
