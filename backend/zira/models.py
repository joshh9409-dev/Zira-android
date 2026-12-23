from __future__ import annotations
from dataclasses import dataclass, asdict
from enum import Enum
from typing import Any
import json, time, uuid

class TaskStatus(str, Enum):
    QUEUED = "queued"
    RUNNING = "running"
    REVIEW = "review"
    TESTING = "testing"
    READY = "ready_for_approval"
    BLOCKED = "blocked"
    FAILED = "failed"

@dataclass
class Task:
    title: str
    objective: str
    project: str = "default"
    id: str = ""
    status: str = TaskStatus.QUEUED.value
    created_at: float = 0.0
    updated_at: float = 0.0
    attempts: int = 0
    max_attempts: int = 3
    result: str = ""
    review: str = ""
    test_report: str = ""
    approved: bool = False

    def __post_init__(self):
        if not self.id: self.id = uuid.uuid4().hex
        now = time.time()
        if not self.created_at: self.created_at = now
        if not self.updated_at: self.updated_at = now

    def to_json(self) -> str:
        return json.dumps(asdict(self))
