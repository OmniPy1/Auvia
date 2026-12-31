"""Independent local regression cases for the exact-source promotion gate."""
import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location("promotion", Path(__file__).with_name("check-promotion.py"))
gate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate)

REPO = "OmniPy1/Auvia"
SHA = "a" * 40
REF = "refs/heads/feature/auvia-0.14"


def run(**overrides):
    return dict(id=7, run_attempt=1, head_sha=SHA, status="completed", conclusion="success",
                event="push", head_branch="draft/auvia-0.22-ci-dedup",
                head_repository={"full_name": REPO}, **{}) | overrides


def job(skipped=None):
    return {"name": "candidate", "status": "completed", "conclusion": "success",
            "steps": [{"name": name, "status": "completed",
                       "conclusion": "skipped" if name == skipped else "success"}
                      for name in gate.REQUIRED_STEPS]}


def artifact(**overrides):
    return dict(name="Auvia-candidate", expired=False, size_in_bytes=100,
                digest="sha256:" + "b" * 64) | overrides


def responses(*, row=None, candidate=None, item=None):
    def fetch(path):
        if "/workflows/" in path:
            return {"workflow_runs": [row if row is not None else run()]}
        if "/jobs?" in path:
            return {"jobs": [candidate if candidate is not None else job()]}
        if "/artifacts?" in path:
            return {"artifacts": [item if item is not None else artifact()]}
        raise AssertionError(path)
    return fetch


class PromotionGateTest(unittest.TestCase):
    def check(self, fetch, event="push", ref=REF):
        return gate.decide(event, ref, REPO, SHA, "100", fetch)

    def test_exact_verified_promotion_reuses(self):
        self.assertEqual(self.check(responses()), 7)

    def test_manual_dispatch_always_full(self):
        self.assertIsNone(self.check(responses(), event="workflow_dispatch"))

    def test_draft_and_dev_always_full(self):
        for ref in ["refs/heads/draft/auvia-0.23", "refs/heads/dev/models"]:
            self.assertIsNone(self.check(responses(), ref=ref))

    def test_wrong_sha_fork_and_non_draft_rejected(self):
        for row in [run(head_sha="c"*40), run(head_repository={"full_name": "other/Auvia"}),
                    run(head_branch="main"), run(id=100), run(conclusion="failure"),
                    run(status="in_progress"), run(event="workflow_dispatch")]:
            self.assertIsNone(self.check(responses(row=row)))

    def test_skipped_visual_or_android_never_reused(self):
        for step in ["Exercise the installed application", "Verify visual flow on a fresh emulator",
                     "Count executed test cases"]:
            self.assertIsNone(self.check(responses(candidate=job(skipped=step))))

    def test_no_candidate_artifact_or_digest_rejected(self):
        for item in [artifact(expired=True), artifact(name="Auvia-development-not-release"),
                     artifact(size_in_bytes=0), artifact(digest=None)]:
            self.assertIsNone(self.check(responses(item=item)))

    def test_api_errors_fail_safe(self):
        def failure(_):
            raise OSError("offline")
        self.assertIsNone(self.check(failure))

    def test_skipped_candidate_job_rejected(self):
        self.assertIsNone(self.check(responses(candidate=job() | {"conclusion": "skipped"})))


if __name__ == "__main__":
    unittest.main()
