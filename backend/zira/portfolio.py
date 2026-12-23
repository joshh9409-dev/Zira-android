from __future__ import annotations
import json, sqlite3, time, uuid
from pathlib import Path
from dataclasses import asdict
from .product_studio import ProductBrief, ProductReview

class ProductPortfolio:
    """Persistent product-idea pipeline with explicit evidence and approval gates."""
    def __init__(self, db_path: str = "data/zira.sqlite3"):
        self.path = str(db_path)
        Path(self.path).parent.mkdir(parents=True, exist_ok=True)
        with self._connect() as db:
            db.execute("""CREATE TABLE IF NOT EXISTS products (
                id TEXT PRIMARY KEY, name TEXT NOT NULL, status TEXT NOT NULL,
                payload TEXT NOT NULL, created_at REAL NOT NULL, updated_at REAL NOT NULL
            )""")
            db.execute("CREATE INDEX IF NOT EXISTS idx_products_status ON products(status, updated_at)")

    def _connect(self):
        db = sqlite3.connect(self.path, timeout=10)
        db.execute("PRAGMA busy_timeout=10000")
        return db

    def add(self, brief: ProductBrief) -> dict:
        now = time.time()
        item = {"id": uuid.uuid4().hex, "brief": asdict(brief),
                "status": "idea", "review": None, "decision": None,
                "created_at": now, "updated_at": now}
        self._save(item)
        return item

    def _save(self, item: dict):
        item["updated_at"] = time.time()
        with self._connect() as db:
            db.execute("""INSERT INTO products(id,name,status,payload,created_at,updated_at)
                VALUES(?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET
                name=excluded.name,status=excluded.status,payload=excluded.payload,
                updated_at=excluded.updated_at""",
                (item["id"], item["brief"]["name"], item["status"],
                 json.dumps(item), item["created_at"], item["updated_at"]))

    def get(self, product_id: str) -> dict | None:
        with self._connect() as db:
            row = db.execute("SELECT payload FROM products WHERE id=?", (product_id,)).fetchone()
        return json.loads(row[0]) if row else None

    def list(self, status: str | None = None) -> list[dict]:
        with self._connect() as db:
            if status:
                rows = db.execute("SELECT payload FROM products WHERE status=? ORDER BY updated_at DESC", (status,)).fetchall()
            else:
                rows = db.execute("SELECT payload FROM products ORDER BY updated_at DESC").fetchall()
        return [json.loads(row[0]) for row in rows]

    def attach_review(self, product_id: str, review: ProductReview) -> dict:
        item = self.get(product_id)
        if item is None:
            raise KeyError(product_id)
        item["review"] = {
            "inventor_concept": review.inventor_concept,
            "independent_challenge": review.independent_challenge,
            "commercial_assessment": review.commercial_assessment,
            "zira_decision_brief": review.zira_decision_brief,
            "evidence_status": review.evidence_status,
        }
        item["status"] = "reviewed"
        self._save(item)
        return item

    def set_decision(self, product_id: str, decision: str, rationale: str) -> dict:
        allowed = {"prototype", "validate_market", "hold", "reject"}
        if decision not in allowed:
            raise ValueError(f"Decision must be one of: {', '.join(sorted(allowed))}")
        item = self.get(product_id)
        if item is None:
            raise KeyError(product_id)
        if item["review"] is None:
            raise ValueError("A product must be reviewed before a decision is recorded")
        item["decision"] = {"stage": decision, "rationale": rationale}
        item["status"] = decision
        self._save(item)
        return item
