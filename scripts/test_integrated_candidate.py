#!/usr/bin/env python3
"""Offline tests of the single-run verification and download evidence gates."""
import hashlib
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location("candidate_gate", Path(__file__).with_name("verify-integrated-candidate.py"))
gate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate)


class IntegratedGateTest(unittest.TestCase):
    def test_required_steps_must_execute(self):
        job = {"name": "candidate", "conclusion": "success",
               "steps": [{"name": name, "conclusion": "success"} for name in gate.STEPS]}
        gate.verify_jobs([job])
        for name in ("Exercise the installed application", "Verify visual flow on a fresh emulator"):
            step = next(step for step in job["steps"] if step["name"] == name)
            step["conclusion"] = "skipped"
            with self.assertRaises(SystemExit):
                gate.verify_jobs([job])
            step["conclusion"] = "success"
        with self.assertRaises(SystemExit):
            gate.verify_jobs([])

    def fixture(self, folder):
        # Synthetic bytes only: this tests evidence checks, not an APK signature.
        apk = b"PK\x03\x04test-only"
        (folder / "Auvia-candidate.apk").write_bytes(apk)
        (folder / "Auvia-apk.sha256").write_text(hashlib.sha256(apk).hexdigest() + "  Auvia-candidate.apk\n")
        (folder / "Auvia-build.txt").write_text("package=dev.auvia.candidate261\nsourceCommit=" + "a" * 40 + "\nworkflowRun=42\n")
        (folder / "Auvia-tests.json").write_text(json.dumps({
            name: {"executed": floor, "skipped": 0, "failed": 0} for name, floor in gate.MINIMA.items()
        }))

    def test_exact_plain_candidate(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            self.fixture(folder)
            gate.verify_evidence(folder, "a" * 40, 42)
            for sha, run_id in (("b" * 40, 42), ("a" * 40, 43)):
                with self.assertRaises(SystemExit):
                    gate.verify_evidence(folder, sha, run_id)
            (folder / "Auvia-candidate.apk").write_bytes(b"corrupt")
            with self.assertRaises(SystemExit):
                gate.verify_evidence(folder, "a" * 40, 42)

    def test_reject_partial_suites_and_encrypted_payload(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            self.fixture(folder)
            path = folder / "Auvia-tests.json"
            data = json.loads(path.read_text())
            data["app/build/outputs/androidTest-results"]["skipped"] = 1
            path.write_text(json.dumps(data))
            with self.assertRaises(SystemExit):
                gate.verify_evidence(folder, "a" * 40, 42)
            self.fixture(folder)
            apk = b"encrypted test payload"
            (folder / "Auvia-candidate.apk").write_bytes(apk)
            (folder / "Auvia-apk.sha256").write_text(hashlib.sha256(apk).hexdigest() + "  Auvia-candidate.apk\n")
            with self.assertRaises(SystemExit):
                gate.verify_evidence(folder, "a" * 40, 42)


if __name__ == "__main__":
    unittest.main()
