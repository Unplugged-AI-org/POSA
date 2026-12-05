# Pennsylvania map on a physical Pixel 7

On December 5, 2026, the bundled map opened at Ohiopyle on Android 17 (API 37) in a fresh test profile. Ohiopyle and the Youghiogheny River were readable on first open. Panning revealed Ohiopyle State Park and Flatrock. Zooming in changed the scale from 200 m to 100 m and revealed Lower Baughman Trail. [Device and build record](result.json)

| Open at Ohiopyle | After a pan | After one zoom in |
| --- | --- | --- |
| [Opening screenshot](01-open.png) | [Panned screenshot](02-pan.png) | [Zoomed screenshot](03-zoom.png) |

## Repeat the walkthrough

1. Start with a clean Android profile. Enable airplane mode and turn off Wi-Fi, mobile data and location services. Check that Android reports no active default network.
2. Install the Day 5 APK over USB and compare the installed base APK's SHA-256 with the device and build record. The tested APK declares no permissions.
3. Launch POSA and tap **Open Map** on the welcome screen. Look for **Ohiopyle** and **Youghiogheny River**.
4. Drag the map up and left, then tap **Zoom in** once. Check that the viewport moves, the scale changes, and trail and river features remain readable. On the 1080 × 2400 test display, the drag moved from (800, 1400) to (320, 980) over 600 ms.
5. Tap **Back**, then **Open Ask**. Close and relaunch POSA. Tap **Open Map** from Ask and check that Ohiopyle is visible. Tap the OpenStreetMap attribution to read the bundled data notice.
6. Verify that airplane mode is still on and there is still no default network. The device and build record includes the observed state before and after this walkthrough.

## Build checks

All nine Android JVM tests and nine Python tests passed. The statewide map test read named landmarks in Ohiopyle, Pittsburgh, Harrisburg, Erie, and Philadelphia. Android lint reported zero errors and one Gradle wrapper update advisory. The APK verifier checked 19 app assets, 155 renderer theme files, and the pinned runtime libraries. Android’s `apksigner` verified the debug signature.

[Public source commit](https://github.com/Unplugged-AI-org/POSA/commit/29ac3cacbad4ebb7ea7663ba8998c9232cb66128) · [Installable build](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.4)
