import json
import pathlib
import tempfile
import unittest
import zipfile
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
from ascii_package import inspect, relative, tree_hash, write_package


class PackageTests(unittest.TestCase):
    def test_roundtrip(self):
        with tempfile.TemporaryDirectory() as d:
            root = pathlib.Path(d)
            source = root / "project"
            source.mkdir()
            (source / "main.lua").write_text("print('hello')", encoding="utf-8")
            output = root / "game.agame"
            write_package(source, output, "agame", "game-1", "1.0")
            manifest = inspect(output)
            self.assertEqual(manifest["schema"], 2)
            self.assertEqual(manifest["files"][0]["path"], "main.lua")

    def test_reject_paths(self):
        for name in ("../escape", "/absolute", "a\\b", "a//b", "a/./b"):
            with self.subTest(name=name), self.assertRaises(ValueError):
                relative(name)

    def test_reject_tampering(self):
        with tempfile.TemporaryDirectory() as d:
            root = pathlib.Path(d)
            source = root / "src"
            source.mkdir()
            (source / "main.lua").write_text("x=1")
            original, corrupt = root / "a.zip", root / "b.zip"
            write_package(source, original, "agame", "test", "1")
            with zipfile.ZipFile(original) as a, zipfile.ZipFile(corrupt, "w") as b:
                for name in a.namelist():
                    b.writestr(name, b"x=2" if name == "payload/main.lua" else a.read(name))
            with self.assertRaises(ValueError):
                inspect(corrupt)


if __name__ == "__main__":
    unittest.main()
