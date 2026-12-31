#!/usr/bin/env python3
"""Reuse only a successful, same-commit full candidate result on a promotion push.

No artifact is downloaded or executed. Missing/expired evidence or API errors
always fall back to full verification. Manual signing/publishing never reuses.
"""
import json
import os
import re
import subprocess
from pathlib import Path
from urllib.parse import urlencode

PROMOTION_REFS = {
    "refs/heads/main",
    "refs/heads/fix/direct-provider-chat",
    "refs/heads/feature/auvia-0.14",
}
REQUIRED_STEPS = {
    "Prepare pinned inference engine and test weights",
    "Check JVM tests and compile instrumentation before building native binaries",
    "Lint",
    "Verify and assemble private release",
    "Check signature, application ID and release flags",
    "Exercise the installed application",
    "Verify visual flow on a fresh emulator",
    "Count executed test cases",
    "Checksum verified candidate deliverables",
    "Assemble personal package without signing credentials",
}
SHA = re.compile(r"[0-9a-f]{40}")
DIGEST = re.compile(r"sha256:[0-9a-f]{64}")
REPO = re.compile(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")


def is_promotion(event, ref):
    return event == "push" and ref in PROMOTION_REFS


def valid_run(run, repo, sha, current_id):
    return (
        type(run.get("id")) is int
        and run["id"] > 0
        and str(run["id"]) != current_id
        and type(run.get("run_attempt")) is int
        and run["run_attempt"] > 0
        and run.get("head_sha") == sha
        and run.get("status") == "completed"
        and run.get("conclusion") == "success"
        and run.get("event") == "push"
        and str(run.get("head_branch") or "").startswith("draft/auvia-")
        and (run.get("head_repository") or {}).get("full_name", "").lower() == repo.lower()
    )


def full_candidate(jobs):
    for job in jobs:
        if job.get("name") != "candidate" or job.get("status") != "completed" or job.get("conclusion") != "success":
            continue
        passed = {s.get("name") for s in job.get("steps", [])
                  if s.get("status") == "completed" and s.get("conclusion") == "success"}
        if REQUIRED_STEPS <= passed:
            return True
    return False


def live_artifact(artifacts):
    return any(
        item.get("name") == "Auvia-candidate"
        and item.get("expired") is False
        and type(item.get("size_in_bytes")) is int
        and item["size_in_bytes"] > 0
        and bool(DIGEST.fullmatch(str(item.get("digest") or "")))
        for item in artifacts
    )


def lookup_prior(repo, sha, current_id, fetch):
    if not REPO.fullmatch(repo) or not SHA.fullmatch(sha) or not current_id.isdigit():
        return None
    base = f"repos/{repo}/actions"
    query = urlencode({"head_sha": sha, "event": "push", "status": "success", "per_page": 30})
    data = fetch(f"{base}/workflows/android.yml/runs?{query}")
    for run in data.get("workflow_runs", []):
        if not valid_run(run, repo, sha, current_id):
            continue
        rid, attempt = run["id"], run["run_attempt"]
        jobs = fetch(f"{base}/runs/{rid}/attempts/{attempt}/jobs?per_page=100").get("jobs", [])
        if not full_candidate(jobs):
            continue
        artifacts = fetch(f"{base}/runs/{rid}/artifacts?per_page=100").get("artifacts", [])
        if live_artifact(artifacts):
            return rid
    return None


def gh_fetch(endpoint):
    completed = subprocess.run(
        ["gh", "api", "--method", "GET", endpoint],
        check=True, capture_output=True, text=True, timeout=25,
    )
    return json.loads(completed.stdout)


def decide(event, ref, repo, sha, current_id, fetch):
    if not is_promotion(event, ref):
        return None
    try:
        return lookup_prior(repo, sha, current_id, fetch)
    except (OSError, ValueError, TypeError, KeyError, AttributeError, subprocess.SubprocessError):
        return None


def main():
    repo, sha = os.environ["GITHUB_REPOSITORY"], os.environ["GITHUB_SHA"]
    previous = decide(os.environ["GITHUB_EVENT_NAME"], os.environ["GITHUB_REF"], repo, sha,
                      os.environ["GITHUB_RUN_ID"], gh_fetch)
    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as out:
        out.write(f"reused={'true' if previous else 'false'}\n")
        if previous:
            out.write(f"source_run={previous}\n")
    message = (
        f"Exact-source promotion: reused full candidate evidence from "
        f"[run {previous}](https://github.com/{repo}/actions/runs/{previous}).\n"
        if previous else "Full candidate verification required. No reusable exact-source evidence found.\n"
    )
    print(message)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a", encoding="utf-8") as summary:
            summary.write(message)


if __name__ == "__main__":
    main()
