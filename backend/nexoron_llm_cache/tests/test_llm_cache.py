import asyncio
import tempfile
import unittest
from pathlib import Path

from llm_cache import SQLiteLLMCache, make_cache_key

class CacheTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.cache = SQLiteLLMCache(Path(self.tmp.name) / "cache.db", concurrency=2)

    async def asyncTearDown(self):
        self.tmp.cleanup()

    async def test_single_flight_deduplicates(self):
        calls = 0
        async def producer():
            nonlocal calls
            calls += 1
            await asyncio.sleep(.03)
            return "answer"
        results = await asyncio.gather(*[
            self.cache.get_or_create(producer, provider="test", model="m", prompt="p")
            for _ in range(20)
        ])
        self.assertEqual(results, ["answer"] * 20)
        self.assertEqual(calls, 1)

    async def test_persists_across_instances(self):
        async def producer(): return "persisted"
        await self.cache.get_or_create(producer, provider="x", model="m", prompt="p")
        other = SQLiteLLMCache(Path(self.tmp.name) / "cache.db")
        async def should_not_run(): raise AssertionError("cache miss")
        got = await other.get_or_create(should_not_run, provider="x", model="m", prompt="p")
        self.assertEqual(got, "persisted")

    async def test_empty_response_not_cached(self):
        count = 0
        async def producer():
            nonlocal count
            count += 1
            return " "
        for _ in range(2):
            await self.cache.get_or_create(producer, provider="x", model="m", prompt="p")
        self.assertEqual(count, 2)

    async def test_failures_not_cached(self):
        count = 0
        async def producer():
            nonlocal count
            count += 1
            raise RuntimeError("failed")
        for _ in range(2):
            with self.assertRaises(RuntimeError):
                await self.cache.get_or_create(producer, provider="x", model="m", prompt="p")
        self.assertEqual(count, 2)

    async def test_key_includes_generation_settings(self):
        a = make_cache_key(provider="p", model="m", prompt="x", temperature=0)
        b = make_cache_key(provider="p", model="m", prompt="x", temperature=1)
        self.assertNotEqual(a, b)

    async def test_ttl_expires(self):
        async def first(): return "old"
        await self.cache.get_or_create(first, provider="x", model="m", prompt="ttl", ttl=0)
        async def second(): return "new"
        got = await self.cache.get_or_create(second, provider="x", model="m", prompt="ttl")
        self.assertEqual(got, "new")

if __name__ == "__main__":
    unittest.main()


class CrossInstanceLeaseTests(unittest.IsolatedAsyncioTestCase):
    async def test_two_cache_instances_share_inflight_lease(self):
        import tempfile
        from pathlib import Path
        from llm_cache import SQLiteLLMCache
        with tempfile.TemporaryDirectory() as td:
            db = Path(td) / "shared.sqlite"
            first = SQLiteLLMCache(db, lease_seconds=2, poll_interval=0.01)
            second = SQLiteLLMCache(db, lease_seconds=2, poll_interval=0.01)
            calls = 0
            async def producer():
                nonlocal calls
                calls += 1
                await asyncio.sleep(0.15)
                return "one shared result"
            kwargs = dict(provider="test", model="m", prompt="same")
            a, b = await asyncio.gather(
                first.get_or_create(producer, **kwargs),
                second.get_or_create(producer, **kwargs),
            )
            self.assertEqual((a, b), ("one shared result", "one shared result"))
            self.assertEqual(calls, 1)

    async def test_lease_released_after_failure(self):
        import tempfile
        from pathlib import Path
        from llm_cache import SQLiteLLMCache
        with tempfile.TemporaryDirectory() as td:
            db = Path(td) / "shared.sqlite"
            cache = SQLiteLLMCache(db, lease_seconds=2, poll_interval=0.01)
            kwargs = dict(provider="test", model="m", prompt="failure")
            async def fail():
                raise RuntimeError("provider down")
            with self.assertRaises(RuntimeError):
                await cache.get_or_create(fail, **kwargs)
            async def succeed():
                return "recovered"
            self.assertEqual(await cache.get_or_create(succeed, **kwargs), "recovered")
