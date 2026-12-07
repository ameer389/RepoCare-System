# RepoCare Band V1 – prototype

This folder is the RepoCare Band firmware inside RepoCare-System (`hardware/repocare-band/`). Every path and command
below is relative to this folder. The Flutter app's BLE integration contract is
[../protocols/REPOCARE_BAND_BLE_PROTOCOL.md](../protocols/REPOCARE_BAND_BLE_PROTOCOL.md).

A **non-medical** wellness prototype. It shows four things:

| Metric | Sensor | Mode |
|---|---|---|
| Heart Rate (BPM) | MAX30102 / Pulse 3+ on the **fingertip** | Fingertip session |
| SpO2 Estimate (%) | MAX30102 / Pulse 3+ | Fingertip session (uncalibrated) |
| Wrist Skin Temperature (°C) | AS6221 on the **wrist** | Continuous (skin surface, not core temperature) |
| Stress Estimate | PRV (RMSSD) + HR from the band, scored by the app against your own calibration | Fingertip session, still (experimental) |

The onboard LSM6DS3TR-C IMU is used **only** to detect motion. Movement gates the PPG quality, PRV and stress;
steps are not a V1 metric.

If the signal fails a quality check, the band sends no value and gives a reason code instead.
It never sends made-up numbers. The BLE format is in [PROTOCOL.md](PROTOCOL.md).

```
firmware/RepoCareBand/
  RepoCareBand.ino          entry point (setup/loop -> BandApp)
  src/BandConfig.h          all tunable constants (rates, filters, gates, UUIDs)
  src/BandTypes.h           shared types: readings, PpgState, reason codes, HR confidence
  src/drivers/              MAX30102, AS6221, LSM6DS3TR-C (register level)
  src/dsp/                  0.5-5 Hz band-pass, sample ring, Elgendi beat detector,
                            autocorrelation rhythm estimator, stats
  src/metrics/              PPG (HR/SpO2/quality), PRV session, skin temp, motion gate
  src/ble/                  payload encoders + BLE transport (measurement, diagnostics, IBIs,
                            control, device status + standard Battery Service)
  src/power/                battery voltage estimate (BatteryMonitor) + Sleep / Wake state (PowerManager)
  src/app/BandApp.*         scheduler that connects the modules
firmware/test/              host unit test for the PRV windows (any desktop g++)
dashboard/                  Web Bluetooth dashboard (no build step, no dependencies)
```

## Wiring

| Board | XIAO pin |
|---|---|
| Pulse 3+ and AS6221 SDA | D4 |
| Pulse 3+ and AS6221 SCL | D5 |
| VIN / VCC | 3V3 |
| GND | GND |

The two sensors share the external I2C bus (MAX30102 at `0x57`, AS6221 at `0x48`).
The IMU is on the board itself.

## Flash the firmware

1. Install the **Arduino IDE 2**.
2. **File → Preferences → Additional boards manager URLs**, add
   `https://files.seeedstudio.com/arduino/package_seeeduino_boards_index.json`
3. **Boards Manager**: install **Seeed nRF52 mbed-enabled Boards** (tested with 2.9.3).
4. **Library Manager**: install **ArduinoBLE** (tested with 2.1.1) and **Seeed Arduino LSM6DS3** (tested with 2.0.7).
5. Open `firmware/RepoCareBand/RepoCareBand.ino` and select the board
   **XIAO nRF52840 Sense** (`Seeeduino:mbed:xiaonRF52840Sense`) and its COM port.
6. Click **Upload**. If the port disappears, double-tap the reset button to enter the bootloader and upload again.
7. Open the Serial Monitor at 115200 baud. You should see a sensor check, then one log line per second:
   ```
   #12 ppg=VALID/OK irDC=118342 PI=0.84 q=96 HR=64.2(high) acf=64.0 SpO2=99.8 R=0.452 corr=0.94 RMSSD=41.3[60s] cov=99% rej=0% sess=75s T=33.12(stabilizing) mRMS=0.012 still ble=connected
   ```
   For contact-threshold tuning, note `irDC` with no finger and with a finger on the sensor, then set
   `kContactIrEnter` / `kContactIrExit` in `BandConfig.h`.

Using arduino-cli instead. The sketch's [`sketch.yaml`](firmware/RepoCareBand/sketch.yaml) pins the tested core and
library versions; its profile installs them on first use:
```
arduino-cli compile --profile repocare_band firmware/RepoCareBand
arduino-cli upload  --profile repocare_band -p COMx firmware/RepoCareBand
```
Or with globally installed core and libraries:
```
arduino-cli core install Seeeduino:mbed --additional-urls https://files.seeedstudio.com/arduino/package_seeeduino_boards_index.json
arduino-cli lib install ArduinoBLE "Seeed Arduino LSM6DS3"
arduino-cli compile --fqbn Seeeduino:mbed:xiaonRF52840Sense firmware/RepoCareBand
arduino-cli upload  --fqbn Seeeduino:mbed:xiaonRF52840Sense -p COMx firmware/RepoCareBand
```

Host unit tests (need any desktop C++ compiler): PRV windows, and battery estimate + Sleep / Wake logic:
```
g++ -std=c++17 -Wall -I firmware/test/stub -I firmware/RepoCareBand/src firmware/test/prv_session_test.cpp firmware/RepoCareBand/src/metrics/PrvSession.cpp -o prv_test
./prv_test
g++ -std=c++17 -Wall -I firmware/test/stub -I firmware/RepoCareBand/src firmware/test/power_battery_test.cpp firmware/RepoCareBand/src/metrics/PrvSession.cpp -o power_test
./power_test
```

## Run the dashboard

You need Chrome or Edge (Web Bluetooth) and Node 18 or newer.

```
cd dashboard
npm start          # serves http://localhost:8080
npm test           # unit tests: packet decoder, stress calibration and classification
```

Open http://localhost:8080, click **Connect** and pick **RepoCare Band**.
Web Bluetooth only works on `localhost` or HTTPS, not on `file://`.

## Battery and Sleep / Wake

- **Battery** appears next to the connection status, for example `Battery 84% · 4.04V`.
  - It is an estimate from the LiPo voltage, not a fuel gauge. It is smoothed and updates about every 20 s.
  - While USB is charging, the voltage and the estimate read high, and the pill shows `charging`.
- **Sleep Band** puts the band into software standby. This is not power-off.
  - The sensors are switched off and nothing is measured. The dashboard shows *Sleeping* and blanks the values.
  - Bluetooth stays connected so you can press **Wake Band**.
  - After waking, a fresh session starts: fingertip settling again, PRV and stress timing from 0, and skin
    temperature *Stabilizing* again.
  - Reloading the page reads the real state from the band. Pressing reset or power-cycling the band always wakes it.
- Older firmware without these features still works; the dashboard simply hides the controls.

## Taking a measurement

- **Wrist Skin Temperature** runs all the time.
  - It shows *Stabilizing* for at least 3 minutes after the band is put on.
  - The displayed value refreshes every 30 s.
- **Heart Rate / SpO2 Estimate** run only during a fingertip session.
  - Rest your fingertip on the Pulse 3+ with light, steady pressure and keep your hand still.
  - The state goes NO_CONTACT → SETTLING (~4 s) → MEASURING → VALID.
  - HR is the median of the beat intervals accepted in the last 10 s.
  - An independent autocorrelation rhythm estimate grades HR confidence as high, medium or low.
  - SpO2 needs at least 5 clean, well-correlated beats in an 8 s window.
- **Stress Estimate** (experimental):
  - *Calibrating*:
    - The first time, sit still with the fingertip on the sensor for about **2 minutes**.
    - At the first valid 120 s window (with valid HR samples), your resting PRV (RMSSD) and mean HR are stored
      as the baseline in the browser's `localStorage` (key `repocare.band.v1.stressBaseline.v3`).
    - The same session then continues as a stress check. Keep still 60 s more for a first result, or remove your
      finger and measure later.
  - *Measuring*: later checks need about **60 s** of clean, still signal.
  - *Available*:
    - Shows Low / Moderate / High compared with your baseline.
    - Values are preliminary on the 60 s window, which updates every 30 s, and stable from 120 s.
  - *Unavailable*: no finger, no sensor, or movement.
  - **Recalibrate** clears the baseline.
  - The thresholds (S < 0.5 Low, < 1.5 Moderate, else High) are heuristic and not validated.

## Status of the algorithms

- The algorithms follow the approved RepoCare V1 technical review:
  - Elgendi two-moving-average beat detection.
  - IBIs timed at the maximum upstroke slope.
  - Autocorrelation rhythm confirmation of HR.
  - Per-beat ratio-of-ratios SpO2.
  - PRV (RMSSD) from consecutive accepted beats only.
  - The IMU is used as a motion gate only.
- All tunable values are in [`src/BandConfig.h`](firmware/RepoCareBand/src/BandConfig.h).
  Items marked `[REVIEW]` are starting values that still have to be tuned from real hardware measurements.
- The SpO2 curve is provisional, versioned and **not calibrated**. The raw R ratio is published so it can be
  calibrated later against a reference fingertip pulse oximeter.
- The stress equation and its normalisation scales are provisional heuristics. None of these algorithms are
  medically validated.
