from __future__ import annotations
import json, re, sqlite3, time, uuid
from pathlib import Path
from typing import Any

class PersonalMemory:
    """Explicitly saved, user-approved memory. No automatic conversation harvesting."""
    def __init__(self, path: str):
        self.path = str(path)
        Path(self.path).parent.mkdir(parents=True, exist_ok=True)
        with self.connect() as db:
            db.execute("""CREATE TABLE IF NOT EXISTS personal_memories (
                id TEXT PRIMARY KEY, category TEXT NOT NULL, fact TEXT NOT NULL,
                tags TEXT NOT NULL DEFAULT '[]', source TEXT NOT NULL DEFAULT 'user_confirmed',
                created_at REAL NOT NULL, updated_at REAL NOT NULL)""")
            db.execute("CREATE INDEX IF NOT EXISTS idx_personal_memory_category ON personal_memories(category)")

    def connect(self):
        db = sqlite3.connect(self.path, timeout=10)
        db.execute("PRAGMA busy_timeout=10000")
        return db

    @staticmethod
    def _clean(value: str, limit: int) -> str:
        value = re.sub(r"\s+", " ", (value or "")).strip()
        if len(value) > limit:
            raise ValueError(f"Text exceeds {limit} characters")
        return value

    def save(self, fact: str, category: str = "general", tags: list[str] | None = None,
             source: str = "user_confirmed") -> dict[str, Any]:
        fact = self._clean(fact, 2000)
        category = self._clean(category, 80).lower() or "general"
        if not fact: raise ValueError("Memory fact cannot be empty")
        clean_tags = [self._clean(t, 40).lower() for t in (tags or []) if self._clean(t, 40)]
        now, mid = time.time(), str(uuid.uuid4())
        with self.connect() as db:
            db.execute("INSERT INTO personal_memories(id,category,fact,tags,source,created_at,updated_at) VALUES(?,?,?,?,?,?,?)",
                       (mid, category, fact, json.dumps(clean_tags), source, now, now))
        return self.get(mid)

    def get(self, memory_id: str):
        with self.connect() as db:
            row = db.execute("SELECT id,category,fact,tags,source,created_at,updated_at FROM personal_memories WHERE id=?", (memory_id,)).fetchone()
        return self._row(row) if row else None

    @staticmethod
    def _row(row):
        return dict(id=row[0], category=row[1], fact=row[2], tags=json.loads(row[3]),
                    source=row[4], created_at=row[5], updated_at=row[6])

    def list(self, category: str | None = None, limit: int = 100):
        with self.connect() as db:
            if category:
                rows = db.execute("SELECT id,category,fact,tags,source,created_at,updated_at FROM personal_memories WHERE category=? ORDER BY updated_at DESC LIMIT ?", (category.lower(), limit)).fetchall()
            else:
                rows = db.execute("SELECT id,category,fact,tags,source,created_at,updated_at FROM personal_memories ORDER BY updated_at DESC LIMIT ?", (limit,)).fetchall()
        return [self._row(r) for r in rows]

    def search(self, query: str, limit: int = 8):
        terms = [t.lower() for t in re.findall(r"[\w'-]{3,}", query)][:12]
        if not terms: return []
        rows = self.list(limit=500)
        scored = []
        for item in rows:
            haystack = (item['fact'] + ' ' + item['category'] + ' ' + ' '.join(item['tags'])).lower()
            score = sum(1 for term in terms if term in haystack)
            if score: scored.append((score, item['updated_at'], item))
        scored.sort(key=lambda x: (x[0], x[1]), reverse=True)
        return [x[2] for x in scored[:max(0, min(limit, 20))]]

    def delete(self, memory_id: str) -> bool:
        with self.connect() as db:
            cur = db.execute("DELETE FROM personal_memories WHERE id=?", (memory_id,))
            return cur.rowcount > 0
