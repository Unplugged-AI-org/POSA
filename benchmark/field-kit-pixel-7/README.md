# Day 7 · Reopen an offline trip checklist

On December 7, 2026, we force-stopped POSA on a Pixel 7 with airplane mode on and Wi-Fi off. **Pittsburgh overnight** reopened with the task edit, the field note, and the shared headlamp linked to both unfinished tasks. The checklist showed **2 unfinished tasks · 1 missing item**. On the bundled Pennsylvania map, **River overlook** reappeared in the waypoint list at **40.44170, −80.00510**, the coordinates recorded before the restart. [Reopened trip](reopened-trip.png) · [Saved waypoint after restart](reopened-waypoint.png)

Before the restart, changing the headlamp to **Available** brought the missing count to zero and left two tasks unfinished. Changing it back to **Missing** restored the original count. Tapping the same unfinished task twice in quick succession also preserved its original state.

## Repeat the walkthrough

1. Start with a fresh Day 7 installation in a test profile. Switch on airplane mode and turn off Wi-Fi. Open POSA, tap **Open Field Kit → New trip**, enter **Pittsburgh overnight**, and tap **Save**.
2. Tap **Add gear**, enter **Headlamp**, select **Mark as missing**, and save. Use **Add task** to create **Pack first aid kit**, **Read trail signs**, and **Set up camp**. Link the existing headlamp to the last two tasks. Mark **Pack first aid kit** complete.
3. Use **Edit** to rename **Read trail signs** to **Read trail signs at dusk**. Tap **Add note** and save “Meet at the river overlook before dusk.” Return to the welcome screen, open **Map**, then tap **Add waypoint → Use map center**. Save the point as **River overlook**.
4. Force-stop POSA and reopen it with connectivity still off. Open Field Kit and check the task edit, completion state, both gear links, and field note. Open Map and check the waypoint name and coordinates under **Saved waypoints**.

The expected checklist has **2 unfinished tasks · 1 missing item**. The two tasks share one headlamp. Leave the trip and waypoint on the phone for the Day 8 in-place update.

## Tested build

| Item | Value |
| --- | --- |
| Device | Physical Pixel 7, Android 17 (API 37), `CP3A.261005.002.A1` |
| Package and version | `ai.unplugged.posa.debug`, `0.1.0-preview.7-debug` (13) |
| Installed APK SHA-256 | `4e5203980e03f55211fa138a649ec469bf2d0016969c96807246b0eff4b75423` |
| Signing certificate SHA-256 | `b3ccdb0b07c4acfbc580f2c3d0a01936df09e57a140e1112522c6ed581b6b223` |
| Source | Day 7 review build based on `11304f9566af529ad12c7b04e882bc720d7bdc62`, with Git tree `dd8e4e76a70b2c269576eb84d63c53d70e0dc87f` for the `app/` directory |
| Field Kit database | `field-kit.db`, version 1. [Exact SQL used to create the database](../../app/src/main/res/raw/field_kit_v1.sql) |
