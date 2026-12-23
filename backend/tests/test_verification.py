import tempfile, unittest
from pathlib import Path
from zira.verification import VerificationEngine, CHECKS

class VerificationTests(unittest.TestCase):
    def test_new_project_is_early_stage(self):
        with tempfile.TemporaryDirectory() as td:
            report=VerificationEngine(str(Path(td)/"db.sqlite")).report("bolt")
            self.assertEqual(report["readiness"],"early_stage")
            self.assertEqual(report["passed"],0)
            self.assertEqual(report["total"],7)

    def test_pass_requires_evidence(self):
        with tempfile.TemporaryDirectory() as td:
            engine=VerificationEngine(str(Path(td)/"db.sqlite"))
            with self.assertRaises(ValueError):
                engine.record("bolt","demand","passed","")

    def test_all_passed_allows_human_release_review_only(self):
        with tempfile.TemporaryDirectory() as td:
            engine=VerificationEngine(str(Path(td)/"db.sqlite"))
            for key in CHECKS:
                engine.record("bolt",key,"passed",f"Evidence for {key}","test record")
            report=engine.report("bolt")
            self.assertEqual(report["readiness"],"ready_for_human_release_review")
            self.assertEqual(report["passed"],7)

    def test_failed_check_blocks(self):
        with tempfile.TemporaryDirectory() as td:
            engine=VerificationEngine(str(Path(td)/"db.sqlite"))
            engine.record("bolt","engineering","failed","Prototype did not meet requirement")
            self.assertEqual(engine.report("bolt")["readiness"],"blocked")

    def test_latest_check_replaces_old_status_in_report(self):
        with tempfile.TemporaryDirectory() as td:
            engine=VerificationEngine(str(Path(td)/"db.sqlite"))
            engine.record("bolt","demand","in_progress","Interviews underway")
            engine.record("bolt","demand","passed","Three paid pilot commitments")
            report=engine.report("bolt")
            self.assertEqual(report["checks"][1]["status"],"passed")

if __name__ == "__main__": unittest.main()
