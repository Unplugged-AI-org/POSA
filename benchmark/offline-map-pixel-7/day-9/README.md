# Day 9 · Live position and facing direction

Open Map and allow location access. Walk to move the marker, or turn the phone in place to rotate the arrow. Swipe to explore another part of the map. **My location** recenters immediately when a fresh fix is available and makes the camera follow subsequent fixes.

The map stays north-up. The arrow shows the top-edge direction when the phone is held flat and uses the rear-camera direction when held upright. The displayed heading uses true north when a fresh position is available for the magnetic correction. An unreliable or stale heading leaves a plain blue marker.

## Physical Pixel 7

On December 9, 2026, the Pixel 7 ran Android 17, build `CP3A.261005.002.A1`, with airplane mode on and Wi-Fi off. The tested app was `0.1.0-preview.9.1-debug` (code 17), built from `9968e78`. Its installed APK SHA-256 was `5f05a225e483efb9f2a0a5b82043c24eaab7c91f7fce985ac228f28654ab4578`.

| Action | Observed outcome |
| --- | --- |
| Open Map and deny location | The map remained usable. Reopening it kept the permission prompt dismissed and created no location request. |
| Grant precise location and allow notifications | Map started tracking automatically. It displayed a compass heading and successive fixes with estimated accuracies of ±14 m and ±6 m. |
| Press Back to close Map | Over eight seconds, the running service accepted eight new position updates and 31 new heading readings. |
| Press Home to switch away from POSA | Over another eight seconds, the service accepted eight new position updates and 30 new heading readings. Reopening Map showed a fresh position and direction. |
| Switch off the screen on the USB-connected phone | Android reported Dozing throughout an 18-second interval. The service accepted 17 new position updates and 68 new heading readings. |
| Tap **Stop tracking** in the Android notification | Android released POSA's GPS and fused-provider requests. Returning to the still-open Map kept tracking stopped. Tapping **My location** restarted it. |

These are counts of provider and sensor callbacks on a stationary handset. The app keeps its latest readings in memory. The service diagnostic exposes counts and elapsed timestamps without coordinates. POSA starts its Android location foreground service from the visible Map using the foreground location permission. [Android foreground-service rules](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)

## Stationary compass turn and swipe test

On an offline Android 12 emulator we kept the GPS point fixed and changed the simulated magnetic field. The heading label changed from 351° true to 261° true. The direction drawn on the map changed from approximately 350° to 263° while the location timestamp stayed the same.

A normal swipe moved the marker off center. A subsequent GPS fix updated the marker while the camera stayed on the area being explored. One tap of **My location** centered the existing fix, and the next GPS update stayed centered. A separate waypoint test preserved the tapped point while location updates continued. [Recorded phone and emulator observations](results.json)

## Repeat the build 17 checks

1. To reproduce this run, build [the recorded revision](https://github.com/Unplugged-AI-org/POSA/commit/9968e78f2e53c6570aa1affeb5c92537d401ef88) and install it on Android 12 or later. Turn on Android Location and open Map. Allow location access and, on Android 13 or later, allow notifications so the tracking action is visible.
2. Once a position arrives, hold the phone flat and turn it in place. Check the arrow and heading. Pan away, wait for another position, then tap **My location** once. The camera should return to your position and follow future updates.
3. Close Map with Back, then switch away from POSA with Home. On a USB-connected test device, take two readings several seconds apart in each state with the command below. The accepted position and heading counters should advance as fresh readings arrive.
4. Expand the POSA notification and tap **Stop tracking**. Confirm that the service ends. In the existing Map, **My location** can start a new session. Force-stopping POSA also ends tracking until the user opens it again.

```sh
adb shell dumpsys activity service ai.unplugged.posa.debug/ai.unplugged.posa.MapTrackingService
```

## Tracking controls in build 18

On the same Pixel 7, `0.1.0-preview.9.2-debug` (code 18) showed a fresh position and compass heading on opening Map. After Back and Home, the service recorded another position and nine heading updates. The installed APK had SHA-256 `846273ca8448ca740fb32dedf99b4ec5c8aa873c3bb9adc6e60f75aedcd97611`.

With notifications enabled, **Stop tracking** in the notification ended the service and released the GPS and fused location requests. We then blocked POSA notifications in Android and repeated the test using **Stop tracking** in Map. Both times **My location** restarted tracking. A final in-Map stop released both providers before we restored the original permission settings.

On Android 12 we started placing a waypoint and let the current fix expire. We tapped **My location** before sending another GPS fix to the emulator. Map centered on that next fix. A third fix left the chosen waypoint center in place.

The emulator also exposed the in-Map stop action when we disabled only the **Map tracking** notification channel. Tapping it released both location requests. With Android Location on and all test providers disabled, Map displayed **Location is unavailable**. **My location** retried the request. After we enabled GPS, the next fix centered the map.
