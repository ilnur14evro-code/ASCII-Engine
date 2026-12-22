import tempfile
import unittest
import zipfile
from pathlib import Path
from ascii_package import inspect


class SignatureLimit(unittest.TestCase):
    def test_large_signature(self):
        with tempfile.TemporaryDirectory() as root:
            path = Path(root) / "game.agame"
            with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
                z.writestr("package.json", '{"schema":1,"api":1,"type":"agame","id":"demo","files":[]}')
                z.writestr("signature.bin", bytes(65537))
            with self.assertRaisesRegex(ValueError, "Signature too large"):
                inspect(path)


if __name__ == "__main__":
    unittest.main()
