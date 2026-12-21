import argparse
import json
import shutil
import tempfile
from pathlib import Path
from ascii_package import digest, files, tree_hash, write_package


def main():
    p = argparse.ArgumentParser()
    p.add_argument("base", type=Path)
    p.add_argument("target", type=Path)
    p.add_argument("output", type=Path)
    p.add_argument("--key", required=True)
    p.add_argument("--key-id", required=True)
    a = p.parse_args()
    old = json.loads((a.base / "manifest.json").read_text(encoding="utf-8"))
    new = json.loads((a.target / "manifest.json").read_text(encoding="utf-8"))
    if old["id"] != new["id"]:
        raise ValueError("Project IDs differ")
    f, g = files(a.base), files(a.target)
    x = {n: digest(v.read_bytes()) for n, v in f.items()}
    y = {n: digest(v.read_bytes()) for n, v in g.items()}
    ops, consumed = [], set()
    order = lambda s: s.encode("utf-16-be")
    with tempfile.TemporaryDirectory() as temp:
        stage = Path(temp)
        for n in sorted(x, key=order):
            if n in y:
                continue
            rename = next((k for k in sorted(y, key=order)
                           if k not in x and k not in consumed and y[k] == x[n]), None)
            if rename:
                ops.append({"op": "rename", "path": n, "to": rename})
                consumed.add(rename)
            else:
                ops.append({"op": "delete", "path": n})
        for n in sorted(y, key=order):
            if n in consumed or x.get(n) == y[n]:
                continue
            if n.endswith(".lua") and n in x and max(f[n].stat().st_size, g[n].stat().st_size) <= 4 * 1024**2:
                before, after = f[n].read_bytes(), g[n].read_bytes()
                prefix = suffix = 0
                while prefix < min(len(before), len(after)) and before[prefix] == after[prefix]:
                    prefix += 1
                while suffix < min(len(before), len(after)) - prefix and before[-1-suffix] == after[-1-suffix]:
                    suffix += 1
                if prefix + suffix > 32:
                    name = "delta/" + str(len(ops))
                    dest = stage / name
                    dest.parent.mkdir(parents=True, exist_ok=True)
                    dest.write_bytes(after[prefix:len(after)-suffix])
                    ops.append({"op": "splice", "path": n, "base": x[n], "offset": prefix,
                                "remove": len(before)-prefix-suffix, "source": name})
                    continue
            name = "data/" + n
            dest = stage / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(g[n], dest)
            ops.append({"op": "put", "path": n, "source": name})
        extra = {"fromVersion": old["version"], "baseHash": tree_hash(x),
                 "targetHash": tree_hash(y), "operations": ops}
        write_package(stage, a.output, "apatch", old["id"], new["version"], extra, a.key, a.key_id)


if __name__ == "__main__":
    main()
