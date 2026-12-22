# Build 30 adaptive trail checks

## Replaying synthetic fixes

Run `./gradlew :app:testDebugUnitTest --tests '*TrailTest'` to exercise the recorder and the original Build 29 regression cases. The [adaptive tests](../../../app/src/test/java/ai/unplugged/posa/AdaptiveTrailTest.kt) supply a fix every two seconds along three equal legs with two right turns. Each route includes 120 seconds of travel followed by 60 seconds of stationary jitter.

| Mode | Approximate speed | Designed distance | Recorded distance |
| --- | ---: | ---: | ---: |
| Walk | 3 mph | 168 m | 168.2 m |
| Cycle | 15 mph | 804 m | 805.0 m |
| Drive | 30 mph | 1,608 m | 1,609.9 m |
| Drive | 55 mph | 2,952 m | 2,955.5 m |
| Drive | 70 mph | 3,756 m | 3,760.4 m |

All 14 combinations produced a connected trail, 120 seconds of estimated moving time and zero distance added at rest. The small distance differences reflect the approximate conversion from metres to synthetic coordinates. These results measure recorder behavior on controlled inputs. Real GPS accuracy varies.

The walking runs use simulated motion or reliable GPS speed. Cycling and driving each run with a quiet accelerometer and reliable speed, a quiet accelerometer and missing speed uncertainty, and no motion or speed data. Separate checks cover the original stationary Pixel offsets, faster repeated offsets with unreliable speeds, a traffic light, loss of coverage, a relocation after a stop, and complete and interrupted file writes.

## Android 11 offline check

Use a fresh disposable API 30 emulator with no saved POSA data. Set `ANDROID_SERIAL` to that emulator. The opt-in test uses Android’s mock GPS provider and leaves a synthetic trail in the debug app.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -g app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell cmd location set-location-enabled true
adb shell input keyevent 82
adb shell appops set ai.unplugged.posa.debug android:mock_location allow
adb shell am instrument -w -e adaptiveRoutes true \
  -e class ai.unplugged.posa.MapTrackingTest#adaptiveRoutesRecordLiveAndStopAtRest \
  ai.unplugged.posa.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The [instrumentation test](../../../app/src/androidTest/java/ai/unplugged/posa/MapTrackingTest.kt) starts tracking on the map, starts recording through the service, and sends walking, cycling and highway fixes through Android. It checks live distance, mph and continuity after each segment, then injects four stationary fixes with up to 15 m of drift. It stops through the map button and reopens the file to verify points and time.

The Build 30 debug run passed on Android 11 with airplane mode on and Wi-Fi off. The 496.4 m synthetic route produced 16 saved points, zero gaps, 48.9 seconds elapsed and 38.2 seconds of estimated movement. A screen capture during recording showed a purple line between Start and the blue marker at 70.0 mph. The route follows synthetic coordinates without road matching. A physical drive remains unverified.

## Stationary regression and diagnostics

The original Build 30 Pixel 7 desk run added two false segments of 8.72 m and 16.50 m. The regression case uses similar offsets at 90 and 176 seconds with synthetic speed spikes, motion bursts and uncertain zero-speed readings. The original run did not log which sensor triggered the decisions.

On debuggable builds only, run `adb logcat -v brief -s PosaTrail:D` during a recording. The log shows elapsed milliseconds, whether the recorder selected the fix, the decision reason, motion state, horizontal accuracy in metres, reported speed and its uncertainty in m/s, speed that passed confidence checks, gap status and estimated moving time. A missing value means the reading was unavailable or failed the confidence check. The log omits coordinates. Compare accepted points with the saved file after stopping to verify persistence.

To repeat the physical test, leave the phone flat for at least 180 seconds after the first usable fix. Check for sustained GPS updates, a single start point, zero distance and zero moving time. Avoid picking up the phone to reconnect USB during the test.

### Pixel 7 follow-up after tightening motion confirmation

The patched debug APK passed the three-minute stationary check. The independent sampler saw 91 distinct usable fixes over 180 seconds and a maximum displacement of 10.5 m from Start. The full 192.092-second recording included startup and stop overhead. The recorder logged one start and 95 stationary-speed rejections. The saved file contained one point, 0 m and 0 ms moving. The original walk was restored with an identical checksum. This run exercised the stationary-speed veto. It cannot establish which sensor caused the earlier false segments.

All 14 synthetic route combinations above passed again after the change. The Android 11 emulator result above predates this change.

## Map camera and marker

After the camera update, the offline Android 11 test passed twice with the patched recorder. On the 496.4 m route it checks that the initial camera stays put as the marker walks, Recenter moves once, and cycling leaves the camera fixed. During the driving segment the camera follows only when explicitly enabled. With Follow on at rest, the test injects 12 m, −8 m, 15 m and 0 m offsets at zero speed and alternating speed uncertainty. It checks that the camera center and speed panel height stay unchanged, and verifies that the saved trail contains exactly the pre-stop points, without gaps.

The display filter is independent of the recorder. Run `./gradlew :app:testDebugUnitTest --tests '*MapDisplayFilterTest' --tests '*MapHeadingFilterTest'` to exercise provider changes, drift, walking through driving, signal recovery, repeated compass callbacks, rotations and the transition through north. On a real phone, verify panning cancels Follow and Recenter leaves it off. Zoom in to inspect the accuracy circle when the reported radius is smaller than the marker.

### Physical Pixel 7 map check

The verified debug APK passed on the Pixel 7. Follow changed to Following, a pan disengaged Follow, and Recenter returned the marker to the center without turning Follow on. At two steps closer zoom, the blue dot stayed at the same screen position in 14 stationary samples with Follow off and 12 with Follow on. The sampled map area outside the marker region was unchanged between frames in each series. These samples cannot exclude flicker between captures.

The 191.430-second desk recording contained the start point at 4.324 seconds, zero distance and zero moving time. Diagnostics reported 93 stationary-speed rejections after Start. The desk recording was cleared through the app and the prior Build 29 walk was verified separately.

### Pixel 7 outdoor walk

The Build 30 debug app saved 80 points over 8 minutes 31 seconds. The trail measured 0.27 mi (434.8 m), with 6 minutes 20 seconds of estimated movement and no marked gaps. The walker reported no map flicker and said the distance matched their expectation.

The earlier 0.55 mi Build 29 walk followed a different route. Neither walk had an independent distance measurement, so these results cannot establish a change in distance accuracy. Cycling and driving have been tested with simulated fixes only.
