# Day 10 Map checks

On the Pixel 7, one tap of **Recenter** returned the blue marker to the center after a pan. In the second trial the marker was visible at the center within 0.36 seconds of the tap, including capture and service sampling. POSA reported 11 accepted fixes before and after, with the same last-fix timestamp. The camera continued to follow. [Physical phone observations](pixel-7.json)

## Compass

With the tester pointing the top of the stationary Pixel approximately north, Day 9.2 showed 0° true across three samples. Day 10 showed 0° true in the first trial and 1° true in the repeat. The physical reference was approximate. These observations cannot quantify an absolute compass error or establish what caused the offset seen on the commute.

A separate regression reproduced a posture error. With the rear camera facing magnetic north and an upright phone rolled 20° to one side, the old calculation returned 90°. Day 10 uses the tilt of the screen plane to select the rear-camera direction near upright. The regression now returns 0° across all four display rotations. [Regression test](../../../app/src/test/java/ai/unplugged/posa/MapCompassTest.kt)

On the offline Android 12 emulator, we injected known gravity and magnetic-field vectors at a synthetic Pittsburgh fix. The expected true bearings include the local magnetic declination.

| Pose | Expected true | Displayed | Drawn arrow |
| --- | ---: | ---: | ---: |
| Flat, screen top toward magnetic north | 350.73° | 351° | 349.5° |
| Upright, rolled 20°, camera toward magnetic north | 350.73° | 350° | 349.5° |
| Upright, rolled 20°, camera toward magnetic east | 80.73° | 80° | 79.6° |

## Repeat Recenter

1. Open the statewide Map, allow location and wait for the blue marker within coverage.
2. Pan away while tracking. Tap **Recenter** once. Check that the marker returns to the center.
3. For a controlled run, stop supplying synthetic points after the first fix. Compare the service’s accepted fix count and timestamp immediately before and after the tap. Then supply a different point and verify it stays centered.

On the emulator, the fix count stayed at four, the timestamp and service start ID stayed the same, and the next point was centered. On the physical phone, new fixes arrived during the first screenshot. A faster second capture confirmed the marker returned using the existing fix. Both devices ran the same build 19 APK. [Emulator readings and inputs](emulator.json) · [Tested source](https://github.com/Unplugged-AI-org/POSA/commit/7b07ae3f54efea96d28c98f8b95610fb9bceed32)
