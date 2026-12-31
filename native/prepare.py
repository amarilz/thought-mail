"""Fetch only the pinned TinyASR source and the Italian model."""
import gzip
import hashlib
import json
from pathlib import Path
import subprocess
import sys

revision = "c2e03f26442ab2e4b9e14c3919a85eede2f86d84"
root = Path(sys.argv[1]) / revision
root.mkdir(parents=True, exist_ok=True)

def fetch(url):
    return subprocess.check_output(["curl", "-fsSL", "--retry", "3", url])

if not (root / "ready-lid").exists():
    tree = json.loads(fetch(f"https://api.github.com/repos/dkaraush/tinyasr/git/trees/{revision}?recursive=1"))
    files = {"Cargo.toml", "README.md", "LICENSE", "include/tinyasr.h", "include/tinylid.h", "models/tinylid.bin.gz",
             "models/en-es-it-pt.tzf.gz", "models/silero_vad.onnx.gz"}
    for entry in tree["tree"]:
        name = entry["path"]
        if entry["type"] != "blob" or not (name in files or name.startswith("src/")):
            continue
        path = root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        if not path.exists():
            path.write_bytes(fetch(f"https://raw.githubusercontent.com/dkaraush/tinyasr/{revision}/{name}"))
        data = path.read_bytes()
        digest = hashlib.sha1(f"blob {len(data)}\0".encode() + data).hexdigest()
        if digest != entry["sha"]:
            path.unlink()
            raise ValueError(name)
        if name.endswith(".gz"):
            path.with_suffix("").write_bytes(gzip.decompress(data))
    (root / "ready-lid").touch()
print(root)
