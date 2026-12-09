# ezBPM

A lightweight Android BPM tap-tempo and drum-machine UI prototype.

## Current scope

- Native Android Java UI; no Compose and no third-party UI dependencies.
- Material-style light appearance based on the ezCD color palette.
- Tap-tempo screen with a single large TAP display.
- The TAP display is designed to become a BPM value when the measurement is stable, and return to TAP when the value becomes unstable.
- Half/double tempo controls, N/SW algorithm selector, and reset control.
- Drum-machine UI cards for PLAY and WAIT, including sample selection, AWAIT/BLOCK mode, ratio fields, and BPM/ms selection.

## Not implemented yet

The tap-tempo measurement algorithm, audio playback, scheduling, drag reordering, and persistence are intentionally left as integration points. The public UI callback `setTapResult(Double bpm)` updates the TAP display: pass a valid BPM to show the number, or null to restore TAP.

## Build

Open the project in Android Studio with JDK 17 and Android SDK 36. The project uses Gradle 8.13 and Android Gradle Plugin 8.13.0.

- Minimum Android version: Android 8.1 (API 27)
- Compile SDK: 36
- Target SDK: 34
- Application ID: `com.iqonli.ezbpm`
