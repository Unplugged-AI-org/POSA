# Day 6 · Interrupted download, offline search and saved waypoint

On December 6, 2026, a physical Pixel 7 running Android 17 recovered an interrupted Downtown Pittsburgh download. After a cold restart with Wi-Fi off, POSA found **Fort Pitt Museum** at **40.44068, −80.00966** and opened it on the downloaded map. A separate restart preserved **Trail meetup** at **40.43586, −79.99634** on the bundled Pennsylvania map. [Device and build record](result.json)

We installed `0.1.0-preview.6-debug` (code 12) in a fresh Android test profile. The installed APK matched SHA-256 `b093a12bd153813a0f137130a31e6b5f56b51522136591932f2f87f1320a7df9`. The Pittsburgh pack was version `2026-12-06.1`, totaling 538,333 bytes. [Tested APK](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.6) · [Tested source](https://github.com/Unplugged-AI-org/POSA/commit/07619bc1d6b268c6838e1d60dfa7aff65a77d76a) · [Map and index manifest](../../../tools/map-packs/pittsburgh/manifest.json)

## Repeat the download and search

1. On the fresh install, enable airplane mode, keep location services off and turn Wi-Fi on for the download. Choose **Open Map → Map areas → Download area**.
2. Turn Wi-Fi off before the index finishes. The phone retained the verified 263,901-byte map. **Retry download** appeared, **Open downloaded map** was disabled, and the search field remained hidden. To catch the gap on a fast connection, we watched for the verified map file in staging and switched Wi-Fi off as soon as it appeared. [Interrupted download](01-interrupted.webp)
3. Force-stop POSA, reopen **Map areas**, reconnect Wi-Fi and tap **Retry download**. The phone reused the staged map, downloaded the 274,432-byte index and displayed **Ready offline. Map and place index verified.** Both on-device file hashes matched the manifest. [Ready area](02-ready.webp)
4. Turn Wi-Fi off again. With airplane mode on, Android reported no default network. Force-stop and reopen POSA, open **Map areas**, search for **Fort Pitt Museum**, then tap the single result. The downloaded map showed the same name and coordinates. [Offline result](03-offline-result.webp) · [Downloaded map](04-offline-map.webp)

## Repeat the bundled-map and waypoint check

1. Return to **Pennsylvania map**. The Allegheny and Monongahela rivers were labeled near Point State Park at a 200 m scale. Drag up and left to bring Steel Plaza and First Avenue into view, then tap **Zoom in** once. The scale changed to 100 m and Ross Street was readable. [Opening view](05-bundled-open.webp) · [Pan](06-bundled-pan.webp) · [Zoom](07-bundled-zoom.webp)
2. Tap **Add waypoint**, move the map to a sample point and tap **Use map center**. Name the point **Trail meetup** and save it. Force-stop and reopen POSA while offline. The marker reappeared on the bundled map. **Saved waypoints (1)** showed the same name and coordinates recorded before the restart. [Restored marker](08-waypoint-marker.webp) · [Saved coordinates](09-waypoint-list.webp)
