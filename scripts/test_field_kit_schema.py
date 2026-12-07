import sqlite3
from pathlib import Path
import unittest


SCHEMA = Path(__file__).resolve().parents[1] / "app/src/main/res/raw/field_kit_v1.sql"


class FieldKitSchemaTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        self.db.execute("PRAGMA foreign_keys = ON")
        self.db.executescript(SCHEMA.read_text())
        self.db.executescript("""
            INSERT INTO trips(id, name) VALUES (1, 'Camp'), (2, 'Cabin');
            INSERT INTO tasks(id, trip_id, name, complete) VALUES
                (1, 1, 'Check tire pressure', 1),
                (2, 1, 'Pack car after dark', 0),
                (3, 1, 'Walk to campsite', 0),
                (4, 2, 'Unload car', 0);
            INSERT INTO gear(id, trip_id, name, missing) VALUES
                (1, 1, 'Headlamp', 1), (2, 1, 'Pressure gauge', 1), (3, 2, 'Lantern', 1);
            INSERT INTO task_gear(trip_id, task_id, gear_id) VALUES
                (1, 2, 1), (1, 3, 1), (1, 1, 2), (2, 4, 3);
        """)

    def counts(self, trip_id):
        return self.db.execute(
            "SELECT unfinished_tasks, missing_gear FROM trip_counts WHERE trip_id = ?", (trip_id,)
        ).fetchone()

    def test_shared_gear_counts_once_across_unfinished_tasks_in_one_trip(self):
        self.assertEqual(self.counts(1), (2, 1))
        self.db.execute("UPDATE gear SET missing = 0 WHERE id = 1")
        self.assertEqual(self.counts(1), (2, 0))
        self.assertEqual(self.counts(2), (1, 1))

    def test_completion_excludes_gear_only_after_the_last_unfinished_link(self):
        self.db.execute("UPDATE tasks SET complete = 1 WHERE id = 2")
        self.assertEqual(self.counts(1), (1, 1))
        self.db.execute("UPDATE tasks SET complete = 1 WHERE id = 3")
        self.assertEqual(self.counts(1), (0, 0))

    def test_task_and_gear_from_different_trips_cannot_be_linked(self):
        with self.assertRaises(sqlite3.IntegrityError):
            self.db.execute("INSERT INTO task_gear(trip_id, task_id, gear_id) VALUES (1, 2, 3)")
