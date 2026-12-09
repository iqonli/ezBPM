# ezBPM

Native Android tap-tempo and step-based drum-machine prototype.

## UI implementation

- Android framework Views only; no Compose, AndroidX, Material Components, or third-party UI dependencies.
- Uses the same native `Theme.Material.Light` approach as ezCD.
- Native Material tab cells with full-width selected indicators and native ripple feedback.
- Tap surface fills the page; controls float over its lower edge.
- BPM readout uses grayscale only.
- Drum cards are PLAY and WAIT.
- PLAY mode and WAIT unit are single state buttons with a swap icon.
- WAIT value, numerator, and denominator accept decimal values. The calculated duration updates live.
- The card header supports vertical drag sorting and horizontal swipe-to-delete, with native View property animations.
- The add action is a floating plus button at the lower-right corner.
- Tapping outside an EditText clears focus and hides the keyboard.

## Not implemented

Tap interval estimation, audio decoding/playback, loop rendering, sample persistence, and playback scheduling are not connected yet.

## Build

- Application ID: `com.iqonli.ezbpm`
- Minimum Android version: API 27
- Compile SDK: 36
- Target SDK: 34
- JDK 17
- Gradle 8.13
