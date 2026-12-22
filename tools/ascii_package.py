"""Shared ASCII Engine package formats v1 and v2 helpers."""
import hashlib
import json
import pathlib
import re
import subprocess
import tempfile
import zipfile

MAX_FILE = 256 * 1024**2
MAX_TOTAL = 1024**3
TYPES = {"agame", "apatch", "aproject", "asave", "amod", "apack"}


def relative(name):
    if not isinstance(name, str) or not name or "\\" in name or "\0" in name:
        raise ValueError("Invalid path")
    p = pathlib.PurePosixPath(name)
    if p.is_absolute() or any(x in ("", ".", "..") for x in name.split("/")):
        raise ValueError("Unsafe path: " + name)
    return name


def project_id(value):
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9._-]{0,95}", value):
        raise ValueError("Invalid ID")
    return value


def digest(data):
    return hashlib.sha256(data).hexdigest()


def files(root):
    root = pathlib.Path(root).resolve()
    result = {}
    for p in root.rglob("*"):
        if p.is_symlink():
            raise ValueError("Symlinks are forbidden: " + str(p))
        if p.is_file():
            name = relative(p.relative_to(root).as_posix())
            if p.stat().st_size > MAX_FILE:
                raise ValueError("File too large: " + name)
            result[name] = p
    if sum(p.stat().st_size for p in result.values()) > MAX_TOTAL or len(result) > 19999:
        raise ValueError("Project too large")
    return result


def tree_hash(index):
    # Java String ordering uses UTF-16 code units.
    names = sorted(index, key=lambda x: x.encode("utf-16-be"))
    return digest("".join(n + "\t" + index[n] + "\n" for n in names).encode())


def sign(raw, key):
    return subprocess.run(["openssl", "dgst", "-sha256", "-sign", str(key)], input=raw,
                          stdout=subprocess.PIPE, check=True).stdout


def write_package(source, output, kind, ident, version, extra=None, key=None, key_id=None):
    if kind not in TYPES:
        raise ValueError("Unknown type")
    root = pathlib.Path(source).resolve(strict=True)
    target = pathlib.Path(output)
    if not root.is_dir() or target.is_symlink() or ".." in target.parts and not target.parent.exists():
        raise ValueError("Invalid source or output path")
    destination = target.resolve()
    if root == destination or root in destination.parents:
        raise ValueError("Export outside the project directory")
    entries = files(source)
    index = []
    for name in sorted(entries):
        p = entries[name]
        data = p.read_bytes()
        index.append({"path": name, "size": len(data), "sha256": digest(data)})
    manifest = {"schema": 2, "format": "ascii-engine", "api": 1, "type": kind, "id": project_id(ident),
                "version": version, "files": index}
    if extra is not None:
        manifest["extra"] = extra
    if key:
        manifest["keyId"] = project_id(key_id or "")
    raw = json.dumps(manifest, ensure_ascii=False, separators=(",", ":")).encode()
    output = pathlib.Path(output)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=output.parent, delete=False) as tmp:
        temp = pathlib.Path(tmp.name)
    try:
        with zipfile.ZipFile(temp, "w", compression=zipfile.ZIP_DEFLATED) as z:
            z.writestr("package.json", raw)
            if key:
                z.writestr("signature.bin", sign(raw, key))
            for row in index:
                z.write(entries[row["path"]], "payload/" + row["path"])
        temp.replace(output)
    finally:
        temp.unlink(missing_ok=True)


def inspect(path, public_key=None):
    with zipfile.ZipFile(path) as z:
        names = [e.filename for e in z.infolist()]
        if len(names) != len(set(names)) or len(names) > 20000:
            raise ValueError("Duplicate or too many entries")
        for name in names:
            relative(name)
        if sum(e.file_size for e in z.infolist()) > MAX_TOTAL:
            raise ValueError("Package too large")
        if z.getinfo("package.json").file_size > 1024**2:
            raise ValueError("Manifest too large")
        raw = z.read("package.json")
        m = json.loads(raw)
        if (m["schema"] not in (1, 2) or (m["schema"] == 2 and m.get("format") != "ascii-engine")
                or m["api"] != 1 or m["type"] not in TYPES):
            raise ValueError("Unsupported package")
        project_id(m["id"])
        expected = {"package.json"}
        if "signature.bin" in names:
            if z.getinfo("signature.bin").file_size > 65536:
                raise ValueError("Signature too large")
            expected.add("signature.bin")
            if public_key:
                with tempfile.NamedTemporaryFile() as sig:
                    sig.write(z.read("signature.bin")); sig.flush()
                    subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(public_key),
                                    "-signature", sig.name], input=raw, check=True,
                                   stdout=subprocess.PIPE)
        elif public_key:
            raise ValueError("Signature required")
        for row in m["files"]:
            name = "payload/" + relative(row["path"])
            if name in expected:
                raise ValueError("Duplicate manifest entry")
            expected.add(name)
            entry = z.getinfo(name)
            if entry.file_size != row["size"] or entry.file_size > MAX_FILE:
                raise ValueError("Invalid size: " + name)
            if digest(z.read(name)) != row["sha256"]:
                raise ValueError("Invalid hash: " + name)
        if expected != set(names):
            raise ValueError("Unexpected entries")
        return m
