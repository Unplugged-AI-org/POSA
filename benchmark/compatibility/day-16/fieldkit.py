"""Save and reopen a two-task checklist on a fresh, offline POSA install."""

TRIP = "Pittsburgh overnight"
TASKS = ("Read trail signs at dusk", "Set up camp")


def _check(ui, label):
    ui.offline()
    trip = ui.find("kit_trip_name")["text"]
    counts = ui.find("kit_counts")["text"]
    ui.require(trip == TRIP, f"{label}: unexpected trip {trip!r}")
    ui.require(counts == "2 unfinished tasks · 1 missing item", f"{label}: {counts!r}")
    ui.capture(label)

    # The summary would still count one missing item if only one link survived.
    gear = ui.find("Headlamp · Missing")["text"]
    rows = [
        node["text"] for node in ui.nodes()
        if node["class"] == "android.widget.CheckBox" or node["text"] == "Uses Headlamp"
    ]
    expected = [text for task in TASKS for text in (task, "Uses Headlamp")]
    ui.require(rows == expected, f"{label}: expected both tasks and links, saw {rows!r}")
    return {"trip": trip, "summary": counts, "gear": gear, "links": rows.count("Uses Headlamp")}


def run(ui):
    """Start in Ask, then verify the same trip after a cold restart."""
    ui.offline()
    ui.tap("open_field_kit")
    ui.tap("kit_new_trip")
    ui.fill("Trip name", TRIP)
    ui.tap("Save")

    ui.tap("kit_add_gear")
    ui.fill("Gear name", "Headlamp")
    ui.tap("Mark as missing")
    ui.tap("Save")
    for task in TASKS:
        ui.tap("kit_add_task")
        ui.fill("Task name", task)
        ui.tap("Headlamp")
        ui.tap("Save")

    saved = _check(ui, "fieldkit-saved")
    ui.restart()
    ui.tap("open_field_kit")
    reopened = _check(ui, "fieldkit-reopened")
    ui.require(reopened == saved, f"Checklist changed after restart: {saved!r} -> {reopened!r}")
    return reopened
