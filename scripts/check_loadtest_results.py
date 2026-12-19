"""Reject k6 setup data and authentication fields in published benchmark results."""

import argparse
import json
import os
import subprocess
import re
from pathlib import Path


root = Path(__file__).resolve().parents[1]
# Historical summaries also include these three non-authentication k6 sections.
allowed = {"metrics", "options", "root_group", "state"}
private_field = re.compile(
    r"setup_data|sessions?|session[_-]?ids?|(?:set-)?cookies?|authorization|"
    r"(?:x-)?csrf(?:[_-]?token)?|(?:access[_-]?)?token|password",
    re.IGNORECASE,
)


def check_fields(fields):
    if any(private_field.fullmatch(key) for key in fields):
        raise ValueError("authentication or setup field")
    return fields


def summaries(staged):
    folder = root / "docs/verification"
    if staged:
        # Read the index, including partially staged files and renames from other folders.
        def git(*args):
            return subprocess.check_output(["git", *args], cwd=root)

        paths = git("diff", "--cached", "--no-renames", "--name-only", "-z",
                    "--diff-filter=AMT", "--", "docs/verification/")
        for name in paths.split(b"\0"):
            if name.lower().endswith(b".json"):
                rel = os.fsdecode(name)
                yield Path(rel), git("cat-file", "blob", ":" + rel)
    else:
        for path in sorted(folder.rglob("*")):
            if path.is_file() and path.suffix.lower() == ".json":
                yield path.relative_to(root), path.read_bytes()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--staged", action="store_true",
                        help="Check added or modified JSON files in the Git index.")
    args = parser.parse_args()
    checked = 0
    for path, raw in summaries(args.staged):
        try:
            data = json.loads(raw.decode("utf-8"), object_hook=check_fields)
            if not path.name.startswith("list_") and not (isinstance(data, dict) and "metrics" in data):
                continue
            if not isinstance(data, dict) or not isinstance(data.get("metrics"), dict):
                raise ValueError("missing k6 metrics")
            if data.keys() - allowed:
                raise ValueError("unexpected k6 summary structure")
            checked += 1
        except ValueError:
            # Never print the JSON or a field value to CI logs.
            raise SystemExit(f"{path}: invalid or sensitive k6 summary") from None
    print(f"Checked {checked} k6 summaries")


if __name__ == "__main__":
    main()
