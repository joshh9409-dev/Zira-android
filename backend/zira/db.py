from __future__ import annotations
import sqlite3, json, time
from pathlib import Path
from .models import Task

class ProjectDB:
    def __init__(self, path: str = "data/zira.sqlite3"):
        self.path = str(path)
        Path(self.path).parent.mkdir(parents=True, exist_ok=True)
        with self.connect() as db:
            db.execute("PRAGMA journal_mode=WAL")
            db.execute("CREATE TABLE IF NOT EXISTS tasks (id TEXT PRIMARY KEY, project TEXT NOT NULL, status TEXT NOT NULL, payload TEXT NOT NULL, updated_at REAL NOT NULL)")
            db.execute("CREATE INDEX IF NOT EXISTS idx_tasks_project_status ON tasks(project,status)")
            db.execute("CREATE TABLE IF NOT EXISTS events (id INTEGER PRIMARY KEY AUTOINCREMENT, task_id TEXT, event TEXT NOT NULL, detail TEXT NOT NULL, created_at REAL NOT NULL)")
            db.execute("CREATE TABLE IF NOT EXISTS project_notes (project TEXT NOT NULL, note_key TEXT NOT NULL, note_value TEXT NOT NULL, updated_at REAL NOT NULL, PRIMARY KEY(project,note_key))")

    def connect(self):
        db = sqlite3.connect(self.path, timeout=10)
        db.execute("PRAGMA busy_timeout=10000")
        return db

    def save_task(self, task: Task):
        task.updated_at = time.time()
        with self.connect() as db:
            db.execute("INSERT INTO tasks(id,project,status,payload,updated_at) VALUES(?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET status=excluded.status,payload=excluded.payload,updated_at=excluded.updated_at",
                       (task.id, task.project, task.status, task.to_json(), task.updated_at))

    def get_task(self, task_id: str):
        with self.connect() as db:
            row = db.execute("SELECT payload FROM tasks WHERE id=?", (task_id,)).fetchone()
        return Task(**json.loads(row[0])) if row else None

    def list_tasks(self, project: str | None = None):
        with self.connect() as db:
            if project:
                rows = db.execute("SELECT payload FROM tasks WHERE project=? ORDER BY updated_at DESC", (project,)).fetchall()
            else:
                rows = db.execute("SELECT payload FROM tasks ORDER BY updated_at DESC").fetchall()
        return [Task(**json.loads(r[0])) for r in rows]

    def event(self, task_id: str | None, event: str, detail: str = ""):
        with self.connect() as db:
            db.execute("INSERT INTO events(task_id,event,detail,created_at) VALUES(?,?,?,?)", (task_id,event,detail,time.time()))

    def events(self, task_id: str | None = None):
        with self.connect() as db:
            rows = db.execute("SELECT task_id,event,detail,created_at FROM events WHERE (? IS NULL OR task_id=?) ORDER BY id", (task_id,task_id)).fetchall()
        return [dict(task_id=r[0],event=r[1],detail=r[2],created_at=r[3]) for r in rows]

    def set_note(self, project: str, key: str, value: str):
        with self.connect() as db:
            db.execute("INSERT INTO project_notes VALUES(?,?,?,?) ON CONFLICT(project,note_key) DO UPDATE SET note_value=excluded.note_value,updated_at=excluded.updated_at", (project,key,value,time.time()))

    def notes(self, project: str):
        with self.connect() as db:
            rows = db.execute("SELECT note_key,note_value FROM project_notes WHERE project=?", (project,)).fetchall()
        return dict(rows)
