from __future__ import annotations
from typing import Protocol
from dataclasses import dataclass
import os

class TextProvider(Protocol):
    async def complete(self, system: str, prompt: str) -> str: ...

@dataclass
class OpenAIProvider:
    model: str = "gpt-4o-mini"
    api_key: str | None = None
    async def complete(self, system: str, prompt: str) -> str:
        from openai import AsyncOpenAI
        client = AsyncOpenAI(api_key=self.api_key or os.environ.get("OPENAI_API_KEY"))
        r = await client.responses.create(model=self.model, instructions=system, input=prompt)
        return (r.output_text or "").strip()

@dataclass
class GeminiProvider:
    model: str = "gemini-2.5-flash"
    api_key: str | None = None
    async def complete(self, system: str, prompt: str) -> str:
        from google import genai
        from google.genai import types
        client = genai.Client(api_key=self.api_key or os.environ.get("GEMINI_API_KEY"))
        r = await client.aio.models.generate_content(model=self.model, contents=prompt,
            config=types.GenerateContentConfig(system_instruction=system))
        return (r.text or "").strip()

class ProviderRouter:
    def __init__(self, primary: TextProvider, fallback: TextProvider | None = None):
        self.primary, self.fallback = primary, fallback
    async def complete(self, system: str, prompt: str) -> str:
        try:
            return await self.primary.complete(system, prompt)
        except Exception:
            if self.fallback is None: raise
            return await self.fallback.complete(system, prompt)
