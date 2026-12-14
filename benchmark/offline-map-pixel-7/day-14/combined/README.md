# One search across state lines on Pixel 7

On December 14, we downloaded Ohio, West Virginia and Pennsylvania through the app on a Pixel 7 running Android 17. We kept Delaware and Downtown Pittsburgh installed. The upgrade to `0.1.0-preview.14.1-debug` (22) preserved the downloads. The installed APK matched the local build. [Checksums and results](pixel-7.json)

## Offline walkthrough

1. Enable airplane mode, turn Wi-Fi off and confirm Android has no default network. Force-stop the app, reopen it, then tap **Find on map**. The [search screen](offline-areas.png) lists every ready index. Pennsylvania is selected for download management.
2. Tap **Open all maps**. The [combined map](offline-all.png) shows cities and roads in four states. The Pennsylvania download covers the Pittsburgh area, so the app uses one statewide map for that area and retains both place indexes.
3. Go back and search for **Wheeling** with **All distances** and no location permission. Open the West Virginia result. Zoom out to see the [border region](offline-wheeling-region.png). Tap **Map areas** to use the map center at 40.06396, −80.72091.
4. Set the [radius](radius-menu.png) to 20 miles, search for **library** and scroll to see the [11 matches in distance order](wheeling-library-list.png). Open a result in each state, returning to the same list with Back. No state selection changes are needed.

| Result | State | Straight-line distance |
| --- | --- | ---: |
| [Ohio County Public Library](marker-wv.png) | West Virginia | Under 0.1 mi |
| [St. Clairsville Public Library](marker-oh.png) | Ohio | 9.6 mi |
| [Avella Area Public Library](marker-pa.png) | Pennsylvania | 19.7 mi |

## My location

The Pixel already had a previous location request recorded and no location permission. Tapping **My location** opened Android’s permission prompt. Pressing Back returned to [the map with optional Location help](location-retry.png). A second tap opened the permission prompt again. Neither tap opened App info.

After restoring connectivity, we selected **Only this time**. The Pixel acquired a fresh fix, **Recenter** was available and Map areas selected **My location** as the search origin. We stopped tracking and closed the app. Both location permissions were off again. No live position appears in the record.

## Additional checks

The [five-mile search](library-5.png) returned two libraries. At 50, 100 and 500 miles and **All distances**, the app showed the nearest 30 matches. The result limit applies across all downloads together.

**Border duplicates.** The Ohio and West Virginia indexes both include Bridge Park at the same coordinates. [One result](border-duplicate.png) appeared in a five-mile search. The area label identifies the index that supplied the result.

**Different places with the same name.** Searching for **Dover Public Library** returned no matches within 5 miles. At 100 miles we saw the library in Ohio, 51.1 miles away. At [500 miles](dover-500.png) we also saw Andover Public Library and [Dover Public Library in Delaware](marker-de.png), 283.6 miles away. The search matches text anywhere in a name.

The [host test](RenderCheck.java) used the production Mapsforge reader on real downloaded files. It found [nonempty tiles](render.txt) at 70 simulated points between Ohio, West Virginia and Pennsylvania and 37 between California and Nevada. It rejected a point between the two regions. The phone stayed in one place during testing.

On the build machine, we also searched for a known place within five miles of its coordinates in each of the 51 state and D.C. indexes using a SQLite adapter. All 51 Android project unit tests passed. Debug lint reported three warnings and no errors.
