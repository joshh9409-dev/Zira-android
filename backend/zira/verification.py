from __future__ import annotations
from dataclasses import asdict, dataclass
from pathlib import Path
import json, sqlite3, time, uuid

CHECKS = {
    "customer_problem": "Customer problem confirmed through direct interviews or observed behaviour",
    "demand": "Evidence of willingness to pay, paid pilot, preorder or equivalent commitment",
    "engineering": "Prototype tested against written performance requirements",
    "safety": "Relevant safety risks assessed and mitigations documented",
    "costs": "Supplier-backed unit cost and realistic margin estimate",
    "ip": "Initial IP and freedom-to-operate review completed",
    "manufacturing": "Credible manufacturing route and supplier feasibility checked",
}

@dataclass
class VerificationCheck:
    key: str
    status: str
    evidence: str
    source: str = ""

class VerificationEngine:
    """Deterministic readiness gate. It does not treat model confidence as proof."""
    def __init__(self, db_path: str = "data/zira.sqlite3"):
        self.path = str(db_path)
        Path(self.path).parent.mkdir(parents=True, exist_ok=True)
        with self._connect() as db:
            db.execute("""CREATE TABLE IF NOT EXISTS verification_checks (
                id TEXT PRIMARY KEY, project_id TEXT NOT NULL, key TEXT NOT NULL,
                status TEXT NOT NULL, evidence TEXT NOT NULL, source TEXT NOT NULL,
                created_at REAL NOT NULL
            )""")
            db.execute("CREATE INDEX IF NOT EXISTS idx_verification_project ON verification_checks(project_id, key, created_at)")

    def _connect(self):
        db=sqlite3.connect(self.path, timeout=10)
        db.execute("PRAGMA busy_timeout=10000")
        return db

    def record(self, project_id: str, key: str, status: str, evidence: str, source: str = "") -> dict:
        if key not in CHECKS:
            raise ValueError(f"Unknown verification check: {key}")
        if status not in {"not_started", "in_progress", "passed", "failed", "not_applicable"}:
            raise ValueError("Invalid verification status")
        if status in {"passed", "failed"} and not evidence.strip():
            raise ValueError("Passed or failed checks require recorded evidence")
        item={"id":uuid.uuid4().hex,"project_id":project_id,"key":key,
              "status":status,"evidence":evidence.strip(),"source":source.strip(),
              "created_at":time.time()}
        with self._connect() as db:
            db.execute("INSERT INTO verification_checks VALUES(?,?,?,?,?,?,?)",
                (item["id"],item["project_id"],item["key"],item["status"],
                 item["evidence"],item["source"],item["created_at"]))
        return item

    def report(self, project_id: str) -> dict:
        with self._connect() as db:
            rows=db.execute("""SELECT key,status,evidence,source,created_at FROM verification_checks
                WHERE project_id=? ORDER BY created_at DESC""",(project_id,)).fetchall()
        latest={}
        for key,status,evidence,source,created in rows:
            if key not in latest:
                latest[key]={"key":key,"status":status,"evidence":evidence,
                             "source":source,"created_at":created}
        items=[]
        for key,description in CHECKS.items():
            item=latest.get(key,{"key":key,"status":"not_started","evidence":"","source":""})
            items.append({**item,"description":description})
        required=[x for x in items if x["status"] not in {"passed","not_applicable"}]
        failed=[x for x in items if x["status"]=="failed"]
        passed=sum(x["status"]=="passed" for x in items)
        if failed:
            readiness="blocked"
        elif not required:
            readiness="ready_for_human_release_review"
        elif passed >= 3:
            readiness="validation_in_progress"
        else:
            readiness="early_stage"
        return {"project_id":project_id,"readiness":readiness,
                "passed":passed,"total":len(items),"missing_or_unverified":required,
                "failed":failed,"checks":items,
                "rule":"AI opinions do not count as verification. Every passed check requires recorded evidence."}
