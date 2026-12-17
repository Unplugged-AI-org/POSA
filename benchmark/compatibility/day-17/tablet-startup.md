# Tablet startup on Android 15

The [19,666 ms launch from December 16](../day-16/README.md#emulator-evidence) did not recur. On three fresh tablets, the same Build 26 APK took **1.10 to 8.49 seconds** to reach Welcome. The fastest first launch followed a wait for background activity to settle. The original cause remains open.

## First launch, cold repeats and reinstall

On December 17 we started two separate tablet emulators without snapshots and installed one debug build on each. Each fresh installation opened to Welcome offline. The same screen appeared after every cold restart and after uninstalling and reinstalling the identical APK. [Ten POSA launches and four Settings launches](tablet-startup.json)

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

## Comparing three fresh Build 26 installations

A separate [offline walkthrough](README.md#build-26-emulator-checks) reached Welcome in 8,493 ms. We then took a fresh tablet with the same APK and waited until the emulator’s CPU usage stayed below 30% for two consecutive five-second samples. That took 15.3 seconds after installation checks. POSA had never been opened. Its first launch took 1,099 ms, Settings took 1,056 ms and a cold repeat of POSA took 815 ms. [Android events and prelaunch samples](tablet-events.json)

| Interval | Startup trial | Offline walkthrough | Waited for low CPU use |
| --- | ---: | ---: | ---: |
| Total time to display Welcome | 3,805 ms | 8,493 ms | 1,099 ms |
| Process bound to end of activity creation | 1,819 ms | 5,427 ms | 482 ms |
| Time inside `performCreate` (included above) | 126 ms | 144 ms | 125 ms |
| End of activity creation to launch event | 576 ms | 739 ms | 226 ms |

The largest difference occurred after Android bound the process and before the activity finished starting. Between the fastest and slowest runs, that interval varied by 4,945 ms. Only 19 ms of the difference was inside `performCreate`. The event log does not break down the remaining time. [MainActivity](../../../app/src/main/posa/MainActivity.kt) opens Welcome on a fresh install. The map copy starts later when the tester opens Map.

System load and caching could both contribute. The tests cannot separate those effects from app work or establish a speed difference between builds. For the next comparison, record the prelaunch CPU samples, separate fresh installs from cold repeats and repeat on a physical tablet.
