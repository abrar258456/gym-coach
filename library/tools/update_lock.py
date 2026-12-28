"""Rewrite library/exercises.lock.json from the current library/exercises.json.

Usage: python -I library/tools/update_lock.py [library/exercises.json]
The lock records libraryVersion, the sha256 of the exact file bytes and every released id.
Refuses (exit 1) if a previously released id is missing or the version was not bumped after a change.
"""
import hashlib
import json
import os
import sys


def main(argv):
    lib_path = argv[1] if len(argv) > 1 else os.path.join(os.path.dirname(__file__), "..", "exercises.json")
    lock_path = os.path.join(os.path.dirname(os.path.abspath(lib_path)), "exercises.lock.json")
    with open(lib_path, "rb") as f:
        raw = f.read()
    library = json.loads(raw.decode("utf-8"))
    version = library["libraryVersion"]
    sha = hashlib.sha256(raw).hexdigest()
    ids = sorted(e["id"] for e in library["exercises"])

    if os.path.exists(lock_path):
        with open(lock_path, encoding="utf-8") as f:
            old = json.load(f)
        missing = sorted(set(old["releasedIds"]) - set(ids))
        if missing:
            print("Released ids must never be removed or renamed: " + ", ".join(missing))
            return 1
        if sha != old["sha256"] and version <= old["libraryVersion"]:
            print("Content changed: bump libraryVersion above %d first." % old["libraryVersion"])
            return 1

    lock = {"libraryVersion": version, "sha256": sha, "releasedIds": ids}
    with open(lock_path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(lock, indent=2) + "\n")
    print("Wrote %s (libraryVersion %d, %d ids)" % (lock_path, version, len(ids)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
