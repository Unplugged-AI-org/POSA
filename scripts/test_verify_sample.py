from contextlib import redirect_stdout
from hashlib import sha256
from io import StringIO
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

from verify_sample import check_field_guide, check_package


class FieldGuideInventoryTest(unittest.TestCase):
    card = {"id": "camp", "title": "Camp checklist", "body": "Pack a map.", "summary": "camp maps"}

    def test_checks_card_count_and_unique_ids(self):
        check_field_guide([self.card], {"card_count": 1})
        with self.assertRaisesRegex(ValueError, "count differs"):
            check_field_guide([self.card], {"card_count": 2})
        with self.assertRaisesRegex(ValueError, "duplicate"):
            check_field_guide([self.card, self.card], {"card_count": 2})

    def test_rejects_credit_or_review_fields_in_cards(self):
        for field in ("credit", "reviewStatus"):
            with self.subTest(field=field), self.assertRaisesRegex(ValueError, "unexpected per-card"):
                check_field_guide([{**self.card, field: "test"}], {"card_count": 1})


class VerifyPackageTest(unittest.TestCase):
    card = b"a synthetic sample"
    expected = {"card.txt": {"bytes": len(card), "sha256": sha256(card).hexdigest()}}
    packages = {
        ".apk": ("assets/", ("AndroidManifest.xml", "classes.dex", "classes2.dex")),
        ".aab": ("base/assets/", ("BundleConfig.pb", "base/manifest/AndroidManifest.xml", "base/dex/classes.dex")),
    }

    def verify(self, suffix, entries, libraries=None, theme=None):
        with TemporaryDirectory() as temp:
            path = Path(temp) / ("test" + suffix)
            with ZipFile(path, "w") as archive:
                for name, data in entries.items():
                    archive.writestr(name, data)
            with redirect_stdout(StringIO()):
                check_package(path, self.expected, libraries, theme)

    def entries(self, suffix):
        prefix, metadata = self.packages[suffix]
        return {**dict.fromkeys(metadata, b"metadata"), prefix + "card.txt": self.card}

    def test_accepts_an_exact_sample_in_both_formats(self):
        for suffix in self.packages:
            with self.subTest(suffix=suffix):
                self.verify(suffix, self.entries(suffix))

    def test_rejects_missing_extra_or_altered_assets(self):
        for suffix, (prefix, _) in self.packages.items():
            for change in ("missing", "extra", "altered"):
                with self.subTest(suffix=suffix, change=change):
                    entries = self.entries(suffix)
                    if change == "missing":
                        del entries[prefix + "card.txt"]
                    elif change == "extra":
                        entries[prefix + "extra.txt"] = b"extra"
                    else:
                        entries[prefix + "card.txt"] = b"x" * len(self.card)
                    with self.assertRaisesRegex(ValueError, "inventory mismatch|SHA-256 mismatch"):
                        self.verify(suffix, entries)

    def test_rejects_payloads_outside_the_bundle_sample(self):
        for name in ("feature/dex/classes.dex", "assets/extra.txt", "base/root/assets/extra.txt",
                     "base/res/raw/model.onnx", "base/res/raw/extra.map",
                     "base/lib/arm64-v8a/library.so", "base/root/other.dex"):
            with self.subTest(name=name), self.assertRaisesRegex(ValueError, "unexpected"):
                self.verify(".aab", {**self.entries(".aab"), name: b"extra"})

    def test_rejects_mislabeled_packages(self):
        for suffix, other_suffix in ((".apk", ".aab"), (".aab", ".apk")):
            with self.subTest(suffix=suffix), self.assertRaisesRegex(ValueError, "missing"):
                self.verify(suffix, self.entries(other_suffix))

    def test_requires_exact_pinned_runtime_libraries(self):
        lib = "arm64-v8a/libonnxruntime.so"
        pinned = {lib: {"bytes": len(self.card), "sha256": sha256(self.card).hexdigest()}}
        for suffix, directory in ((".apk", "lib/"), (".aab", "base/lib/")):
            with self.subTest(suffix=suffix):
                sample = self.entries(suffix)
                self.verify(suffix, {**sample, directory + lib: self.card}, pinned)
                with self.assertRaisesRegex(ValueError, "missing runtime"):
                    self.verify(suffix, sample, pinned)
                with self.assertRaisesRegex(ValueError, "SHA-256 mismatch"):
                    self.verify(suffix, {**sample, directory + lib: b"different"}, pinned)

    def test_requires_exact_theme_paths_and_contents(self):
        name = "mapsforge/default.xml"
        xml = b"<rendertheme/>"
        line = f"{sha256(xml).hexdigest()}  {name}\n"
        theme = {"file_count": 1, "inventory_sha256": sha256(line.encode()).hexdigest()}
        for suffix, prefix in ((".apk", "assets/"), (".aab", "base/root/assets/"), (".aab", "base/assets/")):
            with self.subTest(suffix=suffix, prefix=prefix):
                sample = self.entries(suffix)
                good = {**sample, prefix + name: xml}
                self.verify(suffix, good, theme=theme)
                for wrong in (sample, {**good, prefix + "symbols/extra.svg": xml}):
                    with self.assertRaisesRegex(ValueError, "theme file count"):
                        self.verify(suffix, wrong, theme=theme)
                for wrong in ({**good, prefix + name: b"altered"}, {**sample, prefix + "mapsforge/fake.xml": xml}):
                    with self.assertRaisesRegex(ValueError, "theme inventory SHA-256"):
                        self.verify(suffix, wrong, theme=theme)
        with self.assertRaisesRegex(ValueError, "duplicate theme asset"):
            self.verify(".aab", {**self.entries(".aab"), "base/assets/" + name: xml,
                                 "base/root/assets/" + name: xml}, theme=theme)
