import argparse
import json
from pathlib import Path
from ascii_package import relative, write_package


def main():
    p = argparse.ArgumentParser()
    p.add_argument("project", type=Path)
    p.add_argument("output", type=Path)
    p.add_argument("--type", choices=["agame", "aproject", "amod", "apack"], default="agame")
    p.add_argument("--key")
    p.add_argument("--key-id")
    a = p.parse_args()
    m = json.loads((a.project / "manifest.json").read_text(encoding="utf-8"))
    if (m["schema"] not in (1, 2) or (m["schema"] == 2 and m.get("format") != "ascii-engine-project")
            or m["api"] != 1 or not (a.project / relative(m["entry"])).is_file()):
        raise ValueError("Invalid project manifest")
    write_package(a.project, a.output, a.type, m["id"], m["version"], key=a.key, key_id=a.key_id)


if __name__ == "__main__":
    main()
