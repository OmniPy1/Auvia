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
        for name in gate.STEPS:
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

    def test_personal_requires_same_commit_version_and_bytes(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            self.fixture(folder)
            owner = folder / "owner"
            owner.mkdir()
            (owner / "owner-unsigned.apk").write_bytes(bytes.fromhex("504b0304"))
            (owner / "Auvia-tests.json").write_bytes((folder / "Auvia-tests.json").read_bytes())
            candidate = folder / "Auvia-build.txt"
            candidate.write_text(candidate.read_text() + "versionName=0.27.0\nversionCode=58\n")
            (owner / "owner-build.txt").write_text(candidate.read_text().replace("candidate261", "personal"))
            manifest = owner / "HANDOFF-SHA256SUMS"
            manifest.write_text("".join(hashlib.sha256(p.read_bytes()).hexdigest() + "  " + p.name + "\n"
                                        for p in owner.iterdir()))
            def check():
                gate.verify_personal(owner, folder, "a" * 40, 42)
            check()
            with self.assertRaises(SystemExit):
                gate.verify_personal(owner, folder, "b" * 40, 42)
            original = candidate.read_text()
            candidate.write_text(original.replace("58", "59"))
            with self.assertRaises(SystemExit):
                check()
            candidate.write_text(original)
            (owner / "owner-unsigned.apk").write_bytes(b"changed")
            with self.assertRaises(SystemExit):
                check()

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


class FinalReleaseTests(unittest.TestCase):
    def test_private_review_requires_complete_bound_receipts(self):
        import runpy
        release = runpy.run_path(str(Path(__file__).with_name("final-release.py")))
        audit = release["audit"]
        required = audit["required"]()
        self.assertEqual(len(required), len(set(required)))
        self.assertEqual(126, len(required))
        sha = "a" * 40
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            proof = folder / "example"
            proof.write_text("synthetic test receipt")
            records = [dict(id=k, commit=sha, status="verified complete", reviewer="test",
                            observed="example", test="test", implementation="test", receipt="example",
                            workflow="https://github.com/OmniPy1/Auvia/actions/runs/42",
                            unsignedSha256="b"*64, receiptSha256=release["digest"](proof)) for k in required]
            def review(rows, run="42"):
                release["review"](rows, sha, run, folder, "b"*64)
            review(records)
            with self.assertRaises(SystemExit):
                review(records[1:])
            with self.assertRaises(SystemExit):
                review(records, "43")
            records[0]["unsignedSha256"] = "f"*64
            with self.assertRaises(SystemExit):
                review(records)
            records[0]["unsignedSha256"] = "b"*64
            proof.write_text("altered")
            with self.assertRaises(SystemExit):
                review(records)
    def test_public_workflow_cannot_sign_stable(self):
        import runpy
        lock = runpy.run_path(str(Path(__file__).resolve().parents[1] / ".github/check-final-release.py"))
        self.assertFalse(lock["can_sign"]("versionName=1.0.0"))
        self.assertTrue(lock["can_sign"]("versionName=0.27.0"))


if __name__ == "__main__":
    unittest.main()
