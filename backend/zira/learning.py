from __future__ import annotations
import json, re, sqlite3, time, uuid
from pathlib import Path
from collections import Counter

def _tokens(value: str) -> set[str]:
    return {t for t in re.findall(r"[a-z0-9]+", value.lower()) if len(t) > 2}

class LearningMemory:
    """Transparent, persistent experience memory. Stores explicit feedback and outcomes;
    retrieves relevant lessons without silently changing model weights or source code."""
    def __init__(self, db_path: str = "data/zira.sqlite3"):
        self.path = str(db_path)
        Path(self.path).parent.mkdir(parents=True, exist_ok=True)
        with self._connect() as db:
            db.execute("""CREATE TABLE IF NOT EXISTS lessons (
                id TEXT PRIMARY KEY, project TEXT NOT NULL, category TEXT NOT NULL,
                tags TEXT NOT NULL, lesson TEXT NOT NULL, outcome TEXT NOT NULL,
                rating INTEGER, source TEXT NOT NULL, created_at REAL NOT NULL
            )""")
            db.execute("CREATE INDEX IF NOT EXISTS idx_lessons_project ON lessons(project, created_at)")

    def _connect(self):
        db = sqlite3.connect(self.path, timeout=10)
        db.execute("PRAGMA busy_timeout=10000")
        return db

    def record(self, lesson: str, *, project: str = "NEXORON", category: str = "general",
               tags: list[str] | None = None, outcome: str = "", rating: int | None = None,
               source: str = "user_feedback") -> dict:
        if not lesson.strip():
            raise ValueError("Lesson cannot be empty")
        if rating is not None and not 1 <= rating <= 5:
            raise ValueError("Rating must be between 1 and 5")
        item = {"id": uuid.uuid4().hex, "project": project, "category": category,
                "tags": sorted(set(tags or [])), "lesson": lesson.strip(),
                "outcome": outcome.strip(), "rating": rating, "source": source,
                "created_at": time.time()}
        with self._connect() as db:
            db.execute("INSERT INTO lessons VALUES(?,?,?,?,?,?,?,?,?)",
                (item["id"], item["project"], item["category"], json.dumps(item["tags"]),
                 item["lesson"], item["outcome"], item["rating"], item["source"], item["created_at"]))
        return item

    def retrieve(self, query: str, *, project: str = "NEXORON", limit: int = 8) -> list[dict]:
        q = _tokens(query)
        with self._connect() as db:
            rows = db.execute("""SELECT id,category,tags,lesson,outcome,rating,source,created_at
                FROM lessons WHERE project=? ORDER BY created_at DESC""", (project,)).fetchall()
        scored = []
        for row in rows:
            tags = json.loads(row[2])
            words = _tokens(" ".join([row[1], *tags, row[3], row[4]]))
            overlap = len(q & words)
            if overlap:
                scored.append((overlap, row[7], {
                    "id": row[0], "category": row[1], "tags": tags, "lesson": row[3],
                    "outcome": row[4], "rating": row[5], "source": row[6],
                    "created_at": row[7], "relevance": overlap
                }))
        scored.sort(key=lambda x: (x[0], x[1]), reverse=True)
        return [x[2] for x in scored[:max(0, limit)]]

    def summary(self, project: str = "NEXORON") -> dict:
        with self._connect() as db:
            rows = db.execute("SELECT category,rating FROM lessons WHERE project=?", (project,)).fetchall()
        counts = Counter(r[0] for r in rows)
        ratings = [r[1] for r in rows if r[1] is not None]
        return {"total_lessons": len(rows), "by_category": dict(counts),
                "average_rating": round(sum(ratings)/len(ratings), 2) if ratings else None}
