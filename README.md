# RETripperPod

An experimental Android rider companion for the Royal Enfield Tripper Pod.

## Test on Android

Download the APK from [downloads](downloads/) and install it on your Android phone. Android may ask you to allow installation from your file manager or browser. Only install APKs from a source you trust.

Switch on the bike, open Tripper Pod in the app, grant Nearby devices access, scan, select the pod and enter the code displayed on it. Select Compass or Automatic under Pod display. Keep the bike stationary for the symbol previews.

## Features and limitations

- GPS ride tracking, speed, trip meters and fuel logs
- Local waypoint guidance and optional notification-based navigation forwarding
- Pod navigation, compass and clock modes
- Distinct built-in pod symbol previews for compass, low battery and no mobile data
- Optional weather forecasts and media-session access
- Experimental now-playing scroll probe that sends four-character windows of the title and artist in reserved screen bytes; navigation takes priority

The old call-overlay text probe showed the call icon. The scrolling text probe is unverified and the pod may ignore the reserved bytes. Arbitrary text, live music and weather rendering on the pod have not been verified. Switching to the native clock may cause a brief pod reconnect. Physical compatibility depends on the pod and phone. The app is independent of Royal Enfield.

Weather requests use rounded coordinates with Open-Meteo when enabled. Media and external navigation require Android notification access. Keep the phone and pod interaction hands-free while riding.

## Physical test results

The rider confirmed compass mode on a physical Tripper Pod. A short recording shows the direction changing between NE, E, N, NW and W. Calibrated accuracy and long-duration stability remain unverified. The scrolling-title experiment still needs a physical test.

## Build

Use JDK 17 and Android SDK 34. Open this repository in Android Studio, or run `./gradlew :app:assembleDebug :app:testDebugUnitTest`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Protocol background is available in the [community research](https://github.com/jnsdias/wazetripper/blob/main/docs/PROTOCOL.md).
