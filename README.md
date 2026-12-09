# OBD Dash for Android

The CAR-OBD-Dashboard-AI dashboard (github.com/navyansh1/CAR-OBD-Dashboard-AI, MIT) running entirely
on an Android phone, set up for a 2021 Hyundai i20 1.2 petrol and an ELM327 mini Bluetooth adapter.

## How it works
- `BtBridge.java` connects to the adapter over Bluetooth Classic (SPP) and serves it on
  `127.0.0.1:35000`, the same job `bt_bridge.py` / OBD Bridge.app does on a Mac.
- Chaquopy runs the original Python (`app/src/main/assets/obd/obd_dashboard.py` and friends)
  inside the app, unchanged apart from the small patches listed below.
- A WebView shows the original `dashboard.html` from `http://127.0.0.1:8327`.
- A foreground service keeps reading with the screen off. Stop it from the notification.
- Trips, logs and decoded data are kept in the app's private storage between runs.

## Build (Windows, Android Studio)
1. Install **Python 3.12** from python.org (Chaquopy needs it at build time to download
   numpy and python-OBD for Android). Check with `py -3.12 --version`.
2. Android Studio > Open > this folder. Let Gradle sync (it downloads the Android SDK 36,
   the Chaquopy plugin and the Python packages; first sync takes a few minutes).
3. Phone: Settings > About phone > tap Build number 7 times, then Developer options > USB debugging on.
   Plug it in and press Run. Or Build > Build APK(s) and copy `app/build/outputs/apk/debug/app-debug.apk`
   to the phone.
4. If the build says it can't find Python 3.12, set `buildPython(...)` in `app/build.gradle.kts`.

## Use
1. Phone Bluetooth settings: pair **OBDII** (PIN 1234 or 0000). Not OBDBLE.
2. Open OBD Dash, allow Nearby devices, pick OBDII, tap **Connect to car** with the ignition ON.
3. "Try with a recorded drive" works without the car.
4. To switch between car and recorded drive, tap Stop in the notification and reopen the app.

## Patches to the original Python
- `--host` option, and COM / Wi-Fi adapter support (only `socket://127.0.0.1` means the bridge).
- Parked mode reads battery voltage over a serial port too.
- `cars/i20.json` profile, set active.

Read only: the scanner never clears codes or writes to the car.
