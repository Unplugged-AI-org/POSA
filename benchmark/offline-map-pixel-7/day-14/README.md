# State map downloads on Pixel 7 · December 14

See [Offline Maps on Pixel 7](layout/README.md) for the current screen in build 23. The walkthrough below uses the original download screen from build 21.

The [combined map and distance tests](combined/README.md) cover the follow-up build (22), including the permission retry and one offline search across three states.

We upgraded the debug app on a physical Pixel 7 running Android 17 (API 37) from version 20 to `0.1.0-preview.14-debug` (21) over USB. We matched the installed APK’s SHA-256 to the local build. The signed candidate stayed at version 20. [Phone record and checksums](pixel-7.json)

## Download and recovery

1. On Wi-Fi, open **Find on map → Choose map area**. We scrolled through all 52 rows and compared their names with the catalog. The [picker](01-picker.png) listed all 50 states, D.C. and Downtown Pittsburgh.
2. Search for `DE`, choose **Delaware** and tap **Download area**. We force-stopped POSA after 1,880,073 of 21,476,610 bytes. On restart, POSA preserved the partial file, offered [Retry download](03-retry.png) and kept **Open downloaded map** disabled. Retrying completed the install.
3. Start **Alaska** and tap **Pause download**. We paused at 392,847,360 bytes. After retrying, we switched to Downtown Pittsburgh and installed that area while Alaska continued. Both Alaska map files and its place index matched the manifest, as did Delaware’s map and index.

## Offline walkthrough

We turned on airplane mode, turned off Wi-Fi, verified that Android had no default network and force-stopped POSA. We reopened Ask, typed a draft and tapped **Open Map → Map areas**. Pennsylvania opened, and [Delaware was still ready offline](09-restart.png). The [overview](10-delaware.png) showed Wilmington and Dover. [One zoom step](11-zoom.png) revealed Milford and Lewes. After [panning south](12-pan.png), Delmar was visible.

Back in Delaware’s **Offline place search**, we searched for **Dover Public Library**, opened the result and tapped **Ask about this place**. [Ask kept the unsent draft](15-ask.png). [Return to place](16-return.png) reopened the library at 39.15892, −75.52269 on the Delaware map.

We switched to [Alaska](17-alaska.png) and searched for **Alaska State Museum**. It returned one place and opened [its marker in Juneau](19-juneau.png) at 58.29998, −134.41615.

Downtown Pittsburgh still found **Fort Pitt Museum** at 40.44068, −80.00966. After restoring the network, we used **Remove download** for Alaska and restarted POSA. Delaware remained ready offline.

## Coverage

We downloaded two state packs and the Pittsburgh area on the phone. On the build machine, we compared all 51 [catalog](../../../app/src/main/assets/maps/states.json) entries with the [published release](https://github.com/Unplugged-AI/posa-data/releases/tag/v2026.08.07.1) by URL, size and SHA-256 metadata. Using local copies, we verified the checksums of 52 map files and 51 place indexes, read map tiles around each initial view and ran a name search against every index.
