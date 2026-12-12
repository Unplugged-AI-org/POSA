# Day 12 · Offline Ask, Map and Field Kit on Pixel 7

On Android 17, preview.12-debug (20) returned from Ask to **Fort Pitt Museum** on the downloaded map and to the **Museum walk** checklist even after a different trip was opened. Attaching and removing either object preserved the unsent question. The phone had airplane mode on, Wi-Fi off and no active default network at every recorded step. The first rehearsal used APK SHA-256 `e1f5ce8a…`. [First phone record and full hash](pixel-7.json)

| Check | Observed on the Pixel 7 |
| --- | --- |
| First use and missing pack | A new Android test user opened to Welcome with an empty Field Kit. From Ask, **Find on map** opened Map areas. The screen said **Download both files to use this area offline.** Search was hidden, opening the downloaded map was disabled and Back restored the draft. |
| Selected place | The previously prepared Downtown Pittsburgh pack returned one match for **Fort Pitt Museum**. Ask displayed the name and coordinates. Returning reopened the same map selection, including after submitting the sample question and opening its source. The direct search and the **Open Map → Map areas** route both attached the same place. [Ask with place](museum-attached.png) · [Reopened map](exact-place-return.png) |
| Saved checklist | The first trip contained **Check map**. The second contained **Pack camera**. Opening the second trip after attaching the first, then pressing Back, kept the first attachment. **Return to checklist** reopened the first trip and its task. [Ask with checklist](checklist-attached.png) |
| Draft controls | With either object, the unsent draft remained visible and no results appeared on attach, Back or removal. **Remove attachment** cleared the object and its return control. Explicitly submitting the emergency kit example opened the reviewed answer. Its displayed source excerpt matched the bundled Ready.gov passage in full. |
| In-place upgrade | The existing QA user updated from preview.10-debug (19). **Pittsburgh overnight** kept its three tasks, completion states, two unfinished tasks and zero missing items. Both the Field Kit and saved-waypoint databases had identical SHA-256 hashes before and after the walkthrough. |

## Tracking notification on the revised build

The second debug APK (`5fe0dc9c…`, also version code 20) changed where Android delivers the tracking notification tap. We entered an unsent draft, opened Map to start tracking, and pressed Back to Ask. We tapped **POSA is tracking your position and heading** in Android’s notification shade. Map reopened. From **Map areas**, we selected **Fort Pitt Museum** and tapped **Ask about this place**. Ask showed the original draft and the museum at 40.44068, −80.00966. **Return to place** reopened that selection. [Notification and handoff retest with full APK hash](notification-retest.json)

The same APK passed the missing-pack, direct search, checklist selection, alternate-trip, removal, explicit submission and reviewed-source checks offline. For this retest we copied the two pinned Pittsburgh fixture files from the earlier QA profile, checked their SHA-256 hashes, and let the app verify the pack on startup. The fresh-user and preview.10 in-place upgrade results in the table belong to the first APK.

## Repeat the walkthrough

1. On a spare Pixel with a clean test user, start offline. Open Ask and enter `What should I pack for Juniper Shelf` without submitting. Choose **Find on map** with no pack installed. Check the message, unavailable controls, Back destination and draft.
2. Create **Museum walk** and **River walk** in Field Kit with distinct sample tasks. Attach **Museum walk** to Ask. Open Field Kit again, switch to **River walk** and press Back. Choose **Return to checklist**. Verify the first trip and its task, then press Back and remove the attachment. Repeat and explicitly submit the emergency kit example. Open the source, scroll back and return to the same checklist.
3. In a test user with the verified Downtown Pittsburgh pack, open **Find on map**, search for **Fort Pitt Museum** and tap the result. Back out without attaching and compare the draft. Repeat, tap **Ask about this place**, compare its coordinates, return to the place and remove the attachment. Repeat through **Open Map → Map areas**, submit the emergency kit example, read the source and return to the place.
4. For the upgrade check, start on a compatible preview.10-debug installation with the saved Pittsburgh overnight fixture. Record its checklist and database hashes. Install the new debug APK in place, reopen the same trip and compare. [Predecessor fixture](../../field-kit-pixel-7/day-8/README.md)

The tested artifact was a locally built, debug-signed APK installed over USB. The clean test used Android’s per-user installation of that APK. A signed Play bundle and the APK set generated from it need their own installation and walkthrough record.
