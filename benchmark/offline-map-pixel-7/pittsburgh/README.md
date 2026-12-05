# Downtown Pittsburgh on a physical Pixel 7

On December 5, 2026, POSA preview 5 opened its bundled Pennsylvania map at Point State Park in a fresh Android 17 profile. The Allegheny and Monongahela rivers were both labeled. Airplane mode was on with Wi-Fi, mobile data and location services off. Android reported no default network before installation and after the walkthrough. [Device and build record](result.json)

| Open near Point State Park | Pan toward Steel Plaza | Zoom in to Ross Street |
| --- | --- | --- |
| [Opening screenshot](01-open.png) | [Panned screenshot](02-pan.png) | [Zoomed screenshot](03-zoom.png) |

## Repeat the walkthrough

1. In a fresh Android profile, enable airplane mode and turn off Wi-Fi, mobile data and location services. Install the preview APK over USB. The tested APK declares no Android permissions.
2. Launch POSA and tap **Open Map**. The opening view at 40.4417, −80.0051 showed Point State Park, the Allegheny River, the Monongahela River and Gateway Station at a 200 m scale.
3. Drag up and left. The phone showed Pittsburgh Union Station, Steel Plaza and First Avenue. The test drag moved from (800, 1400) to (320, 980) over 600 ms on the 1080 × 2400 display.
4. Tap **Zoom in** once. The scale changed to 100 m, and Ross Street, Crosstown Boulevard and Station Square Trail were readable.
5. Tap **Back**, then **Open Ask**. Wait until Ask displays **Search**, close POSA and relaunch. **Open Map** from Ask returned to Point State Park and both rivers. Tapping the attribution opened the bundled map notice with the September 25, 2026 map date.

[Public source commit](https://github.com/Unplugged-AI-org/POSA/commit/7699ebb515a67d2ef9b70188dbd984f0d86b48f3) · [Installable build](https://github.com/Unplugged-AI-org/POSA/releases/tag/v0.1.0-preview.5)
