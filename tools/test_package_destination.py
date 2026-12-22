import unittest
import tempfile
import zipfile
from pathlib import Path
from ascii_package import write_package


class DestinationTest(unittest.TestCase):
    def test_export(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "game"
            root.mkdir()
            entry = root / "main.lua"
            entry.write_bytes(b"return 1")
            for dest in (entry, root / "export/game.agame", root / "../game/game.agame"):
                with self.assertRaisesRegex(ValueError, "outside"):
                    write_package(root, dest, "agame", "demo", 1)
            self.assertEqual(entry.read_bytes(), b"return 1")
            self.assertFalse((root / "export").exists())
            dest = Path(tmp) / "demo.agame"
            write_package(root, dest, "agame", "demo", 1)
            with zipfile.ZipFile(dest) as package:
                self.assertEqual(package.read("payload/main.lua"), b"return 1")


if __name__ == "__main__":
    unittest.main()
