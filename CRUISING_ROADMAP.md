# Cruising cockpit

## Available in 1.3.0

- Cruise, Touring, Minimal and Custom layouts. Speed remains visible at the top. Reorder or hide the other cards in Settings.
- Classic, Iron Man, Batman and Optimus inspired cockpit styles use original instrument graphics and animated scenes.
- Optional visual cruise advisory compares GPS speed with a rider-selected target band. It has no connection to throttle controls.
- Optional read-only RPM from a paired classic Bluetooth ELM327-compatible SPP adapter using OBD-II PID 010C. The bike's diagnostic connector, adapter and ECU must support this protocol. Compatibility with the 2022 Classic 350 has not been verified.
- Estimated gear uses GPS speed and five manually measured RPM-per-km/h ratios. Estimates are withheld at low speed or when ratios are ambiguous. Clutch slip and GPS error can invalidate estimates. No default ratios are assumed.

## Setup and verification

Pair a compatible adapter in Android Bluetooth settings while parked, then select it under Settings → Engine diagnostics. The Engine RPM card appears after selecting an adapter. BLE-only adapters are not supported. Use a compatible motorcycle diagnostic cable if required by the bike. Confirm RPM against a trusted source before relying on it. Disconnect from Settings or the notification when finished.

Gear calibration requires reliable measurements for each gear with the clutch fully engaged. Collect measurements with a safe, hands-free logging method or with professional assistance. Enter the measured RPM divided by speed in km/h for gears 1–5. The ratios must decrease from first to fifth. Do not interact with the phone while riding.

## Suggested next work

1. **Ride history and replay** — save GPS traces locally with opt-in retention, distance, moving time and peak speed.
2. **Maintenance diary** — oil, chain, tyre and service reminders based on the app odometer and dates.
3. **Cruise summaries** — moving average speed, stopped time and distance since the last break.
4. **Fuel planning** — record refill costs, calculate range from full-tank history and flag low estimated range.
5. **Parking pin** — save the last parked location with a manual confirmation.
6. **Cockpit editor** — preview themes and widget arrangements before applying them.
7. **OBD logging** — opt-in session recording for RPM and supported ECU PIDs after checking adapter and vehicle compatibility.
8. **Pod stability** — capture Bluetooth status and protocol timings during a real ride, then verify reconnection and display behavior.

## Pod display limits

The Classic 350's RE_DISP Tripper Pod accepts fixed BLE screen fields for navigation, compass and a limited set of symbols. No verified frame for arbitrary track titles, weather text, full maps or custom wallpapers is available. A different Tripper Dash supports a different transport and is outside this integration.

Pod display settings include a next-turn icon and a choice of remaining distance, estimated time or arrival for locally planned routes. An optional phone battery alert uses the pod's low-battery glyph at 20% or below. It does not display a percentage and needs physical verification. The clock is controlled by the pod firmware.
