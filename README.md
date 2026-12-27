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
- Optional incoming cellular-call icon, using Android Phone permission
- Pod day/night mode is separate from the phone cockpit theme
- Now-playing mode preserves navigation or compass while pod text rendering is unavailable

The call-overlay text probe showed the call icon, and the scrolling-title probe produced a blank screen on the tested pod. Both probes were removed. Arbitrary text, live music and weather rendering on the pod remain unverified. Switching to the native clock may cause a brief pod reconnect. Physical compatibility depends on the pod and phone. The app is independent of Royal Enfield.

Weather requests use rounded coordinates with Open-Meteo when enabled. Media and external navigation require Android notification access. To test incoming calls, enable Incoming cellular call icon under Pod display and grant Phone permission. The app reads call state only and does not use phone numbers. Internet calls may not be detected. Call overlay behavior still needs a physical pod test. Keep the phone and pod interaction hands-free while riding.

## Physical test results

The rider confirmed compass mode on a physical Tripper Pod. A short recording shows the direction changing between NE, E, N, NW and W. Calibrated accuracy and long-duration stability remain unverified. The scrolling-title experiment produced a blank screen on the tested pod.

## Build

Use JDK 17 and Android SDK 34. Open this repository in Android Studio, or run `./gradlew :app:assembleDebug :app:testDebugUnitTest`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Protocol background is available in the [community research](https://github.com/jnsdias/wazetripper/blob/main/docs/PROTOCOL.md).
