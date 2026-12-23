"""Provider-neutral async LLM response cache backed by SQLite."""
from __future__ import annotations

import asyncio
import hashlib
import json
import sqlite3
import time
import uuid
import random
from pathlib import Path
from contextlib import contextmanager
from typing import Any, Awaitable, Callable, Optional

Producer = Callable[[], Awaitable[str]]


def make_cache_key(*, provider: str, model: str, prompt: Any,
                   temperature: Optional[float] = None,
                   system: Optional[str] = None,
                   tools: Any = None, extra: Any = None) -> str:
    """Hash every input that can materially change a response."""
    payload = {
        "provider": provider, "model": model, "prompt": prompt,
        "temperature": temperature, "system": system,
        "tools": tools, "extra": extra,
    }
    encoded = json.dumps(payload, sort_keys=True, separators=(",", ":"),
                         ensure_ascii=False, default=str).encode("utf-8")
    return hashlib.sha256(encoded).hexdigest()


class SQLiteLLMCache:
    def __init__(self, path: str | Path, *, concurrency: int = 5,
                 busy_timeout_ms: int = 5000, default_ttl: Optional[float] = None,
                 lease_seconds: float = 120.0, poll_interval: float = 0.05):
        if concurrency < 1:
            raise ValueError("concurrency must be at least 1")
        self.path = str(path)
        self.default_ttl = default_ttl
        if lease_seconds <= 0 or poll_interval <= 0:
            raise ValueError("lease_seconds and poll_interval must be positive")
        self.lease_seconds = float(lease_seconds)
        self.poll_interval = float(poll_interval)
        self._owner = uuid.uuid4().hex
        self._sem = asyncio.Semaphore(concurrency)
        self._flights: dict[str, asyncio.Task[str]] = {}
        self._flight_lock = asyncio.Lock()
        self._stats = {"hits": 0, "misses": 0, "api_calls": 0, "writes": 0}
        self._busy_timeout_ms = busy_timeout_ms
        self._init_db()

    def _connect(self) -> sqlite3.Connection:
        db = sqlite3.connect(self.path, timeout=self._busy_timeout_ms / 1000)
        db.execute(f"PRAGMA busy_timeout={int(self._busy_timeout_ms)}")
        return db

    @contextmanager
    def _connection(self):
        db = self._connect()
        try:
            with db:
                yield db
        finally:
            db.close()

    def _init_db(self) -> None:
        Path(self.path).parent.mkdir(parents=True, exist_ok=True)
        with self._connection() as db:
            db.execute("PRAGMA journal_mode=WAL")
            db.execute("""CREATE TABLE IF NOT EXISTS responses (
                cache_key TEXT PRIMARY KEY,
                response TEXT NOT NULL,
                created_at REAL NOT NULL,
                expires_at REAL
            )""")
            db.execute("CREATE INDEX IF NOT EXISTS idx_responses_expiry ON responses(expires_at)")
            db.execute("""CREATE TABLE IF NOT EXISTS inflight_leases (
                cache_key TEXT PRIMARY KEY,
                owner TEXT NOT NULL,
                expires_at REAL NOT NULL
            )""")
            db.execute("CREATE INDEX IF NOT EXISTS idx_inflight_expiry ON inflight_leases(expires_at)")

    def _get_sync(self, key: str) -> Optional[str]:
        now = time.time()
        with self._connection() as db:
            row = db.execute("SELECT response, expires_at FROM responses WHERE cache_key=?", (key,)).fetchone()
            if row is None:
                return None
            response, expires_at = row
            if expires_at is not None and expires_at <= now:
                db.execute("BEGIN IMMEDIATE")
                db.execute("DELETE FROM responses WHERE cache_key=? AND expires_at<=?", (key, now))
                db.commit()
                return None
            return response

    def _put_sync(self, key: str, response: str, ttl: Optional[float]) -> None:
        now = time.time()
        expires = None if ttl is None else now + max(0.0, ttl)
        with self._connection() as db:
            db.execute("BEGIN IMMEDIATE")
            db.execute("""INSERT INTO responses(cache_key,response,created_at,expires_at)
                VALUES(?,?,?,?) ON CONFLICT(cache_key) DO UPDATE SET
                response=excluded.response, created_at=excluded.created_at,
                expires_at=excluded.expires_at""", (key, response, now, expires))
            db.commit()

    def _claim_lease_sync(self, key: str) -> bool:
        now = time.time()
        with self._connection() as db:
            db.execute("BEGIN IMMEDIATE")
            row = db.execute(
                "SELECT owner, expires_at FROM inflight_leases WHERE cache_key=?",
                (key,),
            ).fetchone()
            if row is None:
                db.execute(
                    "INSERT INTO inflight_leases(cache_key,owner,expires_at) VALUES(?,?,?)",
                    (key, self._owner, now + self.lease_seconds),
                )
                db.commit()
                return True
            owner, expires_at = row
            if owner == self._owner or expires_at <= now:
                db.execute(
                    "UPDATE inflight_leases SET owner=?, expires_at=? WHERE cache_key=?",
                    (self._owner, now + self.lease_seconds, key),
                )
                db.commit()
                return True
            db.commit()
            return False

    def _renew_lease_sync(self, key: str) -> bool:
        with self._connection() as db:
            db.execute("BEGIN IMMEDIATE")
            cur = db.execute(
                "UPDATE inflight_leases SET expires_at=? WHERE cache_key=? AND owner=?",
                (time.time() + self.lease_seconds, key, self._owner),
            )
            db.commit()
            return cur.rowcount == 1

    def _release_lease_sync(self, key: str) -> None:
        with self._connection() as db:
            db.execute("BEGIN IMMEDIATE")
            db.execute("DELETE FROM inflight_leases WHERE cache_key=? AND owner=?",
                       (key, self._owner))
            db.commit()

    async def _wait_for_lease_or_claim(self, key: str) -> tuple[bool, Optional[str]]:
        while True:
            cached = await asyncio.to_thread(self._get_sync, key)
            if cached is not None:
                return False, cached
            claimed = await asyncio.to_thread(self._claim_lease_sync, key)
            if claimed:
                return True, None
            # Jitter prevents many waiting processes from polling in lockstep.
            await asyncio.sleep(self.poll_interval * random.uniform(0.8, 1.2))

    async def _lease_heartbeat(self, key: str, stop: asyncio.Event) -> None:
        interval = max(0.05, self.lease_seconds / 3.0)
        while True:
            try:
                await asyncio.wait_for(stop.wait(), timeout=interval)
                return
            except asyncio.TimeoutError:
                renewed = await asyncio.to_thread(self._renew_lease_sync, key)
                if not renewed:
                    return

    async def get_or_create(self, producer: Producer, *, provider: str,
                            model: str, prompt: Any,
                            temperature: Optional[float] = None,
                            system: Optional[str] = None, tools: Any = None,
                            extra: Any = None, ttl: Optional[float] = None) -> str:
        key = make_cache_key(provider=provider, model=model, prompt=prompt,
                             temperature=temperature, system=system,
                             tools=tools, extra=extra)
        cached = await asyncio.to_thread(self._get_sync, key)
        if cached is not None:
            self._stats["hits"] += 1
            return cached

        async with self._flight_lock:
            task = self._flights.get(key)
            if task is None:
                self._stats["misses"] += 1
                task = asyncio.create_task(self._produce_with_lease(key, producer,
                    self.default_ttl if ttl is None else ttl))
                self._flights[key] = task
            else:
                self._stats["hits"] += 1
        try:
            return await asyncio.shield(task)
        finally:
            if task.done():
                async with self._flight_lock:
                    if self._flights.get(key) is task:
                        self._flights.pop(key, None)

    async def _produce_with_lease(self, key: str, producer: Producer,
                                  ttl: Optional[float]) -> str:
        claimed, cached = await self._wait_for_lease_or_claim(key)
        if not claimed:
            self._stats["hits"] += 1
            return cached or ""
        stop = asyncio.Event()
        heartbeat = asyncio.create_task(self._lease_heartbeat(key, stop))
        try:
            # Recheck after claiming in case the previous owner committed just
            # before its lease was replaced.
            cached = await asyncio.to_thread(self._get_sync, key)
            if cached is not None:
                self._stats["hits"] += 1
                return cached
            return await self._produce_and_store(key, producer, ttl)
        finally:
            stop.set()
            await heartbeat
            await asyncio.to_thread(self._release_lease_sync, key)

    async def _produce_and_store(self, key: str, producer: Producer,
                                 ttl: Optional[float]) -> str:
        async with self._sem:
            self._stats["api_calls"] += 1
            response = await producer()
        if isinstance(response, str) and response.strip():
            await asyncio.to_thread(self._put_sync, key, response, ttl)
            self._stats["writes"] += 1
        return response

    def stats(self) -> dict[str, int]:
        return dict(self._stats)

    async def prune_expired(self) -> int:
        def prune() -> int:
            with self._connection() as db:
                db.execute("BEGIN IMMEDIATE")
                cur = db.execute("DELETE FROM responses WHERE expires_at IS NOT NULL AND expires_at<=?", (time.time(),))
                count = cur.rowcount
                db.commit()
                return count
        return await asyncio.to_thread(prune)
