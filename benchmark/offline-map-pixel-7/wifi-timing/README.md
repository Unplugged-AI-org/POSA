# Pixel 7 one-tap GPS timing on preview.8.1

## December 9 results for the Day 8 release

The Pixel 7 showed no consistent speed advantage with Wi-Fi on and disconnected. One pair favored Wi-Fi on by 4.0 seconds. The other favored Wi-Fi off by 3.0 seconds. All four taps produced a fresh GPS fix and displayed a live position.

| Trial | Wi-Fi | Tap to GPS delivery to POSA | Receiver time to first fix | Accuracy shown |
| ---: | --- | ---: | ---: | ---: |
| 1 | On, disconnected | 43.906 s | 43.799 s | ±19 m |
| 2 | Off | 47.880 s | 47.791 s | ±29 m |
| 3 | Off | 40.828 s | 40.744 s | ±31 m |
| 4 | On, disconnected | 43.864 s | 43.736 s | ±43 m |

Mean tap-to-delivery time was **43.9 s with Wi-Fi on** and **44.4 s with Wi-Fi off**, with two trials per condition. This comparison describes one stationary phone and one session.

The physical Pixel ran Android 17 build `CP3A.261005.002.A1` and POSA `0.1.0-preview.8.1-debug` (code 15, APK SHA-256 `05a77efb9eb16262d52de413b7722d4765f58215972b854fce1fc88f7b5d6103`). Airplane mode was on throughout. Each trial had no Wi-Fi association or default network, and the background Wi-Fi scanning setting was enabled in both conditions. The receiver was idle and framework caches were absent or over 35 seconds old before each reset request. Android logged all four resets. The exact assistance retained by the chipset and the sky conditions were unmeasured. Before the fourth tap, Android briefly rejoined a saved network during setup. We disconnected it and repeated the setup before timing.

The measurements above use Android’s GPS delivery history after the device-clock tap marker, corroborated by a passive observer’s first-fix callback, a non-mock GPS report, and the displayed Map result. The command below can repeat the comparison using the provider history and hardware counters. [Android location providers](https://developer.android.com/reference/android/location/LocationManager#GPS_PROVIDER)

## Replay the one-tap benchmark

This historical benchmark uses the Day 8 preview, which starts GPS acquisition when you tap **My location**. Day 9 starts acquisition when Map opens or resumes. The runner checks for preview.8.1 (version code 15) before starting. A four-trial block runs with Wi-Fi on, off, off, on. The next block reverses the order.

### Prepare the phone

1. Connect the physical Pixel 7 by USB. Use a test device with the Day 8 preview.8.1 APK installed. Keep the phone still, with the same orientation and view of the sky. Keep the screen unlocked and awake throughout the experiment. [Tagged preview and checksum](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.8.1)
2. Enable airplane mode, device Location, and precise location permission for POSA in the test profile. Open the bundled Pennsylvania **Map**. Use the English app labels.
3. With Wi-Fi on, ensure the device stays disconnected. Out of range of saved networks works. If you temporarily turn off auto-connect for a saved network, record the prior setting and restore it afterward. Keep the Android Wi-Fi scanning setting fixed. Android can allow background scans with the Wi-Fi switch off. The report records the stored setting and the availability Android reports for each radio state. [Android Wi-Fi status implementation](https://android.googlesource.com/platform/packages/modules/Wifi/+/refs/heads/main/service/java/com/android/server/wifi/WifiShellCommand.java)
4. Run from the POSA repository with Android Platform Tools on PATH and Python 3.9+. Use a new output filename for each session. Two blocks give four trials per condition, with each condition starting a block.

```sh
adb devices -l
python3 scripts/compare_wifi_gps.py --serial YOUR_USB_SERIAL --blocks 2 --output /tmp/posa-wifi-gps.json
```

Allow about 20 minutes for two blocks. Use `--first off` to reverse the first block or `--adb` to pass an explicit platform-tools executable.

## Read the evidence

Before each tap, the runner checks for at least 40 seconds with an idle GNSS receiver, aged or empty framework caches, airplane mode, no Wi-Fi association, and no default network. It requests deletion of GNSS aiding data, waits for the native reset log, and rechecks the receiver. The chipset may retain assistance that Android cannot inspect. The experiment describes this reset procedure rather than assuming a fully unaided cold start. Keep the same device position, build, background scan policy, and conditions throughout. Radio state checks are sampled during acquisition.

Each trial records a verified live fix, a 90-second timeout, or an unverified outcome. A live fix requires a fresh, non-mock GPS location, an increased hardware first-fix count, GPS delivery to POSA’s package and UID in the active test profile, and a live location shown by Map. Each verified fix records two intervals on the device clock. `tap_to_delivery_s` starts at the tap marker and can be compared with the historical table above. `gps_request_to_delivery_s` starts when Android registers POSA for GPS updates. The report includes the accuracy estimate shown by Map in meters. A cached, approximate, or fused-only result and missing delivery evidence are recorded as unverified. A changed network condition or unusable starting state interrupts the session and preserves its partial report. No coordinates, network names or raw UI dumps are written to the report.

Compare fixes out of attempted trials and the capped mean wait in both conditions. The capped mean uses GPS registration to delivery for each success and gives a full timeout 90 seconds. The successful-fix median uses that same registration clock. The successful-fix mean tap-to-delivery field uses the clock reported in the table above. Report invalid trials and their reasons separately. A comparison with two or four trials per condition describes that phone, spot, and session. Record battery-saving mode, sky visibility and unusual interruptions alongside the result.

The runner restores the initial Wi-Fi switch on completion or an ordinary interruption and records the observed final state. If USB disconnects or the runner is killed, restore the switch manually. Restore any setup settings you changed, including auto-connect for saved networks.
