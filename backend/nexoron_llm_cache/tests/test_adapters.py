import asyncio
import unittest
from types import SimpleNamespace

from adapters import OpenAIAdapter, Request, ask_cached
from llm_cache import SQLiteLLMCache


class FakeResponses:
    def __init__(self):
        self.calls = 0
        self.kwargs = None

    async def create(self, **kwargs):
        self.calls += 1
        self.kwargs = kwargs
        await asyncio.sleep(0.01)
        return SimpleNamespace(output_text="  cached answer  ")


class FakeOpenAI:
    def __init__(self):
        self.responses = FakeResponses()


class AdapterTests(unittest.IsolatedAsyncioTestCase):
    async def test_openai_adapter_and_cache(self):
        import tempfile
        from pathlib import Path
        with tempfile.TemporaryDirectory() as td:
            client = FakeOpenAI()
            adapter = OpenAIAdapter(client)
            cache = SQLiteLLMCache(Path(td) / "cache.sqlite", concurrency=2)
            req = Request(
                provider="openai", model="test-model",
                prompt="hello", system="be brief", temperature=0.2,
            )
            a, b = await asyncio.gather(
                ask_cached(cache, adapter, req),
                ask_cached(cache, adapter, req),
            )
            self.assertEqual(a, "cached answer")
            self.assertEqual(b, "cached answer")
            self.assertEqual(client.responses.calls, 1)
            self.assertEqual(client.responses.kwargs["instructions"], "be brief")

    async def test_empty_response_not_cached(self):
        import tempfile
        from pathlib import Path
        with tempfile.TemporaryDirectory() as td:
            client = FakeOpenAI()
            async def empty(**kwargs):
                client.responses.calls += 1
                return SimpleNamespace(output_text=" ")
            client.responses.create = empty
            adapter = OpenAIAdapter(client)
            cache = SQLiteLLMCache(Path(td) / "cache.sqlite")
            req = Request(provider="openai", model="test", prompt="empty")
            self.assertEqual(await ask_cached(cache, adapter, req), "")
            self.assertEqual(await ask_cached(cache, adapter, req), "")
            self.assertEqual(client.responses.calls, 2)


if __name__ == "__main__":
    unittest.main()


class GeminiAdapterTests(unittest.IsolatedAsyncioTestCase):
    async def test_gemini_async_adapter_mock(self):
        from adapters import GeminiAdapter, Request
        class Models:
            def __init__(self): self.kwargs = None
            async def generate_content(self, **kwargs):
                self.kwargs = kwargs
                return SimpleNamespace(text="  gemini answer  ")
        class Aio:
            def __init__(self): self.models = Models()
        class Client:
            def __init__(self): self.aio = Aio()
        import sys
        from unittest.mock import patch
        class FakeConfig:
            def __init__(self, **kwargs):
                self.__dict__.update(kwargs)
        fake_types = SimpleNamespace(GenerateContentConfig=FakeConfig)
        fake_genai = SimpleNamespace(types=fake_types)
        client = Client()
        adapter = GeminiAdapter(client)
        req = Request(provider="gemini", model="mock-model",
                      prompt="hello", system="system rule", temperature=0.3)
        with patch.dict(sys.modules, {"google": SimpleNamespace(genai=fake_genai),
                                      "google.genai": fake_genai,
                                      "google.genai.types": fake_types}):
            self.assertEqual(await adapter.fetch(req), "gemini answer")
        self.assertEqual(client.aio.models.kwargs["model"], "mock-model")
        cfg = client.aio.models.kwargs["config"]
        self.assertEqual(cfg.system_instruction, "system rule")
        self.assertEqual(cfg.temperature, 0.3)
