# Day 9 · Live position and facing direction

Open Map and allow location access. Move the phone to update its position, or rotate it in place to change the arrow without changing position. Swipe to explore another part of the map. **My location** recenters immediately when a fresh fix is available and makes the camera follow subsequent fixes.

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

## Repeat the checks

1. On Android 12 or later, build and install the Day 9 branch. Turn on Android Location and open Map. Allow location access and, on Android 13 or later, allow notifications so that the notification action is visible.
2. Once a position arrives, hold the phone flat and turn it in place. Check the arrow and heading. Pan away, wait for another position, then tap **My location** once. The camera should return to your position and follow future updates.
3. Close Map with Back, then switch away from POSA with Home. On a USB-connected test device, take two readings several seconds apart in each state with the command below. The accepted position and heading counters should advance as fresh readings arrive.
4. Expand the POSA notification and tap **Stop tracking**. Confirm that the service ends. In the existing Map, **My location** can start a new session. Force-stopping POSA also ends tracking until the user opens it again.

```sh
adb shell dumpsys activity service ai.unplugged.posa.debug/ai.unplugged.posa.MapTrackingService
```
