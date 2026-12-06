from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from prepare_semantic_assets import obtain


class VerifiedCacheTest(unittest.TestCase):
    def test_download_reuse_and_reject_corruption(self):
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            source, candidate, cache = root / "source", root / "model-cache", root / "download-cache"
            data = b"fixture"
            source.write_bytes(data)
            entry = {"source": source.as_uri(), "sha256": sha256(data).hexdigest(), "bytes": len(data)}
            path = obtain(entry, candidate, cache, offline=False)
            source.unlink()
            self.assertEqual(obtain(entry, candidate, cache, offline=True), path)
            path.write_bytes(b"corrupt")
            with self.assertRaisesRegex(ValueError, "Offline build needs"):
                obtain(entry, candidate, cache, offline=True)
            candidate.write_bytes(data)
            self.assertEqual(obtain(entry, candidate, cache, offline=True), candidate)
