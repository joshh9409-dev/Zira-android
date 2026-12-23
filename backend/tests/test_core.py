import asyncio, tempfile, unittest
from pathlib import Path
from zira.db import ProjectDB
from zira.models import TaskStatus
from zira.orchestrator import Zira
from zira.runner import SafeTestRunner

class FakeProvider:
    def __init__(self, response): self.response=response; self.calls=0
    async def complete(self, system, prompt):
        self.calls += 1
        return self.response

class CoreTests(unittest.IsolatedAsyncioTestCase):
    async def test_task_persistence_and_events(self):
        with tempfile.TemporaryDirectory() as td:
            db=ProjectDB(Path(td)/"z.sqlite")
            z=Zira(db,FakeProvider("plan"),FakeProvider("APPROVE"))
            t=z.create_task("Improve cache","Make cache robust","cache")
            self.assertEqual(db.get_task(t.id).title,"Improve cache")
            self.assertEqual(db.events(t.id)[0]["event"],"created")

    async def test_review_then_ready_requires_human_approval(self):
        with tempfile.TemporaryDirectory() as td:
            db=ProjectDB(Path(td)/"z.sqlite")
            z=Zira(db,FakeProvider("implementation proposal"),FakeProvider("APPROVE"))
            t=z.create_task("Task","Objective")
            out=await z.execute(t.id)
            self.assertEqual(out.status,TaskStatus.READY.value)
            self.assertFalse(out.approved)
            z.approve_release(t.id)
            self.assertTrue(db.get_task(t.id).approved)

    async def test_review_rejection_retries_and_fails(self):
        with tempfile.TemporaryDirectory() as td:
            db=ProjectDB(Path(td)/"z.sqlite")
            z=Zira(db,FakeProvider("proposal"),FakeProvider("REJECT"),max_attempts=2)
            t=z.create_task("Task","Objective")
            out=await z.execute(t.id)
            self.assertEqual(out.status,TaskStatus.FAILED.value)
            self.assertEqual(out.attempts,2)

    async def test_router_fallback(self):
        class Broken:
            async def complete(self,s,p): raise RuntimeError("offline")
        from zira.providers import ProviderRouter
        r=ProviderRouter(Broken(),FakeProvider("fallback"))
        self.assertEqual(await r.complete("s","p"),"fallback")

    async def test_test_runner_only_runs_unittest_discovery(self):
        with tempfile.TemporaryDirectory() as td:
            (Path(td)/"tests").mkdir()
            (Path(td)/"tests"/"test_ok.py").write_text("import unittest\nclass T(unittest.TestCase):\n def test_ok(self): self.assertTrue(True)\n")
            r=SafeTestRunner(td)
            report=await r.run_tests()
            self.assertTrue(report["passed"])

if __name__ == "__main__": unittest.main()
