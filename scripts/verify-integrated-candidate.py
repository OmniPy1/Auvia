#!/usr/bin/env python3
"""Dispatch one full candidate run, bind its evidence to exact HEAD, retrieve plain APK.

This gate is for automated candidate verification. It never signs a durable owner
installation, creates a tag, publishes a release, or substitutes for live
service, migration, and owner acceptance.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import time

REPO = "OmniPy1/Auvia"
BRANCH = "integration/auvia-1.0-final"
WORKFLOW = "android.yml"
ARTIFACT = "Auvia-installable"
STEPS = (
    "Check JVM tests and compile instrumentation before building native binaries",
    "Lint",
    "Verify and assemble private release",
    "Check signature, application ID and release flags",
    "Exercise the installed application",
    "Verify visual flow on a fresh emulator",
    "Count executed test cases",
    "Checksum verified candidate deliverables",
    "Assemble personal package without signing credentials",
    "Verify Personal package with a disposable emulator-only signer",
    "Install and reopen Personal on a clean emulator",
    "Verify plain APK for download",
)
MINIMA = {
    "core/build/test-results": 17,
    "app/build/test-results": 385,
    "app/build/outputs/androidTest-results": 63,
}


def run(*args):
    return subprocess.check_output(args, text=True).strip()


def api(path):
    return json.loads(run("gh", "api", f"repos/{REPO}/{path}"))


def fail(message):
    raise SystemExit(message)


def verify_jobs(jobs):
    candidates = [job for job in jobs if job.get("name") == "candidate"]
    if len(candidates) != 1 or candidates[0].get("conclusion") != "success":
        fail("No successful candidate job.")
    steps = {step["name"]: step for step in candidates[0].get("steps", [])}
    if any(sum(s["name"] == name for s in candidates[0].get("steps", [])) != 1 for name in STEPS):
        fail("Missing or ambiguous verification step.")
    for name in STEPS:
        if steps.get(name, {}).get("conclusion") != "success":
            fail(f"Missing or unsuccessful required step: {name}")


def verify_evidence(folder, sha, run_id):
    apk = folder / "Auvia-candidate.apk"
    parts = (folder / "Auvia-apk.sha256").read_text().split()
    if len(parts) != 2 or parts[1] != apk.name or not re.fullmatch(r"[0-9a-f]{64}", parts[0]):
        fail("Invalid APK checksum record.")
    with apk.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    if digest != parts[0]:
        fail("APK SHA-256 does not match candidate evidence.")
    with apk.open("rb") as stream:
        if stream.read(4) != b"PK\x03\x04":
            fail("Expected ordinary APK ZIP bytes, not an encrypted payload.")
    build = (folder / "Auvia-build.txt").read_text().splitlines()
    for key, expected in (("sourceCommit", sha), ("workflowRun", str(run_id))):
        if [line for line in build if line.startswith(key + "=")] != [f"{key}={expected}"]:
            fail(f"Build {key} differs from the verified run.")
    if not any(re.fullmatch(r"package=dev\.auvia\.candidate[0-9]+", line) for line in build):
        fail("Not an isolated test candidate.")
    suites = json.loads((folder / "Auvia-tests.json").read_text())
    for name, floor in MINIMA.items():
        results = suites.get(name, {})
        if (type(results.get("executed")) is not int or results["executed"] < floor
                or results.get("failed") != 0 or results.get("skipped") != 0):
            fail(f"Incomplete test evidence: {name}: {results}")
    print(f"Verified {apk}: {digest}")
    print("Executed tests:", sum(suites[name]["executed"] for name in MINIMA))
    print("CI only: live service and owner signing acceptance remain separate.")


def verify_personal(owner, candidate, sha, run_id):
    names = {"owner-unsigned.apk", "owner-build.txt", "Auvia-tests.json"}
    for line in (owner / "HANDOFF-SHA256SUMS").read_text().splitlines():
        parts = line.split()
        if len(parts) != 2 or parts[1] not in names:
            fail("Unexpected or duplicate handoff file.")
        name = parts[1]
        names.remove(name)
        path = owner / name
        if path.is_symlink() or not path.is_file():
            fail("Invalid handoff path.")
        with path.open("rb") as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != parts[0]:
                fail("Personal package checksum mismatch.")
    if names:
        fail("Missing handoff checksums.")
    if (owner / "Auvia-tests.json").read_bytes() != (candidate / "Auvia-tests.json").read_bytes():
        fail("Personal test record differs from the verified candidate.")
    lines = (owner / "owner-build.txt").read_text().splitlines()
    meta = dict(line.split("=", 1) for line in lines)
    if (len(lines) != 5 or set(meta) != {"sourceCommit", "workflowRun", "package", "versionName", "versionCode"}
            or meta["sourceCommit"] != sha or meta["workflowRun"] != str(run_id)
            or meta["package"] != "dev.auvia.personal"
            or not re.fullmatch(r"[0-9]+[.][0-9]+[.][0-9]+", meta["versionName"])
            or not re.fullmatch(r"[1-9][0-9]*", meta["versionCode"])):
        fail("Unexpected Personal identity or revision.")
    other = (candidate / "Auvia-build.txt").read_text().splitlines()
    for key in ("versionName", "versionCode"):
        if [x for x in other if x.startswith(key + "=")] != [key + "=" + meta[key]]:
            fail("Personal and test versions differ.")
    with (owner / "owner-unsigned.apk").open("rb") as stream:
        if stream.read(4) != bytes.fromhex("504b0304"):
            fail("Invalid Personal package.")
    return meta


def recent_runs(sha):
    data = api(f"actions/workflows/{WORKFLOW}/runs?branch={BRANCH}&event=workflow_dispatch&head_sha={sha}&per_page=100")
    return [item for item in data["workflow_runs"] if item.get("head_sha") == sha
            and item.get("head_branch") == BRANCH and item.get("event") == "workflow_dispatch"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--run-id", type=int, help="Reuse an exact already-dispatched run instead of starting another.")
    parser.add_argument("--output", type=Path, default=Path("../auvia-verified-candidate"))
    args = parser.parse_args()

    if run("git", "branch", "--show-current") != BRANCH:
        fail(f"Check out {BRANCH} first.")
    if run("git", "status", "--porcelain"):
        fail("Commit all integration changes and start from a clean checkout.")
    sha = run("git", "rev-parse", "HEAD")
    if api(f"git/ref/heads/{BRANCH}")["object"]["sha"] != sha:
        fail("Push the complete integration commit first; local and remote HEAD differ.")
    if args.output.exists():
        fail("Choose a new output folder to avoid stale artifacts.")
    run_id = args.run_id
    if run_id is None:
        before = {item["id"] for item in recent_runs(sha)}
        subprocess.run(["gh", "workflow", "run", WORKFLOW, "--repo", REPO, "--ref", BRANCH,
                        "-f", "stable=false", "-f", "publish=false"], check=True)
        for _ in range(60):
            found = [item["id"] for item in recent_runs(sha) if item["id"] not in before]
            if len(found) > 1:
                fail("Multiple matching dispatches. Use --run-id with the intended run.")
            if found:
                run_id = found[0]
                break
            time.sleep(5)
        if run_id is None:
            fail("Run not visible yet. Inspect Actions; reuse --run-id rather than dispatching again.")
    info = api(f"actions/runs/{run_id}")
    if (info.get("head_sha") != sha or info.get("head_branch") != BRANCH
            or info.get("event") != "workflow_dispatch" or info.get("path") != ".github/workflows/android.yml"):
        fail("Run does not match the exact integration source and full verification workflow.")
    print(f"https://github.com/{REPO}/actions/runs/{run_id}", flush=True)
    subprocess.run(["gh", "run", "watch", str(run_id), "--repo", REPO, "--exit-status"], check=True)
    info = api(f"actions/runs/{run_id}")
    if info.get("status") != "completed" or info.get("conclusion") != "success":
        fail("Full workflow did not succeed.")
    verify_jobs(api(f"actions/runs/{run_id}/jobs?per_page=100")["jobs"])
    if api(f"git/ref/heads/{BRANCH}")["object"]["sha"] != sha:
        fail("Integration HEAD changed during verification. Do not use a stale APK.")
    subprocess.run(["gh", "run", "download", str(run_id), "--repo", REPO, "--name", ARTIFACT,
                    "--dir", str(args.output)], check=True)
    verify_evidence(args.output, sha, run_id)
    personal = args.output / "personal"
    subprocess.run(["gh", "run", "download", str(run_id), "--repo", REPO,
                    "--name", "Personal-unsigned-check", "--dir", str(personal)], check=True)
    verify_personal(personal / "owner-handoff", args.output, sha, run_id)
    if api(f"git/ref/heads/{BRANCH}")["object"]["sha"] != sha:
        fail("Integration HEAD changed during download. Reverify the final source.")


if __name__ == "__main__":
    main()
