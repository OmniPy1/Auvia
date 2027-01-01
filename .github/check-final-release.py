#!/usr/bin/env python3
"""CI cannot sign stable builds. Local 1.0 requires verified receipts and owner approval."""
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


def reviewed_local(metadata, apk, registry, run, sha):
    import json, os, runpy, tempfile, subprocess
    if os.environ.get("CI") or os.environ.get("GITHUB_ACTIONS") or not sys.stdin.isatty():
        sys.exit("Interactive owner workstation required.")
    if (not re.fullmatch(r"[1-9][0-9]*", run) or not re.fullmatch("[0-9a-f]{40}", sha)
            or not re.fullmatch(r"package=dev[.]auvia[.]personal\nversionName=1[.]0[.]0\nversionCode=[1-9][0-9]*\n?", metadata)
            or int(metadata.split("versionCode=")[1]) <= 58):
        sys.exit("Unexpected final release identity.")
    code = runpy.run_path(str(Path(__file__).resolve().parents[1] / "scripts/final-release.py"))
    gate = code["gate"]
    require = code["require"]
    info = gate["api"]("actions/runs/" + run)
    require(info.get("head_sha") == sha and info.get("head_branch") == gate["BRANCH"]
            and info.get("event") == "workflow_dispatch" and info.get("conclusion") == "success"
            and info.get("path") == ".github/workflows/android.yml", "Unverified workflow.")
    gate["verify_jobs"](gate["api"]("actions/runs/" + run + "/jobs?per_page=100")["jobs"])
    require(gate["run"]("git", "rev-parse", "HEAD") == sha
            and gate["api"]("git/ref/heads/" + gate["BRANCH"])["object"]["sha"] == sha,
            "Stale integration revision.")
    fingerprint = code["digest"](apk)
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(["gh", "run", "download", run, "--repo", gate["REPO"], "--dir", tmp,
                        "--name", "Personal-unsigned-check"], check=True)
        owner = Path(tmp) / "owner-handoff"
        require(code["digest"](owner / "owner-unsigned.apk") == fingerprint,
                "APK does not match the independently downloaded workflow artifact.")
        require((owner / "owner-build.txt").read_text().splitlines() == metadata.splitlines() +
                ["sourceCommit=" + sha, "workflowRun=" + run], "Personal artifact identity mismatch.")
    code["review"](json.loads(registry.read_text()), sha, run, registry.parent, fingerprint)
    require(input("After checking the receipts, enter the approved commit SHA to sign: ").strip() == sha,
            "Approval missing.")


def main():
    if len(sys.argv) == 7 and sys.argv[1] == "--reviewed-local":
        reviewed_local(Path(sys.argv[2]).read_text(), Path(sys.argv[3]), Path(sys.argv[4]).resolve(),
                       sys.argv[5], sys.argv[6])
        return
    if sys.argv[1:] == ["--self-test"]:
        self_test()
        return
    if len(sys.argv) != 2 or not can_sign(Path(sys.argv[1]).read_text(encoding="utf-8")):
        sys.exit("Stable 1.x+ signing/publication is blocked until the complete release evidence gate and owner acceptance are implemented.")


if __name__ == "__main__":
    main()
