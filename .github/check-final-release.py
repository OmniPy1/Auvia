#!/usr/bin/env python3
"""Temporary fail-closed stable release lock; no 1.x+ signing or publication yet."""
import re
import sys
from pathlib import Path


def can_sign(metadata: str) -> bool:
    versions = [line.removeprefix("versionName=") for line in metadata.splitlines()
                if line.startswith("versionName=")]
    # Require exactly one canonical pre-1.0 semantic version.
    return len(versions) == 1 and re.fullmatch(r"0\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)", versions[0]) is not None


def self_test():
    for version in ("0.25.0", "0.26.0", "0.0.1"):
        assert can_sign("package=dev.auvia.personal\nversionName=" + version + "\nversionCode=57")
    for metadata in ("", "versionName=1.0.0", "versionName=2.0.0", "versionName=0.26.0\nversionName=1.0.0",
                     "versionName=0.26.0-beta", "versionName=00.26.0", "versionName=0.026.0",
                     "versionName=0.26.0\nversionName=0.26.0", "versionName=0.26.0 "):
        assert not can_sign(metadata), metadata
    print("Stable release lock tests passed")


def main():
    if sys.argv[1:] == ["--self-test"]:
        self_test()
        return
    if len(sys.argv) != 2 or not can_sign(Path(sys.argv[1]).read_text(encoding="utf-8")):
        sys.exit("Stable 1.x+ signing/publication is blocked until the complete release evidence gate and owner acceptance are implemented.")


if __name__ == "__main__":
    main()
