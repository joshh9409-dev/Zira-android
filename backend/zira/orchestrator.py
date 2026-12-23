from __future__ import annotations
import asyncio, json
from .db import ProjectDB
from .models import Task, TaskStatus
from .providers import ProviderRouter
from .runner import SafeTestRunner

DEV_SYSTEM = """You are the lead software developer. Propose a focused implementation.
Return a concise plan and code changes as unified diff blocks. Do not claim tests ran.
Do not request secrets or weaken security controls."""
REVIEW_SYSTEM = """You are an independent code reviewer. Find correctness, security,
reliability and test gaps. Be specific. Return APPROVE only if the evidence supports it."""

class Zira:
    def __init__(self, db: ProjectDB, developer: ProviderRouter,
                 reviewer: ProviderRouter, runner: SafeTestRunner | None = None,
                 max_attempts: int = 3):
        self.db, self.developer, self.reviewer, self.runner = db, developer, reviewer, runner
        self.max_attempts = max_attempts
        self._locks: dict[str, asyncio.Lock] = {}

    def create_task(self, title: str, objective: str, project: str = "default") -> Task:
        task = Task(title=title, objective=objective, project=project, max_attempts=self.max_attempts)
        self.db.save_task(task); self.db.event(task.id, "created", title)
        return task

    async def execute(self, task_id: str) -> Task:
        lock = self._locks.setdefault(task_id, asyncio.Lock())
        async with lock:
            task = self.db.get_task(task_id)
            if not task: raise KeyError(task_id)
            if task.status == TaskStatus.READY.value: return task
            task.status = TaskStatus.RUNNING.value; self.db.save_task(task)
            self.db.event(task.id, "development_started")
            while task.attempts < task.max_attempts:
                task.attempts += 1
                context = json.dumps({"project_notes": self.db.notes(task.project),
                                      "task": task.to_json(),
                                      "events": self.db.events(task.id)}, indent=2)
                try:
                    task.result = await self.developer.complete(DEV_SYSTEM,
                        "Develop this task. Return proposed changes and test plan.\n" + context)
                    task.status = TaskStatus.REVIEW.value; self.db.save_task(task)
                    task.review = await self.reviewer.complete(REVIEW_SYSTEM,
                        "Review this proposed implementation.\n" + task.result +
                        "\nTask objective: " + task.objective)
                    self.db.event(task.id, "review_completed", task.review[:2000])
                    approved = "APPROVE" in task.review.upper() and "DO NOT APPROVE" not in task.review.upper()
                    if not approved:
                        self.db.event(task.id, "review_rejected", task.review[:2000])
                        continue
                    task.status = TaskStatus.TESTING.value; self.db.save_task(task)
                    if self.runner:
                        report = await self.runner.run_tests()
                        task.test_report = json.dumps(report)
                        if not report["passed"]:
                            self.db.event(task.id, "tests_failed", report["stderr"][-1000:])
                            continue
                    else:
                        task.test_report = "NOT RUN: no test runner configured"
                    task.status = TaskStatus.READY.value
                    self.db.event(task.id, "release_candidate_ready", "Human approval required")
                    self.db.save_task(task)
                    return task
                except Exception as exc:
                    task.status = TaskStatus.BLOCKED.value
                    task.result = f"{type(exc).__name__}: {exc}"
                    self.db.event(task.id, "blocked", task.result)
                    self.db.save_task(task)
                    return task
            task.status = TaskStatus.FAILED.value
            self.db.event(task.id, "attempt_limit_reached")
            self.db.save_task(task)
            return task

    def approve_release(self, task_id: str) -> Task:
        task = self.db.get_task(task_id)
        if not task: raise KeyError(task_id)
        if task.status != TaskStatus.READY.value:
            raise ValueError("Only a ready release candidate can be approved")
        task.approved = True
        self.db.event(task.id, "human_approved")
        self.db.save_task(task)
        return task
