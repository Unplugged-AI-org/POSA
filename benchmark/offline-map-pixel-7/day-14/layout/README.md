# Offline Maps on Pixel 7

We installed `0.1.0-preview.14.2-debug` (23) on a physical Pixel 7 running Android 17. The debug upgrade kept all five downloads. The signed candidate stayed at version 20.

## First download

To start with an empty library, we installed the same source under a temporary application ID on the Pixel. This let us test removal without touching the existing downloads.

1. Open **Ask → Find on map**. The [first screen](first.png) offers **Download your first map** and explains the bundled Pennsylvania map.
2. Type **DC** in the picker. Select **District of Columbia**, check the [download size and version](first-details.png) and tap **Download map**.
3. Watch the [transfer](progress.png). After verification, the [search field and first download](one-download.png) appeared. The map and place index matched the manifest and totaled 19,193,172 bytes.
4. Tap the D.C. row, choose **Remove download** and confirm. The app returned to the first screen. We uninstalled the temporary copy.

## Existing downloads

With airplane mode on and Wi-Fi off, we verified that Android had no default network and restarted the regular debug app. The [library](offline-library.png) showed Delaware, Downtown Pittsburgh, Ohio, Pennsylvania and West Virginia. The storage summary showed 757 MB for the five installed maps and place indexes. [Open Map](open-map.png) showed four states together, including Pittsburgh within Pennsylvania.

**All distances** was selected on entry. Typing **Wheeling** displayed matches without pressing Search. Opening the West Virginia result and tapping **Offline Maps** set the search center to Wheeling.

The [center menu](origin-menu.png) showed coordinates on request. We set the [radius](distances.png) to 20 miles and typed **library**. The [results](results.png) replaced the downloads. Scrolling revealed [11 matches](results-bottom.png), with six from West Virginia, four from Ohio and one from Pennsylvania. We opened [Avella Area Public Library](avella.png), returned to the list and tapped **×**. All five downloads reappeared.

Tapping Ohio showed [storage, version and actions](offline-details.png). We canceled the [removal confirmation](offline-confirm.png) and verified that the count stayed at five. **West Virginia → View map** [centered the combined map](west-virginia.png). In the [download picker](offline-picker.png), entering **PA** found the installed Pennsylvania map.

The installed APK matched the build output. All 54 unit tests passed. Android lint reported three warnings and no errors. [Device and build record](pixel-7.json)
