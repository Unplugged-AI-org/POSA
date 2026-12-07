CREATE TABLE trips (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL CHECK (length(trim(name)) > 0),
    note TEXT NOT NULL DEFAULT ''
);

CREATE TABLE tasks (
    id INTEGER PRIMARY KEY,
    trip_id INTEGER NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    name TEXT NOT NULL CHECK (length(trim(name)) > 0),
    complete INTEGER NOT NULL DEFAULT 0 CHECK (complete IN (0, 1)),
    UNIQUE (trip_id, id)
);

CREATE TABLE gear (
    id INTEGER PRIMARY KEY,
    trip_id INTEGER NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    name TEXT NOT NULL CHECK (length(trim(name)) > 0),
    missing INTEGER NOT NULL CHECK (missing IN (0, 1)),
    UNIQUE (trip_id, id)
);

CREATE TABLE task_gear (
    trip_id INTEGER NOT NULL,
    task_id INTEGER NOT NULL,
    gear_id INTEGER NOT NULL,
    PRIMARY KEY (task_id, gear_id),
    FOREIGN KEY (trip_id, task_id) REFERENCES tasks(trip_id, id) ON DELETE CASCADE,
    FOREIGN KEY (trip_id, gear_id) REFERENCES gear(trip_id, id) ON DELETE CASCADE
);

CREATE VIEW trip_counts AS
SELECT trips.id AS trip_id,
       (SELECT count(*) FROM tasks
        WHERE tasks.trip_id = trips.id AND tasks.complete = 0) AS unfinished_tasks,
       (SELECT count(DISTINCT gear.id)
        FROM tasks
        JOIN task_gear ON task_gear.task_id = tasks.id
        JOIN gear ON gear.id = task_gear.gear_id
        WHERE tasks.trip_id = trips.id AND tasks.complete = 0 AND gear.missing = 1) AS missing_gear
FROM trips;
