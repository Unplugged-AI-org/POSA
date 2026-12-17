"""Exercise the bundled Pennsylvania map on a fresh, offline installation."""

import time


def run(ui):
    ui.offline()
    ui.tap("open_map")

    # POSA copies and verifies the bundled map before showing the consent dialog.
    # Match MapTrackingTest's allowance for the initial 271 MB copy on slow emulators.
    deadline = time.monotonic() + 180
    while not ui.has("Continue without location"):
        ui.require(not ui.has("Couldn’t open the offline map. Check available storage and reopen Map."),
                   "POSA could not open the bundled Pennsylvania map")
        ui.require(time.monotonic() < deadline, "Map did not offer location consent within 180 s")
        time.sleep(0.5)
    ui.capture("map-consent")
    ui.tap("Continue without location")

    title = ui.find("map_heading")["text"]
    ui.require(title == "Pennsylvania map", f"Unexpected map title: {title}")
    status = ui.find("location_status")["text"]
    ui.require(status == "Tap My location to allow access and see your position.",
               f"Unexpected location state: {status}")
    ui.find("Zoom in")
    ui.capture("map-open")
    ui.tap("Zoom in")
    # Mapsforge draws tiles asynchronously. Check street detail and the scale
    # visually in the two captures, as neither is in the accessibility tree.
    time.sleep(2)
    ui.find("Zoom out")
    ui.capture("map-zoom")
    ui.offline()
    ui.tap("back")
    ui.find("open_field_kit")
    return {"title": title, "location_status": status, "zoom_in_taps": 1}
