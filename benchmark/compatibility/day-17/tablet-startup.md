# Tablet startup on Android 15

The [19,666 ms launch from December 16](../day-16/README.md#emulator-evidence) did not recur in ten cold starts on December 17. We started two separate tablet emulators without snapshots and installed one debug build on each. Each fresh installation opened to Welcome offline. The same screen appeared after every cold restart and after uninstalling and reinstalling the identical APK. [Recorded measurements](tablet-startup.json)

| Time to first display in milliseconds | Build 25 | Build 26 |
| --- | ---: | ---: |
| Fresh tablet, first launch | 2,790 | 3,805 |
| Two more cold starts | 1,115 and 1,202 | 844 and 1,087 |
| Reinstall on the running tablet | 861 | 991 |
| Final cold start | 783 | 773 |
| Settings, early and later | 1,766 and 926 | 1,274 and 900 |

We used Android 15 Google APIs arm64 revision 9 on Emulator 36.6.11, with four virtual cores, 2,560 MiB of RAM, a 1280 × 800 screen at 160 dpi and SwiftShader graphics. Both tablets were offline with location permissions denied. We verified the installed APK hashes before each first launch.

Android marked each launch as cold. We used the TotalTime from `am start -W`, verified that Welcome appeared after each timed POSA launch and left the screen unchanged. Before each repeat we stopped the target process. We measured Settings immediately after the first launch and again after reinstallation as a separate check on system performance.

Both first launches occurred after Android reported boot complete and the launcher had appeared. The four virtual CPU cores averaged about 97% busy around those launches and 70% and 79% around the two reinstall launches. We calculated that percentage from CPU counters before and after each launch, excluding idle and I/O wait. Android’s earlier 19,666 ms observation overlapped slow process starts. The original log did not identify which apps were affected.

The timing pattern is consistent with system load or first-use caching. These tests cannot separate those effects from app work. One fresh emulator per build gives too little evidence to infer a speed difference between builds. Repeat on a physical tablet before making a performance claim.
