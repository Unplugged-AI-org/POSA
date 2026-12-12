# Pixel 7 compass check, December 12

On the offline Pixel 7 running Android 17, the blue position marker stayed visible after the compass reading expired. The direction arrow and the heading text disappeared. GPS continued to deliver fresh positions. [Phone record and tested APK](pixel-7.json)

| On the statewide map | Before pausing motion sensors for POSA | After the heading expired |
| --- | --- | --- |
| Displayed heading | 69° true | No heading text |
| Blue position marker at map center | Visible | Visible |
| Blue arrow pixels in the sampled ring around the marker | 242 | 0 |
| Accepted position updates | 2 | 7 |

The phone used live location and motion sensors. With the statewide map centered on a fresh location, the tester captured the marker, then used Android’s `cmd sensorservice set-uid-state` to mark the test app idle. After seven seconds the old heading had expired. The two subsequent readings had the same last-heading timestamp while the accepted position count rose from seven to eight. The tester cleared the temporary sensor override with `reset-uid-state`. The pixel counts compare the marker color in the same ring outside the position dot in both captures.

The 69° reading records what POSA displayed. Measuring absolute compass error still requires a documented phone pose and an independently known true bearing.
