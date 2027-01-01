"""One local Auvia Personal release command, with no publish operation."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import runpy
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
audit = runpy.run_path(str(ROOT / "scripts/audit-release.py"))
gate = runpy.run_path(str(ROOT / "scripts/verify-integrated-candidate.py"))


def require(ok, why):
    if not ok:
        raise SystemExit(why)


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def review(records, sha, run, folder, apk_hash):
    pending = audit["audit"](records, sha)
    require(not pending, f"{len(pending)} requirements still open: " + ", ".join(pending))
    url = f"https://github.com/OmniPy1/Auvia/actions/runs/{run}"
    for row in records:
        require(row["workflow"] == url and row.get("unsignedSha256") == apk_hash,
                "Review belongs to another build: " + row["id"])
        receipt = (folder / row["receipt"]).resolve()
        require(receipt.is_relative_to(folder.resolve()) and receipt.is_file() and receipt.stat().st_size
                and digest(receipt) == row.get("receiptSha256"), "Missing or changed receipt: " + row["id"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--review", type=Path, default=Path("../auvia-review"))
    parser.add_argument("--output", type=Path, default=Path("../Auvia-Personal-1.0.0"))
    parser.add_argument("--run-id", type=int)
    parser.add_argument("--audit-only", action="store_true")
    args = parser.parse_args()
    folder, dest = args.review.resolve(), args.output.resolve()
    os.chdir(ROOT)
    os.umask(0o077)
    require(not folder.is_relative_to(ROOT) and not dest.is_relative_to(ROOT), "Keep review data and output outside Git.")
    sha = gate["run"]("git", "rev-parse", "HEAD")
    registry = folder / "evidence.json"
    if args.audit_only:
        pending = audit["audit"](json.loads(registry.read_text()) if registry.exists() else [], sha)
        print(json.dumps(pending, indent=2))
        raise SystemExit(int(bool(pending)))
    require(sys.stdin.isatty() and not os.getenv("CI") and not os.getenv("GITHUB_ACTIONS"),
            "Use the owner workstation for permanent signing.")
    require(not dest.exists() and not dest.is_symlink(), "Refusing to replace an existing release.")
    gradle = (ROOT / "app/build.gradle.kts").read_text()
    require(re.findall(r'^\s*versionName = "([^"]+)"', gradle, re.M) == ["1.0.0"]
            and int(re.search(r"^\s*versionCode = (\d+)", gradle, re.M)[1]) > 58,
            "Source is not a new 1.0.0 release. No APK generated.")
    require(folder.is_dir(), "Missing private review directory.")
    require(os.environ.get("ANDROID_HOME") and shutil.which("gh"), "Android SDK and GitHub CLI required.")
    with tempfile.TemporaryDirectory() as tmp:
        build = Path(tmp) / "verified"
        cmd = [sys.executable, "scripts/verify-integrated-candidate.py", "--output", str(build)]
        if args.run_id:
            cmd += ["--run-id", str(args.run_id)]
        subprocess.run(cmd, check=True)
        owner = build / "personal/owner-handoff"
        run = dict(line.split("=", 1) for line in (owner/"owner-build.txt").read_text().splitlines())["workflowRun"]
        meta = gate["verify_personal"](owner, build, sha, run)
        require(meta["versionName"] == "1.0.0", "Incorrect version.")
        apk = owner / "owner-unsigned.apk"
        fingerprint = digest(apk)
        print("Review commit", sha, "run", run, "unsigned SHA-256", fingerprint, flush=True)
        print("Complete the independent review for this build before confirming. No private files go to GitHub.")
        if not args.run_id:
            input("Press Enter when the evidence register and receipts are ready for verification. ")
        review(json.loads(registry.read_text()), sha, run, folder, fingerprint)
        require(gate["run"]("git", "rev-parse", "HEAD") == sha and not gate["run"]("git", "status", "--porcelain")
                and gate["api"]("git/ref/heads/" + gate["BRANCH"])["object"]["sha"] == sha,
                "Checkout or integration HEAD changed during review.")
        require(digest(apk) == fingerprint, "Reviewed APK changed.")
        subprocess.run(["bash", "scripts/sign-personal-local.sh", str(dest), str(apk), fingerprint,
                        str(registry), run, sha], check=True)


if __name__ == "__main__":
    main()
