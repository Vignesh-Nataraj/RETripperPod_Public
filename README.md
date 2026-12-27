# RETripperPod

An experimental Android rider companion for the Royal Enfield Tripper Pod.

## Test on Android

Download the APK from [downloads](downloads/) and install it on your Android phone. Android may ask you to allow installation from your file manager or browser. Only install APKs from a source you trust.

Switch on the bike, open Tripper Pod in the app, grant Nearby devices access, scan, select the pod and enter the code displayed on it. Select Compass or Automatic under Pod display. Keep the bike stationary for the experimental text test.

## Features and limitations

- GPS ride tracking, speed, trip meters and fuel logs
- Local waypoint guidance and optional notification-based navigation forwarding
- Pod navigation, compass and clock modes
- Experimental eight-second call-overlay text probes for music and weather
- Optional weather forecasts and media-session access

The experimental text probes may show only a call icon. Arbitrary text, live music and weather rendering on the pod have not been verified. Physical compatibility depends on the pod and phone. The app is independent of Royal Enfield.

Weather requests use rounded coordinates with Open-Meteo when enabled. Media and external navigation require Android notification access. Keep the phone and pod interaction hands-free while riding.

## Build

Use JDK 17 and Android SDK 34. Open this repository in Android Studio, or run `./gradlew :app:assembleDebug :app:testDebugUnitTest`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Protocol background is available in the [community research](https://github.com/jnsdias/wazetripper/blob/main/docs/PROTOCOL.md).
